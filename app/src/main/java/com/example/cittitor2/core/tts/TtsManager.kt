package com.example.cittitor2.core.tts

import android.content.Context
import android.util.Log
import com.example.cittitor2.presentation.reader.TtsModel
import com.example.cittitor2.presentation.reader.TtsState
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.example.cittitor2.domain.model.NarrationSegment
import com.example.cittitor2.data.db.model.NarrationInstruction
import com.k2fsa.sherpa.onnx.GeneratedAudio
import java.text.BreakIterator

private const val TAG = "TtsManager"

/**
 * Fachada principal para el sistema de voz.
 * Coordina el motor Sherpa-ONNX y el AudioPlayer.
 */
class TtsManager(private val context: Context) {

    private val engine = SherpaTtsEngine(context)
    private val player = AudioPlayer()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _state = MutableStateFlow(TtsState.NOT_INITIALIZED)
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private val _bufferedDurationMs = MutableStateFlow(0L)
    val bufferedDurationMs: StateFlow<Long> = _bufferedDurationMs.asStateFlow()

    private val _isBufferReady = MutableStateFlow(false)
    val isBufferReady: StateFlow<Boolean> = _isBufferReady.asStateFlow()

    private val _activeSentenceText = MutableStateFlow<String?>(null)
    val activeSentenceText: StateFlow<String?> = _activeSentenceText.asStateFlow()

    private var currentBuffer: AudioBufferManager? = null
    private var activeModel: TtsModel? = null
    private var producerJob: Job? = null
    private var consumerJob: Job? = null
    private var bufferDurationJob: Job? = null
    private var isReadyJob: Job? = null
    private val _pageRequestChannel = Channel<TtsPageRequest>(Channel.UNLIMITED)

    // MEMORIA ANTI-BUCLE: Evita repetir párrafos cortados por la paginación
    private var lastProcessedParagraphId: Long = -1L

    var onPagePlayed: ((Int) -> Unit)? = null

    data class TtsSentence(val id: Int, val text: String, val startIndex: Int, val endIndex: Int)
    
    private data class TtsPageRequest(
        val pageIndex: Int,
        val segments: List<NarrationSegment>,
        val onBuffered: (() -> Unit)?
    )

    fun setModel(model: TtsModel) {
        activeModel = model
        scope.launch {
            try {
                stop()
                Log.d(TAG, "==== CAMBIO DE MODELO: ${model.displayName} ====")
                _state.value = TtsState.BUFFERING
                withContext(Dispatchers.IO) {
                    engine.loadModel(model)
                }
                startWorkers() 
                _state.value = TtsState.IDLE
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo cargar el modelo ${model.displayName}.", e)
                _state.value = TtsState.ERROR
            }
        }
    }

    private fun splitIntoSentences(text: String): List<TtsSentence> {
        val iterator = BreakIterator.getSentenceInstance()
        iterator.setText(text)
        val sentences = mutableListOf<TtsSentence>()
        var start = iterator.first()
        var end = iterator.next()
        var id = 0
        while (end != BreakIterator.DONE) {
            val sentenceStr = text.substring(start, end).trim()
            if (sentenceStr.isNotEmpty()) {
                sentences.add(TtsSentence(id++, sentenceStr, start, end))
            }
            start = end
            end = iterator.next()
        }
        return sentences
    }

    private fun startWorkers() {
        producerJob?.cancel()
        consumerJob?.cancel()

        // IMPORTANTE: Al iniciar un nuevo ciclo, limpiamos la memoria de párrafos
        lastProcessedParagraphId = -1L

        val buffer = AudioBufferManager(
            targetBufferDurationMs = 3000L,
            maxBufferDurationMs = 60000L
        )
        currentBuffer = buffer
        Log.d(TAG, "Workers iniciados con nuevo buffer: $buffer")

        bufferDurationJob?.cancel()
        isReadyJob?.cancel()
        
        bufferDurationJob = scope.launch { 
            buffer.bufferedDurationMs.collect { _bufferedDurationMs.value = it } 
        }
        isReadyJob = scope.launch { 
            buffer.isReady.collect { _isBufferReady.value = it } 
        }

        producerJob = scope.launch(Dispatchers.Default) {
            for (request in _pageRequestChannel) {
                try {
                    Log.d(TAG, ">>> [PRODUCTOR] Recibida petición para Página ${request.pageIndex} (${request.segments.size} segmentos)")
                    
                    if (request.segments.isEmpty()) {
                        Log.d(TAG, "[PRODUCTOR] La lista de segmentos está VACÍA. ¿Importación fallida?")
                        request.onBuffered?.invoke()
                        continue
                    }

                    request.segments.forEachIndexed { sIdx, segment ->
                        ensureActive()
                        
                        val pId = segment.paragraphId
                        val instructions = segment.narrationInstructions
                        
                        // EVITAR TRIPLE REPETICIÓN: Si el párrafo anterior en esta misma página ya tenía instrucciones 
                        // y es el mismo ID, no volvemos a disparar la narración completa.
                        if (instructions != null && pId == lastProcessedParagraphId) {
                            Log.d(TAG, "[PRODUCTOR] Ignorando instrucciones repetidas para párrafo $pId en la misma página.")
                            return@forEachIndexed
                        }
                        
                        lastProcessedParagraphId = pId
                        val pageText = segment.text

                        if (instructions != null) {
                            Log.d(TAG, "[PRODUCTOR] Segmento $sIdx: Usando NARRACIÓN AVANZADA (Streaming)")
                            val sampleRate = 22050
                            
                            engine.generateStreaming(instructions, voiceId = activeModel?.defaultSid ?: 0) { chunkText, samples ->
                                buffer.enqueue(
                                    TtsSentence(sIdx, chunkText, 0, chunkText.length),
                                    GeneratedAudio(samples, sampleRate),
                                    request.pageIndex,
                                    isLastOfPage = false 
                                )
                            }
                            
                            if (sIdx == request.segments.lastIndex) {
                                buffer.enqueue(
                                    TtsSentence(-1, "", 0, 0),
                                    GeneratedAudio(FloatArray(0), sampleRate),
                                    request.pageIndex,
                                    isLastOfPage = true
                                )
                            }
                        } else {
                            // FALLBACK (Texto plano si no hay instrucciones avanzadas)
                            val cleanText = stripHtml(pageText)
                            val sampleRate = 22050
                            val simpleInstruction = NarrationInstruction(
                                segments = listOf(com.example.cittitor2.data.db.model.NarrationSegment(text = cleanText))
                            )
                            
                            engine.generateStreaming(simpleInstruction, voiceId = activeModel?.defaultSid ?: 0) { chunkText, samples ->
                                buffer.enqueue(
                                    TtsSentence(sIdx, chunkText, 0, chunkText.length),
                                    GeneratedAudio(samples, sampleRate),
                                    request.pageIndex,
                                    isLastOfPage = false
                                )
                            }
                            
                            if (sIdx == request.segments.lastIndex) {
                                buffer.enqueue(
                                    TtsSentence(-1, "", 0, 0),
                                    GeneratedAudio(FloatArray(0), sampleRate),
                                    request.pageIndex,
                                    isLastOfPage = true
                                )
                            }
                        }
                    }
                    
                    request.onBuffered?.invoke()
                    
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    Log.e(TAG, "Error en Productor TTS", e)
                }
            }
        }

        consumerJob = scope.launch(Dispatchers.Default) {
            var firstPlay = true
            while (isActive) {
                try {
                    val packet = buffer.dequeue()
                    
                    if (firstPlay) {
                        _state.value = TtsState.BUFFERING
                        while (!buffer.isReady.value && !buffer.isClosedForReceive && isActive) {
                            yield()
                        }
                        firstPlay = false
                    }

                    _state.value = TtsState.PLAYING
                    _activeSentenceText.value = packet.sentence.text
                    
                    if (packet.audio.samples.isNotEmpty()) {
                        player.play(packet.audio.samples, packet.audio.sampleRate)
                    }
                    
                    if (packet.isLastOfPage) {
                        onPagePlayed?.invoke(packet.pageIndex)
                        firstPlay = true 
                    }
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    Log.e(TAG, "Error en Consumidor TTS", e)
                    delay(100)
                }
            }
        }
    }

    fun speak(segments: List<NarrationSegment>, pageIndex: Int, onBuffered: (() -> Unit)? = null) {
        // RESURRECCIÓN AUTOMÁTICA: Si el Productor fue asesinado por un stop() anterior,
        // lo resucitamos antes de enviarle trabajo.
        if (producerJob?.isActive != true) {
            Log.d(TAG, "Los workers estaban inactivos. Reiniciando orquesta TTS...")
            startWorkers()
        }
        
        scope.launch {
            _pageRequestChannel.send(TtsPageRequest(pageIndex, segments, onBuffered))
        }
    }

    fun setSpeedMultiplier(multiplier: Float) {
        engine.speedMultiplier = multiplier
    }

    private fun stripHtml(html: String): String {
        return html.replace(Regex("<[^>]*>"), "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .trim()
    }

    fun pause() {
        player.pause()
        _state.value = TtsState.PAUSED
    }

    fun resume() {
        player.resume()
        _state.value = TtsState.PLAYING
    }

    fun stop() {
        producerJob?.cancel()
        consumerJob?.cancel()
        bufferDurationJob?.cancel()
        isReadyJob?.cancel()
        
        while (_pageRequestChannel.tryReceive().isSuccess) { /* nop */ }
        currentBuffer?.clear()
        player.stop()
        _activeSentenceText.value = null
        _state.value = TtsState.IDLE
        lastProcessedParagraphId = -1L // Limpiar al detener
    }

    fun release() {
        scope.cancel()
        engine.release()
        player.release()
    }
}
