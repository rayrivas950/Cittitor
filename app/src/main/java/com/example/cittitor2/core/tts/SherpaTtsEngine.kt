package com.example.cittitor2.core.tts

import android.content.Context
import android.util.Log
import com.example.cittitor2.data.db.model.NarrationInstruction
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
        val oldPriority = android.os.Process.getThreadPriority(android.os.Process.myTid())
        try {
            for (segment in instruction.segments) {
                if (segment.text.isBlank()) continue
                
                // --- TRUCO DE LA PALABRA FANTASMA ---
                val cleanText = segment.text.trim()
                val isDave = currentModel?.id?.contains("dave", ignoreCase = true) == true
                val ghostText = if (isDave) {
                    if (cleanText.endsWith(".")) cleanText.dropLast(1) + " ," else cleanText + " ,"
                } else {
                    if (cleanText.endsWith(".")) cleanText + " ." else cleanText + ". ."
                }
                
                val chunks = splitTextIntoChunks(ghostText, 200)
                val prosody = getProsodyForEmotion(segment.emotion)
                val speed = segment.speedOverride ?: prosody.lengthScale

                for (chunkText in chunks) {
                    val result = mutex.withLock {
                        val activeTts = tts ?: return@withLock null
                        activeTts.generate(chunkText, voiceId, speed)
                    }

                    if (result != null && result.samples.isNotEmpty()) {
                        // DIAGNÓSTICO: Verificar si el audio es mudo
                        val maxAmp = result.samples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
                        if (maxAmp < 0.0001f) {
                            Log.w(TAG, "ALERTA: Sherpa generó audio mudo para: $chunkText (Amp: $maxAmp)")
                        } else {
                            Log.d(TAG, "Audio generado: ${result.samples.size} muestras, Amp Máx: $maxAmp")
                        }
                        
                        onAudioAvailable(chunkText, result.samples)
                    }
                }

                // --- CALIBRACIÓN DE SILENCIO PCM ---
                // Piper inyecta ~200ms naturales de latencia por la "palabra fantasma" añadida arriba.
                // Restamos esa latencia base de la pausa que solicita el ProsodyDirector.
                val latencyCompensatedPauseMs = (segment.pauseAfterMs - 200).coerceAtLeast(0)
                if (latencyCompensatedPauseMs > 0) {
                    val silenceSamples = FloatArray((latencyCompensatedPauseMs * sampleRate / 1000).toInt())
                    onAudioAvailable("", silenceSamples)
                }
            }
        } finally {
            android.os.Process.setThreadPriority(oldPriority)
        }
    }

    private data class ProsodyParams(val lengthScale: Float, val pitch: Float, val noiseScale: Float, val noiseScaleW: Float)

    private fun getProsodyForEmotion(emotion: com.example.cittitor2.data.db.model.NarrationEmotion): ProsodyParams {
        return when(emotion) {
            com.example.cittitor2.data.db.model.NarrationEmotion.SHOUT -> 
                ProsodyParams(lengthScale = 0.88f, pitch = 1.15f, noiseScale = 0.85f, noiseScaleW = 0.80f)
            com.example.cittitor2.data.db.model.NarrationEmotion.WHISPER -> 
                ProsodyParams(lengthScale = 1.18f, pitch = 0.88f, noiseScale = 0.30f, noiseScaleW = 0.85f)
            com.example.cittitor2.data.db.model.NarrationEmotion.THOUGHT -> 
                ProsodyParams(lengthScale = 1.05f, pitch = 0.95f, noiseScale = 0.50f, noiseScaleW = 0.50f)
            com.example.cittitor2.data.db.model.NarrationEmotion.SUSPENSE -> 
                ProsodyParams(lengthScale = 1.12f, pitch = 0.92f, noiseScale = 0.40f, noiseScaleW = 0.40f)
            com.example.cittitor2.data.db.model.NarrationEmotion.LAUGH -> 
                ProsodyParams(lengthScale = 0.95f, pitch = 1.05f, noiseScale = 0.90f, noiseScaleW = 0.80f)
            else -> // NEUTRAL
                ProsodyParams(lengthScale = 1.00f, pitch = 1.00f, noiseScale = 0.60f, noiseScaleW = 0.60f)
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
