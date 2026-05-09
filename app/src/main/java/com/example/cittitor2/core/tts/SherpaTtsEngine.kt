package com.example.cittitor2.core.tts

import android.content.Context
import android.util.Log
import com.example.cittitor2.core.audio.AudioEngine
import com.example.cittitor2.data.db.model.NarrationInstruction
import com.example.cittitor2.domain.tts.getEmotionProfile
import com.example.cittitor2.presentation.reader.TtsModel
import com.k2fsa.sherpa.onnx.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

private const val TAG = "SherpaTtsEngine"

/**
 * Motor envoltorio para Sherpa-ONNX TTS.
 * Optimizado para modelos Piper (VITS) con soporte de Streaming.
 */
class SherpaTtsEngine(private val context: Context) {
    private val mutex = Mutex()
    private var tts: OfflineTts? = null
    private var currentModel: TtsModel? = null

    /** Multiplicador global de velocidad. Se aplica proporcionalmente a todas las emociones. */
    @Volatile var speedMultiplier: Float = 1.0f

    /**
     * Inicializa o cambia el modelo de TTS.
     */
    suspend fun loadModel(model: TtsModel) {
        if (currentModel == model && tts != null) return

        Log.d(TAG, "Preparando carga de modelo Piper: ${model.displayName}")

        val config = try {
            getPiperConfig(model)
        } catch (e: Exception) {
            Log.e(TAG, "Error preparando configuración para ${model.id}", e)
            throw e
        }

        val newTts = try {
            OfflineTts(null, config)
        } catch (e: Exception) {
            Log.e(TAG, "Error fatal inicializando motor para ${model.id}", e)
            throw e
        }

        mutex.withLock {
            val oldTts = tts
            tts = null 
            oldTts?.release()
            
            tts = newTts
            currentModel = model
            Log.d(TAG, "Modelo Piper ${model.id} activado correctamente")
        }
    }

    /**
     * Versión con Streaming: Procesa el texto en fragmentos pequeños.
     * Ahora incluye procesamiento Sonic para control de Pitch.
     */
    /**
     * Versión con Streaming: Procesa el texto en fragmentos pequeños.
     * Ahora incluye procesamiento Sonic para control de Pitch.
     */
    suspend fun generateStreaming(
        instruction: NarrationInstruction,
        voiceId: Int = 0,
        onAudioAvailable: suspend (String, FloatArray) -> Unit
    ) {
        if (instruction.segments.isEmpty()) return

        val sampleRate = 22050
        val model = currentModel ?: return

        try {
            for (segment in instruction.segments) {
                if (segment.text.isBlank()) continue

                // --- PERFIL EMOCIONAL ---
                // Obtenemos los valores de timbre/color para esta emoción y modelo.
                val profile = getEmotionProfile(model, segment.emotion)

                // Aplicamos el perfil al AudioEngine nativo (Rubber Band + BiQuad EQ).
                // Esto afecta el PCM que ya viene de Sherpa antes de enviarlo a Oboe.
                if (AudioEngine.isEngineReady()) {
                    AudioEngine.setVoiceProfile(
                        pitch   = profile.pitch,
                        formant = profile.formant,
                        tempo   = 1.0,   // El tempo lo controla Sherpa directamente con 'speed'
                        bass    = profile.bass,
                        treble  = profile.treble,
                        reverb  = profile.reverb,
                        delay   = 0.0,
                        jitter  = profile.jitter,
                        shimmer = profile.shimmer
                    )
                }

                // --- VELOCIDAD FINAL: emocion × multiplicador del usuario ---
                val emotionSpeed = segment.speedOverride ?: profile.speed
                val finalSpeed = (emotionSpeed * speedMultiplier).coerceIn(0.4f, 3.0f)

                // --- TRUCO DE LA PALABRA FANTASMA ---
                val cleanText = segment.text.trim()
                val isDave = model.id.contains("dave", ignoreCase = true)
                val ghostText = if (isDave) {
                    if (cleanText.endsWith(".")) cleanText.dropLast(1) + " ," else cleanText + " ,"
                } else {
                    if (cleanText.endsWith(".")) cleanText + " ." else cleanText + ". ."
                }

                val chunks = splitTextIntoChunks(ghostText, 200)

                for (chunkText in chunks) {
                    val result = mutex.withLock {
                        val activeTts = tts ?: return@withLock null
                        activeTts.generate(chunkText, voiceId, finalSpeed)
                    }

                    if (result != null && result.samples.isNotEmpty()) {
                        // Aplicar volumen del perfil escalando las muestras PCM
                        val volSamples = if (profile.volume != 1.0f) {
                            FloatArray(result.samples.size) {
                                (result.samples[it] * profile.volume).coerceIn(-0.98f, 0.98f)
                            }
                        } else {
                            result.samples
                        }

                        val maxAmp = volSamples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
                        if (maxAmp < 0.0001f) {
                            Log.w(TAG, "ALERTA: Audio mudo para: $chunkText")
                        }
                        onAudioAvailable(chunkText, volSamples)
                    }
                }

                // --- CALIBRACIÓN DE SILENCIO PCM ---
                val latencyCompensatedPauseMs = (segment.pauseAfterMs - 200).coerceAtLeast(0)
                if (latencyCompensatedPauseMs > 0) {
                    val silenceSamples = FloatArray((latencyCompensatedPauseMs * sampleRate / 1000).toInt())
                    onAudioAvailable("", silenceSamples)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error en generateStreaming", e)
            throw e
        }
    }

    private fun splitTextIntoChunks(text: String, maxLength: Int): List<String> {
        val rawChunks = mutableListOf<String>()
        val sentences = text.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        
        for (sentence in sentences) {
            if (sentence.length <= maxLength) {
                rawChunks.add(sentence)
            } else {
                var remaining = sentence
                while (remaining.isNotEmpty()) {
                    if (remaining.length <= maxLength) {
                        rawChunks.add(remaining)
                        break
                    }
                    var cutIndex = remaining.lastIndexOf(',', maxLength)
                    if (cutIndex == -1) cutIndex = remaining.lastIndexOf(' ', maxLength)
                    if (cutIndex == -1) cutIndex = maxLength
                    
                    rawChunks.add(remaining.substring(0, cutIndex).trim())
                    remaining = remaining.substring(cutIndex).trim()
                }
            }
        }

        // FUSIÓN DE CHUNKS PEQUEÑOS (Mejora de rendimiento)
        val finalChunks = mutableListOf<String>()
        var i = 0
        while (i < rawChunks.size) {
            var combined = rawChunks[i]
            while (combined.length < 30 && i + 1 < rawChunks.size) {
                i++
                combined += " " + rawChunks[i]
            }
            finalChunks.add(combined)
            i++
        }
        return finalChunks
    }

    /**
     * Construye la configuración del modelo Piper seleccionado.
     */
    private fun getPiperConfig(model: TtsModel): OfflineTtsConfig {
        val modelDir = model.assetPath
        val modelFile = model.onnxFilename
        val jsonFile = model.jsonFilename

        val absoluteModelPath = copyAssetFile("$modelDir/$modelFile")
        val absoluteJsonPath = copyAssetFile("$modelDir/$jsonFile")
        val absoluteTokensPath = ensureTokensFile(model)

        // Usamos el espeak-ng-data global optimizado
        val absoluteDataDirPath = copyDataDir("espeak-ng-data")
        
        Log.d(TAG, "Configurando motor con espeak-ng-data en: $absoluteDataDirPath")

        return OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model   = absoluteModelPath,
                    lexicon = "",
                    tokens  = absoluteTokensPath,
                    dataDir = absoluteDataDirPath,
                    noiseScale = 0.6f,
                    noiseScaleW = 0.6f,
                    lengthScale = 1.0f
                ),
                numThreads = 2,
                debug = true
            )
        )
    }

    private fun ensureTokensFile(model: TtsModel): String {
        val tokensPath = "${model.assetPath}/tokens.txt"
        if (assetExists(tokensPath)) return copyAssetFile(tokensPath)

        val destFile = File(context.filesDir, tokensPath)
        if (destFile.exists() && destFile.length() > 0) return destFile.absolutePath

        Log.d(TAG, "Generando tokens para ${model.id}...")
        try {
            val jsonContent = context.assets.open("${model.assetPath}/${model.jsonFilename}").use { it.bufferedReader().readText() }
            val json = JSONObject(jsonContent)
            val phonemeMap = json.getJSONObject("phoneme_id_map")
            
            destFile.parentFile?.mkdirs()
            destFile.bufferedWriter().use { writer ->
                val keys = phonemeMap.keys()
                while (keys.hasNext()) {
                    val char = keys.next()
                    val id = phonemeMap.getJSONArray(char).getInt(0)
                    writer.write("$char $id\n")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error generating tokens", e)
        }
        return destFile.absolutePath
    }

    private fun assetExists(path: String): Boolean {
        return try { context.assets.open(path).use { true } } catch (e: Exception) { false }
    }

    private fun copyAssetFile(assetName: String): String {
        val destFile = File(context.filesDir, assetName)
        
        val assetSize = try {
            context.assets.openFd(assetName).use { it.length }
        } catch (e: Exception) {
            context.assets.open(assetName).use { it.available().toLong() }
        }

        if (!destFile.exists() || destFile.length() != assetSize) {
            Log.d(TAG, "Copiando asset (nuevo o actualizado): $assetName")
            destFile.parentFile?.mkdirs()
            context.assets.open(assetName).use { input: InputStream ->
                FileOutputStream(destFile).use { output: FileOutputStream ->
                    input.copyTo(output)
                }
            }
        }
        return destFile.absolutePath
    }

    private fun copyDataDir(assetDir: String): String {
        val destDir = File(context.filesDir, assetDir)
        
        // Verificación de integridad: Si la carpeta existe pero tiene menos de 100 archivos,
        // asumimos que la copia fue interrumpida (espeak-ng-data tiene cientos de archivos).
        val filesCount = if (destDir.exists()) destDir.listFiles()?.size ?: 0 else 0
        
        if (!destDir.exists() || filesCount < 50) {
            Log.d(TAG, "Copiando directorio de datos (Falta o incompleto): $assetDir")
            destDir.mkdirs()
            val assets = context.assets.list(assetDir) ?: return destDir.absolutePath
            for (asset in assets) {
                val assetPath = "$assetDir/$asset"
                val destFile = File(destDir, asset)
                try {
                    val subAssets = context.assets.list(assetPath)
                    if (subAssets.isNullOrEmpty()) {
                        // Es un archivo
                        context.assets.open(assetPath).use { input: InputStream ->
                            FileOutputStream(destFile).use { output: FileOutputStream ->
                                input.copyTo(output)
                            }
                        }
                    } else {
                        // Es una subcarpeta
                        copyDataDir(assetPath)
                    }
                } catch (e: Exception) {
                    // Fallback para archivos que list() cree que son carpetas
                    try {
                        context.assets.open(assetPath).use { input: InputStream ->
                            FileOutputStream(destFile).use { output: FileOutputStream ->
                                input.copyTo(output)
                            }
                        }
                    } catch (e2: Exception) {}
                }
            }
        }
        return destDir.absolutePath
    }

    fun release() {
        tts?.release()
        tts = null
    }
}
