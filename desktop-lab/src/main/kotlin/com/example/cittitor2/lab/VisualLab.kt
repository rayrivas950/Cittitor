package com.example.cittitor2.lab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.example.cittitor2.data.db.model.NarrationInstruction
import com.example.cittitor2.data.db.model.NarrationSegment
import com.example.cittitor2.domain.analyzer.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun main() = application {
    Window(
        onCloseRequest = {
            // Limpieza al salir
            ProcessBuilder("pkill", "ffplay").start()
            File("/tmp/").listFiles { _, name -> name.startsWith("lab_seg_") }?.forEach { it.delete() }
            exitApplication()
        },
        title = "Cittitor Narration Lab - Visual Edition"
    ) {
        VisualLabApp()
    }
}

@Composable
fun VisualLabApp() {
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    var instruction by remember { mutableStateOf<NarrationInstruction?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var reproductionJob by remember { mutableStateOf<Job?>(null) }
    
    val models = remember {
        listOf(
            TtsVoiceModel("Claude (MX)", "vits-piper-es_MX-claude-high", "es_MX-claude-high.onnx"),
            TtsVoiceModel("Miro (ES)", "vits-piper-es_ES-miro-high", "es_ES-miro-high.onnx"),
            TtsVoiceModel("Dave (ES)", "vits-piper-es_ES-davefx-medium", "es_ES-davefx.onnx")
        )
    }
    var selectedModel by remember { mutableStateOf(models[0]) }

    // Inicialización de lógica
    val analyzer = remember { setupAnalyzer() }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Laboratorio de Narración Visual", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(16.dp))
                
                // Selector de Modelos
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Voz:", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    models.forEach { model ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selectedModel == model,
                                onClick = { 
                                    if (selectedModel != model) {
                                        reproductionJob?.cancel()
                                        ProcessBuilder("pkill", "ffplay").start()
                                        isPlaying = false
                                        selectedModel = model
                                    }
                                }
                            )
                            Text(model.name, fontSize = 14.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    label = { Text("Pega aquí el HTML o texto del EPUB") },
                    placeholder = { Text("Ej: <p>—¡Geralt! —gritó Jaskier desesperado.</p>") }
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Row {
                    Button(
                        onClick = {
                            scope.launch {
                                isAnalyzing = true
                                instruction = withContext(Dispatchers.Default) {
                                    analyzer?.analyze(inputText)
                                }
                                isAnalyzing = false
                            }
                        },
                        enabled = !isAnalyzing && inputText.isNotBlank() && !isPlaying
                    ) {
                        if (isAnalyzing) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        else Text("Analizar Texto")
                    }
                    
                    Spacer(modifier = Modifier.width(8.dp))
                    
                    if (!isPlaying) {
                        Button(
                            onClick = {
                                reproductionJob = scope.launch {
                                    isPlaying = true
                                    try {
                                        instruction?.let { speakFull(it, selectedModel) }
                                    } finally {
                                        isPlaying = false
                                    }
                                }
                            },
                            enabled = instruction != null && !isAnalyzing,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                        ) {
                            Icon(Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Reproducir Todo")
                        }
                    } else {
                        Button(
                            onClick = {
                                reproductionJob?.cancel()
                                ProcessBuilder("pkill", "ffplay").start()
                                isPlaying = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                        ) {
                            Icon(Icons.Default.Close, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Detener")
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    
                    Button(
                        onClick = {
                            inputText = ""
                            instruction = null
                            reproductionJob?.cancel()
                            ProcessBuilder("pkill", "ffplay").start()
                            isPlaying = false
                            File("/tmp/").listFiles { _, name -> name.startsWith("lab_seg_") }?.forEach { it.delete() }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Gray),
                        enabled = !isAnalyzing && !isPlaying
                    ) {
                        Text("Limpiar")
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))
                
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    instruction?.segments?.let { segments ->
                        items(segments) { segment ->
                            SegmentCard(segment)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SegmentCard(segment: NarrationSegment) {
    val color = when(segment.emotion.name) {
        "SHOUT" -> Color(0xFFB71C1C)
        "WHISPER" -> Color(0xFF1A237E)
        "SUSPENSE" -> Color(0xFF4A148C)
        "HAPPY" -> Color(0xFFFBC02D)
        "ANGRY" -> Color(0xFFE65100)
        else -> Color(0xFF424242)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.2f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(10.dp).background(color, RoundedCornerShape(5.dp)))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = segment.characterName ?: "NARRADOR",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${segment.emotion} (${String.format("%.2f", segment.intensity)})",
                    fontSize = 12.sp,
                    color = Color.LightGray
                )
            }
            
            Spacer(modifier = Modifier.height(4.dp))
            
            Text(
                text = segment.text,
                fontSize = 16.sp,
                lineHeight = 22.sp
            )
            
            if (segment.ambientType != null) {
                Text(
                    text = "Ambiente: ${segment.ambientType}",
                    fontSize = 10.sp,
                    color = Color.Cyan.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

private fun setupAnalyzer(): NarrationAnalyzer? {
    try {
        val assetPath = "../app/src/main/assets/"
        val commonWords = File("${assetPath}common_words_es.txt").readLines().map { it.trim().lowercase() }.toSet()
        val lexiconMap: Map<String, String> = Gson().fromJson(
            File("${assetPath}phonetic_lexicon.json").readText(), 
            object : TypeToken<Map<String, String>>() {}.type
        )
        PhoneticProvider.initializeManual(lexiconMap)
        
        val ambientJson = File("${assetPath}tts/ambient_rules.json").readText()
        AmbientDetector.initializeManual(ambientJson)

        return NarrationAnalyzer(commonWords, AmbientDetector(), PhoneticProvider())
    } catch (e: Exception) {
        println("Error inicializando: ${e.message}")
        return null
    }
}

private suspend fun speakFull(instruction: NarrationInstruction, model: TtsVoiceModel) {
    val audioQueue = LinkedBlockingQueue<Pair<Int, NarrationSegment>>()
    val totalSegments = instruction.segments.size
    val sessionId = System.currentTimeMillis()
    
    withContext(Dispatchers.IO) {
        val producer = Thread {
            try {
                val assetPath = "../app/src/main/assets/"
                val binDir = "../bin/bin/sherpa-onnx-offline-tts"
                val modelPath = File("${assetPath}tts/piper/${model.dir}/${model.onnx}").absolutePath
                val tokensPath = File("${assetPath}tts/piper/${model.dir}/tokens.txt").absolutePath
                val dataDir = File("${assetPath}espeak-ng-data").absolutePath

                instruction.segments.forEachIndexed { index, segment ->
                    val tempWav = "/tmp/lab_seg_${sessionId}_$index.wav"
                    val process = ProcessBuilder(
                        binDir, "--vits-model=$modelPath", "--vits-tokens=$tokensPath",
                        "--vits-data-dir=$dataDir", "--output-filename=$tempWav",
                        "--speed=${segment.speedOverride ?: 1.0f}", segment.text
                    ).inheritIO().start()
                    
                    val exitCode = process.waitFor()
                    if (exitCode == 0 && File(tempWav).exists()) {
                        println("✅ Segmento $index listo.")
                        audioQueue.put(index to segment)
                    } else {
                        println("❌ Error en segmento $index (Exit: $exitCode)")
                    }
                }
            } catch (e: Exception) {
                println("Error en Productor: ${e.message}")
            }
        }

        val consumer = Thread {
            try {
                var playedCount = 0
                while (playedCount < totalSegments) {
                    val (index, segment) = audioQueue.take()
                    val wavFile = File("/tmp/lab_seg_${sessionId}_$index.wav")
                    
                    if (wavFile.exists()) {
                        playWavSync(wavFile)
                        if (segment.pauseAfterMs > 0) {
                            Thread.sleep(segment.pauseAfterMs.toLong())
                        }
                        wavFile.delete()
                    }
                    playedCount++
                }
            } catch (e: Exception) {
                println("❌ Error en Consumidor: ${e.message}")
            }
        }

        producer.start()
        consumer.start()
        consumer.join()
        producer.interrupt()
    }
}

private fun playWavSync(file: File) {
    try {
        ProcessBuilder("ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", file.absolutePath)
            .start()
            .waitFor()
    } catch (e: Exception) {
        println("❌ Error en reproducción: ${e.message}")
    }
}

data class TtsVoiceModel(val name: String, val dir: String, val onnx: String)
