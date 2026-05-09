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
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.util.concurrent.TimeUnit

data class VoiceProfile(
    val pitch: Float = 1.0f,
    val tempo: Float = 1.0f,
    val bass: Float = 0.0f,
    val treble: Float = 0.0f,
    val reverb: Float = 0.0f,
    val volume: Float = 1.0f,
    val formant: Float = 1.0f,
    val vibrato: Float = 0.0f,
    val compression: Float = 0.0f
)

fun main() = application {
    Window(
        onCloseRequest = {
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
    var playingSegmentIndex by remember { mutableStateOf<Int?>(null) }
    var activePlaybackJob by remember { mutableStateOf<Job?>(null) }
    
    val stopPlayback = {
        activePlaybackJob?.cancel()
        ProcessBuilder("pkill", "ffplay").start()
        isPlaying = false
        playingSegmentIndex = null
    }
    val models = remember {
        listOf(
            TtsVoiceModel("Claude (MX)", "vits-piper-es_MX-claude-high", "es_MX-claude-high.onnx"),
            TtsVoiceModel("Miro (ES)", "vits-piper-es_ES-miro-high", "es_ES-miro-high.onnx"),
            TtsVoiceModel("Dave (ES)", "vits-piper-es_ES-davefx-medium", "es_ES-davefx.onnx")
        )
    }
    var selectedModel by remember { mutableStateOf(models[0]) }

    var pitch by remember { mutableStateOf(1.0f) }
    var tempo by remember { mutableStateOf(1.0f) }
    var bass by remember { mutableStateOf(0.0f) }
    var treble by remember { mutableStateOf(0.0f) }
    var reverb by remember { mutableStateOf(0.0f) }
    var volume by remember { mutableStateOf(1.0f) }
    var formant by remember { mutableStateOf(1.0f) }
    var vibrato by remember { mutableStateOf(0.0f) }
    var compression by remember { mutableStateOf(0.0f) }

    val analyzer = remember { setupAnalyzer() }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.weight(1.3f).padding(16.dp)) {
                    Text("Laboratorio de Narración Visual", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.DarkGray.copy(alpha = 0.5f))) {
                        Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Voz:", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
                            Spacer(Modifier.width(8.dp))
                            models.forEach { model ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = selectedModel == model,
                                        onClick = { 
                                            if (selectedModel != model) {
                                                stopPlayback()
                                                selectedModel = model
                                            }
                                        }
                                    )
                                    Text(model.name, fontSize = 13.sp)
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        label = { Text("HTML / Texto del EPUB") },
                        placeholder = { Text("Ej: <p>—¡Geralt! —gritó Jaskier...</p>") }
                    )
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    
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
                                    isAnalyzing = true
                                    activePlaybackJob = scope.launch {
                                        try {
                                            isPlaying = true
                                            playingSegmentIndex = null
                                            instruction?.let { 
                                                speakFull(it, selectedModel, scope) { 
                                                    VoiceProfile(pitch, tempo, bass, treble, reverb, volume, formant, vibrato, compression) 
                                                } 
                                            }
                                        } finally {
                                            isPlaying = false
                                            isAnalyzing = false
                                        }
                                    }
                                },
                                enabled = instruction != null && !isAnalyzing,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                            ) {
                                Icon(Icons.Default.PlayArrow, null)
                                Spacer(Modifier.width(4.dp))
                                Text("Reproducir")
                            }
                        } else {
                            Button(
                                onClick = { stopPlayback() },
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
                                stopPlayback()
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
                            items(segments.size) { index ->
                                val segment = segments[index]
                                SegmentCard(
                                    index = index,
                                    segment = segment,
                                    model = selectedModel,
                                    baseProfile = VoiceProfile(pitch, tempo, bass, treble, reverb, volume, formant, vibrato, compression),
                                    isPlaying = isPlaying && playingSegmentIndex == index,
                                    onPlay = { overrideProfile, overrideSpeed, overridePause ->
                                        stopPlayback()
                                        isPlaying = true
                                        playingSegmentIndex = index
                                        activePlaybackJob = scope.launch(Dispatchers.IO) {
                                            try {
                                                val customSegment = segment.copy(
                                                    speedOverride = overrideSpeed,
                                                    pauseAfterMs = overridePause
                                                )
                                                speakSingleSegment(index, customSegment, selectedModel, overrideProfile)
                                            } finally {
                                                isPlaying = false
                                                playingSegmentIndex = null
                                            }
                                        }
                                    },
                                    onStop = { stopPlayback() }
                                )
                            }
                        }
                    }
                }

                Column(modifier = Modifier.weight(0.7f).fillMaxHeight().background(Color.Black.copy(alpha = 0.3f)).padding(16.dp)) {
                    Text("Panel de Control de Voz", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.Cyan)
                    Spacer(Modifier.height(20.dp))

                    AudioSlider("Pitch (Tono)", pitch, 0.5f, 2.0f) { pitch = it }
                    AudioSlider("Tempo (Ritmo)", tempo, 0.5f, 2.0f) { tempo = it }
                    AudioSlider("Bass (Graves)", bass, -10f, 20f) { bass = it }
                    AudioSlider("Treble (Agudos)", treble, -10f, 20f) { treble = it }
                    AudioSlider("Reverb (Eco)", reverb, 0f, 1f) { reverb = it }
                    AudioSlider("Volumen", volume, 0f, 2f) { volume = it }
                    
                    Spacer(Modifier.height(8.dp))
                    Text("Modulación Dinámica", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Magenta)
                    
                    AudioSlider("Formantes (Tamaño)", formant, 0.5f, 2.0f) { formant = it }
                    AudioSlider("Vibrato (Temblor)", vibrato, 0f, 1f) { vibrato = it }
                    AudioSlider("Compresión (Radio)", compression, 0f, 1f) { compression = it }

                    Spacer(Modifier.weight(1f))
                    
                    Card(colors = CardDefaults.cardColors(containerColor = Color.Yellow.copy(alpha = 0.1f))) {
                        Text(
                            "Nota: Los cambios se aplican al siguiente segmento generado durante la reproducción.",
                            modifier = Modifier.padding(12.dp),
                            fontSize = 12.sp,
                            color = Color.Yellow
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AudioSlider(label: String, value: Float, min: Float, max: Float, onValueChange: (Float) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 13.sp, color = Color.LightGray)
            Text(String.format("%.2f", value), fontSize = 13.sp, color = Color.Cyan, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = min..max,
            modifier = Modifier.height(24.dp)
        )
    }
}

@Composable
fun SegmentCard(
    index: Int,
    segment: NarrationSegment,
    model: TtsVoiceModel,
    baseProfile: VoiceProfile,
    isPlaying: Boolean,
    onPlay: (VoiceProfile, Float, Int) -> Unit,
    onStop: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }
    
    // Overrides locales (inicializados con los valores de la IA / Base)
    var localSpeed by remember { mutableStateOf(segment.speedOverride ?: 1.0f) }
    var localPause by remember { mutableStateOf(segment.pauseAfterMs) }
    var localPitch by remember { mutableStateOf(baseProfile.pitch) }
    var localVolume by remember { mutableStateOf(baseProfile.volume) }
    var localBass by remember { mutableStateOf(baseProfile.bass) }
    var localTreble by remember { mutableStateOf(baseProfile.treble) }
    var localFormant by remember { mutableStateOf(baseProfile.formant) }

    val color = when(segment.emotion.name) {
        "SHOUT" -> Color(0xFFB71C1C)
        "WHISPER" -> Color(0xFF1A237E)
        "SUSPENSE" -> Color(0xFF4A148C)
        "HAPPY" -> Color(0xFFFBC02D)
        "ANGRY" -> Color(0xFFE65100)
        "DOUBT" -> Color(0xFF006064)
        "THOUGHT" -> Color(0xFF33691E)
        else -> Color(0xFF424242)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        onClick = { isExpanded = !isExpanded },
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = if (isPlaying) 0.5f else 0.2f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(10.dp).background(color, RoundedCornerShape(5.dp)))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${index + 1}. ${segment.characterName ?: "NARRADOR"}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.weight(1f))
                if (isPlaying) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Playing", tint = Color.Green, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                }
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
            
            if (isExpanded) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = Color.DarkGray)
                Spacer(modifier = Modifier.height(8.dp))
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Género inferido: ${segment.suggestedGender.name}", fontSize = 11.sp, color = Color.Cyan.copy(alpha = 0.8f))
                    Text("Ambiente: ${segment.ambientType?.name ?: "NONE"}", fontSize = 11.sp, color = Color.Cyan.copy(alpha = 0.8f))
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text("Sobrescritura Local (Overrides)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Yellow)
                
                AudioSlider("Piper Speed (Normal=1.0)", localSpeed, 0.5f, 2.0f) { localSpeed = it }
                AudioSlider("Pausa Posterior (ms)", localPause.toFloat(), 0f, 2000f) { localPause = it.toInt() }
                AudioSlider("Tono (Pitch)", localPitch, 0.5f, 2.0f) { localPitch = it }
                AudioSlider("Formantes (Cavidad)", localFormant, 0.5f, 2.0f) { localFormant = it }
                AudioSlider("Volumen Local", localVolume, 0f, 2f) { localVolume = it }
                AudioSlider("Graves (Bass)", localBass, -10f, 20f) { localBass = it }
                AudioSlider("Agudos (Treble)", localTreble, -10f, 20f) { localTreble = it }

                Spacer(modifier = Modifier.height(12.dp))
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (isPlaying) {
                        Button(onClick = onStop, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) {
                            Icon(Icons.Default.Close, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Detener")
                        }
                    } else {
                        Button(
                            onClick = { 
                                val overriddenProfile = baseProfile.copy(
                                    pitch = localPitch,
                                    formant = localFormant,
                                    volume = localVolume,
                                    bass = localBass,
                                    treble = localTreble
                                )
                                onPlay(overriddenProfile, localSpeed, localPause)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Green.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Probar Segmento")
                        }
                    }
                }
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

private suspend fun speakFull(
    instruction: NarrationInstruction, 
    model: TtsVoiceModel, 
    scope: CoroutineScope,
    voiceProfileProvider: () -> VoiceProfile
) {
    // Transmitimos File, Profile y la pausa en ms
    val audioChannel = Channel<Triple<File, VoiceProfile, Long>>(capacity = 1)
    val sessionId = System.currentTimeMillis()

    val producerJob = scope.launch(Dispatchers.IO) {
        try {
            instruction.segments.forEachIndexed { index, segment ->
                if (!isActive) return@forEachIndexed
                val wavFile = File("/tmp/lab_seg_${sessionId}_$index.wav")
                     // "TRUCO DE LA PALABRA FANTASMA" (Bifurcado por modelo)
                val cleanText = segment.text.trim()
                val ghostText = if (model.name.contains("Dave")) {
                    // Candidato 2 para Dave: La Coma.
                    // Fuerza una inflexión suspendida muy estable, menos dependiente del ruido estocástico.
                    if (cleanText.endsWith(".")) cleanText.dropLast(1) + " ," else cleanText + " ,"
                } else {
                    // Configuración general exitosa (Miro, Claude)
                    if (cleanText.endsWith(".")) cleanText + " ." else cleanText + ". ."
                }
                
                val ghostSegment = segment.copy(text = ghostText)
                generateWav(index, ghostSegment, model, voiceProfileProvider(), wavFile)
                audioChannel.send(Triple(wavFile, voiceProfileProvider(), segment.pauseAfterMs.toLong()))
                // ELIMINADO: delay(segment.pauseAfterMs.toLong()) -> El productor ya no se duerme.
            }

        } finally {
            audioChannel.close()
        }
    }

    try {
        while (scope.isActive) {
            val next = audioChannel.receiveCatching().getOrNull() ?: break
            val (wavFile, profile, pauseMs) = next
            playWavSyncWithFilters(wavFile, profile, pauseMs)
            if (wavFile.exists()) wavFile.delete()
        }
    } catch (e: Exception) {
        println("⚠️ Consumidor finalizado o interrumpido")
    } finally {
        producerJob.cancel()
    }
}

private suspend fun generateWav(
    index: Int,
    segment: NarrationSegment,
    model: TtsVoiceModel,
    profile: VoiceProfile,
    wavFile: File
) {
    // IMPORTANTE: Piper recibe el speedOverride decidido por ProsodyDirector (o el override local del UI)
    val finalSpeed = segment.speedOverride ?: 1.0f
    val command = listOf(
        "../bin/bin/sherpa-onnx-offline-tts",
        "--vits-model=../app/src/main/assets/tts/piper/${model.dir}/${model.onnx}",
        "--vits-tokens=../app/src/main/assets/tts/piper/${model.dir}/tokens.txt",
        "--vits-data-dir=../app/src/main/assets/espeak-ng-data",
        "--output-filename=${wavFile.absolutePath}",
        "--speed=$finalSpeed",
        segment.text
    )

    try {
        println("[Productor] Generando segmento $index: ${segment.text.take(30)}...")
        val process = ProcessBuilder(command).start()
        withContext(Dispatchers.IO) {
            process.waitFor(10, TimeUnit.SECONDS)
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

private suspend fun speakSingleSegment(
    index: Int,
    segment: NarrationSegment,
    model: TtsVoiceModel,
    profile: VoiceProfile
) {
    val sessionId = System.currentTimeMillis()
    val wavFile = File("/tmp/lab_seg_${sessionId}_single.wav")
    
    val cleanText = segment.text.trim()
    val ghostText = if (model.name.contains("Dave")) {
        if (cleanText.endsWith(".")) cleanText.dropLast(1) + " ," else "$cleanText ,"
    } else {
        if (cleanText.endsWith(".")) "$cleanText ." else "$cleanText. ."
    }
    
    val ghostSegment = segment.copy(text = ghostText)
    
    try {
        generateWav(index, ghostSegment, model, profile, wavFile)
        playWavSyncWithFilters(wavFile, profile, segment.pauseAfterMs.toLong())
    } finally {
        if (wavFile.exists()) wavFile.delete()
    }
}

private fun playWavSyncWithFilters(file: File, profile: VoiceProfile, pauseAfterMs: Long) {
    val filters = mutableListOf<String>()
    
    // 1. FORMANTES (Afectamos todo el espectro)
    val formantRate = (22050 * profile.formant).toInt()
    filters.add("asetrate=$formantRate")
    filters.add("aresample=44100")
    
    // 2. RITMO (Usamos atempo, que respeta mejor el timbre generado por el asetrate)
    val tCorr = (profile.tempo / profile.formant).coerceIn(0.5f, 2.0f)
    if (tCorr != 1.0f) {
        filters.add("atempo=$tCorr")
    }

    // 3. TONO (Rubberband solo corrige la nota musical)
    val pitchCorrection = profile.pitch / profile.formant
    filters.add("rubberband=pitch=$pitchCorrection")

    // 3. CREAR HEADROOM
    filters.add("volume=0.5") 

    // 4. Ecualización Profesional (firequalizer)
    val b = profile.bass
    val t = profile.treble
    filters.add("firequalizer=gain='if(lt(f,500),$b,if(gt(f,3000),$t,0))'")

    // 5. Vibrato (Modulación estable)
    if (profile.vibrato > 0.05f) {
        filters.add("vibrato=f=6.5:d=${profile.vibrato * 0.4f}")
    }

    // 6. Compresión Dinámica (Suavizada)
    if (profile.compression > 0.05f) {
        filters.add("compand=attacks=0.1:points=-90/-90|-45/-30|-23/-12|0/0")
    }

    // 7. Reverb/Eco
    if (profile.reverb > 0.05f) {
        val delay = (20 + (60 * profile.reverb)).toInt()
        val decay = (0.2f + (0.3f * profile.reverb))
        filters.add("aecho=0.8:0.9:$delay:$decay")
    }

    // 8. Volumen y Limitador
    val finalVol = profile.volume * 2.0f 
    filters.add("volume=$finalVol")
    filters.add("alimiter=limit=0.98") 

    // G. Suavizado y Padding (Calibrado para Tubería)
    // Reducimos el adelay al mínimo vital (50ms) para que la voz empiece casi al instante.
    filters.add("adelay=50|50")
    filters.add("afade=t=in:ss=0.05:d=0.05")
    
    // APAD INTELIGENTE COMPENSADO:
    // Piper genera silencios naturales (puntuación) de ~200-300ms.
    // Levantar el proceso ffplay toma ~100ms.
    // Total latencia base = ~400ms.
    // Solo añadimos padding extra si ProsodyDirector pide una pausa mayor a la latencia base.
    val baseHardwarePad = 0.15f // Mínimo para que el cierre de buffer no corte la voz
    val extraSemanticPause = ((pauseAfterMs - 400) / 1000.0f).coerceAtLeast(0.0f)
    val totalPadSeconds = baseHardwarePad + extraSemanticPause
    filters.add("apad=pad_dur=$totalPadSeconds")

    val filterStr = if (filters.isNotEmpty()) filters.joinToString(",") else "anull"

    println("[Consumidor] Comando FFmpeg Pipe -> FFplay: aplicando filtros...")
    
    // TUBERÍA MAESTRA: ffmpeg procesa los filtros y respeta la duración extendida,
    // luego se lo pasa a ffplay por la entrada estándar (-) para que lo reproduzca íntegro.
    val bashCommand = "ffmpeg -v quiet -i '${file.absolutePath}' -af \"$filterStr\" -f wav - | ffplay -nodisp -autoexit -i -"
    
    val command = listOf("/bin/sh", "-c", bashCommand)
    
    try {
        ProcessBuilder(command).inheritIO().start().waitFor()
    } catch (e: Exception) {
        println("❌ Error en reproducción: ${e.message}")
    }
}

data class TtsVoiceModel(val name: String, val dir: String, val onnx: String)
