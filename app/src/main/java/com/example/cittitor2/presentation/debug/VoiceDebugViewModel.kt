package com.example.cittitor2.presentation.debug

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cittitor2.core.audio.AudioEngine
import com.example.cittitor2.core.audio.VoiceProfile
import com.example.cittitor2.core.audio.VoiceRegistry
import com.example.cittitor2.core.tts.SherpaTtsEngine
import com.example.cittitor2.data.db.model.NarrationEmotion
import com.example.cittitor2.data.db.model.NarrationInstruction
import com.example.cittitor2.data.db.model.NarrationSegment
import com.example.cittitor2.domain.analyzer.AmbientDetector
import com.example.cittitor2.domain.analyzer.NarrationAnalyzer
import com.example.cittitor2.presentation.reader.TtsModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VoiceDebugUIState(
    val currentPitch: Double = 1.0,
    val currentFormant: Double = 1.0,
    val currentTempo: Double = 1.0,
    val currentBass: Double = 0.0,
    val currentTreble: Double = 0.0,
    val currentReverb: Double = 0.0,
    val currentDelay: Double = 0.0,
    val currentJitter: Double = 0.0,
    val currentShimmer: Double = 0.0,
    val selectedProfileId: String = "f_narrator",
    val isEngineInitialized: Boolean = false,
    val isGenerating: Boolean = false,
    val isHighQuality: Boolean = false,
    val isAiModeEnabled: Boolean = true,
    val testText: String = "—¡Deténganse! —gritó el capitán mientras se acercaba—. No podemos permitir que el barco se hunda sin luchar."
)

class VoiceDebugViewModel(context: Context) : ViewModel() {

    private val ttsEngine = SherpaTtsEngine(context)
    private var analyzer: NarrationAnalyzer? = null
    
    private val _uiState = MutableStateFlow(VoiceDebugUIState())
    val uiState: StateFlow<VoiceDebugUIState> = _uiState.asStateFlow()

    init {
        // Cargar analizador
        viewModelScope.launch {
            val commonWords = try {
                context.assets.open("common_words_es.txt").bufferedReader().useLines { it.toSet() }
            } catch (e: Exception) { emptySet() }
            val phoneticProvider = com.example.cittitor2.domain.analyzer.PhoneticProvider(context)
            analyzer = NarrationAnalyzer(commonWords, AmbientDetector(context), phoneticProvider)
            
            restartEngine()
            
            // Cargar modelo
            try {
                ttsEngine.loadModel(TtsModel.CLAUDE_HIGH)
            } catch (e: Exception) {
                android.util.Log.e("VoiceDebug", "Error cargando modelo", e)
            }
        }
    }

    private fun restartEngine() {
        AudioEngine.stop()
        val success = AudioEngine.start(22050, 1, _uiState.value.isHighQuality)
        _uiState.update { it.copy(isEngineInitialized = success) }
        applyVoiceParams()
    }

    fun toggleHighQuality() {
        _uiState.update { it.copy(isHighQuality = !it.isHighQuality) }
        restartEngine()
    }

    fun toggleAiMode() {
        _uiState.update { it.copy(isAiModeEnabled = !it.isAiModeEnabled) }
    }

    fun onPitchChange(value: Double) {
        _uiState.update { it.copy(currentPitch = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onFormantChange(value: Double) {
        _uiState.update { it.copy(currentFormant = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onTempoChange(value: Double) {
        _uiState.update { it.copy(currentTempo = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onBassChange(value: Double) {
        _uiState.update { it.copy(currentBass = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onTrebleChange(value: Double) {
        _uiState.update { it.copy(currentTreble = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onReverbChange(value: Double) {
        _uiState.update { it.copy(currentReverb = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onDelayChange(value: Double) {
        _uiState.update { it.copy(currentDelay = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onJitterChange(value: Double) {
        _uiState.update { it.copy(currentJitter = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onShimmerChange(value: Double) {
        _uiState.update { it.copy(currentShimmer = value, selectedProfileId = "custom") }
        applyVoiceParams()
    }

    fun onProfileSelected(profile: VoiceProfile) {
        _uiState.update { 
            it.copy(
                selectedProfileId = profile.id,
                currentPitch = profile.pitch,
                currentFormant = profile.formant,
                currentTempo = profile.tempo,
                currentBass = profile.bass,
                currentTreble = profile.treble,
                currentReverb = profile.reverb,
                currentDelay = profile.delay,
                currentJitter = profile.jitter,
                currentShimmer = profile.shimmer
            )
        }
        applyVoiceParams()
    }

    private fun applyVoiceParams() {
        val s = _uiState.value
        AudioEngine.setVoiceProfile(
            s.currentPitch, s.currentFormant, s.currentTempo, s.currentBass, s.currentTreble,
            s.currentReverb, s.currentDelay, s.currentJitter, s.currentShimmer
        )
    }

    fun onTestTextChange(text: String) {
        _uiState.update { it.copy(testText = text) }
    }

    fun testVoice() {
        if (!_uiState.value.isEngineInitialized || _uiState.value.isGenerating) return

        viewModelScope.launch {
            _uiState.update { it.copy(isGenerating = true) }
            try {
                val text = _uiState.value.testText
                val instruction = if (_uiState.value.isAiModeEnabled) {
                    analyzer?.analyze(text) ?: NarrationInstruction(listOf(NarrationSegment(text = text)))
                } else {
                    NarrationInstruction(listOf(NarrationSegment(text = text)))
                }
                
                instruction.segments.forEach { segment ->
                    // 1. Aplicar perfil de voz (Si la IA detectó un personaje o emoción)
                    if (_uiState.value.isAiModeEnabled) {
                        applyAiProfile(segment)
                    }

                    // 2. Generar y reproducir segmento
                    val segmentInstruction = NarrationInstruction(listOf(segment))
                    ttsEngine.generateStreaming(segmentInstruction) { _, samples ->
                        withContext(Dispatchers.IO) {
                            AudioEngine.writeAudioData(samples, samples.size)
                        }
                    }
                    
                    // 3. Aplicar pausa técnica/sentimental
                    if (segment.pauseAfterMs > 0) {
                        delay(segment.pauseAfterMs.toLong())
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("VoiceDebug", "Error generando voz de prueba", e)
            } finally {
                _uiState.update { it.copy(isGenerating = false) }
            }
        }
    }

    private fun applyAiProfile(segment: NarrationSegment) {
        val registry = VoiceRegistry.getAllProfiles()
        val s = _uiState.value
        val profile = when {
            segment.characterName != null -> {
                registry.find { it.id == "m_robust" } ?: registry[0]
            }
            segment.emotion.name.contains("SHOUT") -> {
                val base = registry.find { it.id == s.selectedProfileId } ?: registry[0]
                base.copy(
                    pitch = base.pitch * 1.1, 
                    formant = base.formant * 1.1,
                    tempo = base.tempo * 1.2, // Más rápido en gritos
                    treble = base.treble + 4.0 // Más brillo en gritos
                )
            }
            else -> registry.find { it.id == s.selectedProfileId } ?: registry[0]
        }
        AudioEngine.setVoiceProfile(
            profile.pitch, profile.formant, profile.tempo, profile.bass, profile.treble,
            profile.reverb, profile.delay, profile.jitter, profile.shimmer
        )
    }

    override fun onCleared() {
        super.onCleared()
        AudioEngine.stop()
        ttsEngine.release()
    }
}
