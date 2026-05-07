package com.example.cittitor2.core.tts

import android.util.Log
import com.k2fsa.sherpa.onnx.GeneratedAudio
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "AudioBufferManager"

/**
 * Gestor inteligente para el buffer de audio de TTS.
 * Permite monitorear cuántos milisegundos de audio tenemos listos en memoria
 * para evitar interrupciones y gestionar el flujo de la IA.
 */
class AudioBufferManager(
    private val targetBufferDurationMs: Long = 2000L, // Tiempo antes de considerar "listo" para sonar
    private val maxBufferDurationMs: Long = 60000L    // Límite para pausar la generación de la IA
) {
    // Usamos el TtsSentence del Manager para mantener la sincronización de texto
    data class AudioPacket(
        val sentence: TtsManager.TtsSentence,
        val audio: GeneratedAudio,
        val pageIndex: Int,
        val isLastOfPage: Boolean
    )

    private val channel = Channel<AudioPacket>(capacity = Channel.BUFFERED)
    
    private val _bufferedDurationMs = MutableStateFlow(0L)
    val bufferedDurationMs: StateFlow<Long> = _bufferedDurationMs.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private var totalSamplesBuffered: Long = 0

    /**
     * Inyecta una nueva pieza de audio generada por la IA.
     * Si alcanzamos el límite de 60 segundos, este hilo se suspenderá (backpressure)
     * evitando saturar la RAM del dispositivo.
     */
    suspend fun enqueue(
        sentence: TtsManager.TtsSentence, 
        audio: GeneratedAudio,
        pageIndex: Int,
        isLastOfPage: Boolean
    ) {
        // Bloqueo preventivo de RAM si vamos muy adelante
        while (_bufferedDurationMs.value >= maxBufferDurationMs) {
            kotlinx.coroutines.delay(500)
        }

        channel.send(AudioPacket(sentence, audio, pageIndex, isLastOfPage))
        totalSamplesBuffered += audio.samples.size
        
        updateMetrics(audio.sampleRate)
        Log.d(TAG, "Buffer: +${audio.samples.size} samples. Total: ${_bufferedDurationMs.value} ms")
    }

    /**
     * Extrae el siguiente paquete de audio para reproducción.
     */
    suspend fun dequeue(): AudioPacket {
        val packet = channel.receive()
        totalSamplesBuffered -= packet.audio.samples.size
        
        updateMetrics(packet.audio.sampleRate)
        Log.d(TAG, "Buffer: -${packet.audio.samples.size} samples. Restante: ${_bufferedDurationMs.value} ms")
        return packet
    }

    /**
     * Limpia todo el contenido del buffer.
     */
    fun clear() {
        totalSamplesBuffered = 0
        _bufferedDurationMs.value = 0
        _isReady.value = false
        // Vaciamos el canal (drain)
        while (channel.tryReceive().isSuccess) { /* nop */ }
    }

    private fun updateMetrics(sampleRate: Int) {
        if (sampleRate <= 0) return
        val currentDuration = (totalSamplesBuffered * 1000L) / sampleRate
        _bufferedDurationMs.value = currentDuration
        
        // El flag isReady solo se apaga con clear() o si el buffer se vacía a 0
        if (currentDuration >= targetBufferDurationMs) {
            _isReady.value = true
        } else if (currentDuration == 0L) {
            _isReady.value = false
        }
    }

    val isEmpty: Boolean get() = channel.isEmpty

    val isClosedForReceive: Boolean get() = channel.isClosedForReceive

    /**
     * Permite iterar sobre el canal desde el exterior.
     * @deprecated Usar dequeue() para mantener métricas sincronizadas.
     */
    fun getInternalChannel(): Channel<AudioPacket> = channel
}
