package com.example.cittitor2.domain.tts

import com.example.cittitor2.data.db.model.NarrationEmotion
import com.example.cittitor2.presentation.reader.TtsModel

/**
 * Perfil de voz para una emoción específica.
 * Contiene los parámetros de timbre/color de la voz.
 * La pausa entre segmentos es responsabilidad exclusiva del ProsodyDirector.
 *
 * @param speed     Velocidad nativa de Piper (1.0 = normal). Se multiplica por userSpeedMultiplier.
 * @param pitch     Tono musical (1.0 = natural). Aplicado por Rubber Band vía AudioEngine.
 * @param formant   Tamaño percibido de la cavidad vocal (1.0 = natural). Rubber Band.
 * @param volume    Factor de amplitud del segmento (1.0 = sin cambio).
 * @param bass      Ganancia de graves en dB. BiQuad EQ.
 * @param treble    Ganancia de agudos en dB. BiQuad EQ.
 */
data class EmotionVoiceProfile(
    val speed: Float,
    val pitch: Double,
    val formant: Double,
    val volume: Float,
    val bass: Double,
    val treble: Double,
    val reverb: Double = 0.0,
    val jitter: Double = 0.0,
    val shimmer: Double = 0.0
)

// ---------------------------------------------------------------------------
//  Perfiles de Fábrica — Claude (es_MX-claude-high)
//  Calibrados empíricamente en el Laboratorio Visual de Escritorio (2026-05-08)
// ---------------------------------------------------------------------------
private val CLAUDE_PROFILES: Map<NarrationEmotion, EmotionVoiceProfile> = mapOf(

    // ── Base del narrador ──────────────────────────────────────────────────
    NarrationEmotion.NEUTRAL  to EmotionVoiceProfile(speed = 1.05f, pitch = 1.04, formant = 1.04, volume = 1.00f, bass = -2.72, treble = 2.40),

    // ── Emociones con perfil = NEUTRAL (sin variación tímbrica) ───────────
    NarrationEmotion.SIGH     to EmotionVoiceProfile(speed = 1.05f, pitch = 1.04, formant = 1.04, volume = 1.00f, bass = -2.72, treble = 2.40),
    NarrationEmotion.GASP     to EmotionVoiceProfile(speed = 1.05f, pitch = 1.04, formant = 1.04, volume = 1.00f, bass = -2.72, treble = 2.40),
    NarrationEmotion.DOUBT    to EmotionVoiceProfile(speed = 1.05f, pitch = 1.04, formant = 1.04, volume = 1.00f, bass = -2.72, treble = 2.40),
    NarrationEmotion.THOUGHT  to EmotionVoiceProfile(speed = 1.05f, pitch = 1.04, formant = 1.04, volume = 1.00f, bass = -2.72, treble = 2.40),

    // ── Alta energía ───────────────────────────────────────────────────────
    NarrationEmotion.SHOUT    to EmotionVoiceProfile(speed = 1.20f, pitch = 1.00, formant = 1.08, volume = 1.40f, bass =  2.01, treble = 2.01),
    NarrationEmotion.ANGRY    to EmotionVoiceProfile(speed = 1.20f, pitch = 1.00, formant = 1.08, volume = 1.40f, bass =  2.01, treble = 2.01),

    // ── Baja energía / oscuro ──────────────────────────────────────────────
    NarrationEmotion.WHISPER  to EmotionVoiceProfile(speed = 0.85f, pitch = 0.98, formant = 0.95, volume = 0.80f, bass = -4.02, treble = -5.09),
    NarrationEmotion.SAD      to EmotionVoiceProfile(speed = 0.85f, pitch = 0.98, formant = 0.95, volume = 0.80f, bass = -4.02, treble = -5.09),

    // ── Alegría ────────────────────────────────────────────────────────────
    NarrationEmotion.HAPPY    to EmotionVoiceProfile(speed = 1.10f, pitch = 1.05, formant = 1.10, volume = 1.15f, bass =  1.02, treble = 3.02),

    // ── Suspense / tensión ────────────────────────────────────────────────
    NarrationEmotion.SUSPENSE to EmotionVoiceProfile(speed = 1.06f, pitch = 0.98, formant = 1.02, volume = 0.90f, bass = -1.01, treble = 0.00),

    // ── Risa ──────────────────────────────────────────────────────────────
    NarrationEmotion.LAUGH    to EmotionVoiceProfile(speed = 1.10f, pitch = 1.05, formant = 1.10, volume = 1.15f, bass =  1.02, treble = 3.02)
)

/**
 * Retorna el mapa de perfiles emocionales para el modelo TTS seleccionado.
 * Dave y Miro usarán el perfil de Claude como fallback hasta ser calibrados.
 */
fun getVoiceProfilesFor(model: TtsModel): Map<NarrationEmotion, EmotionVoiceProfile> {
    return when (model) {
        TtsModel.CLAUDE_HIGH    -> CLAUDE_PROFILES
        TtsModel.MIRO_HIGH      -> CLAUDE_PROFILES   // TODO: calibrar Miro
        TtsModel.DAVEFX_MEDIUM  -> CLAUDE_PROFILES   // TODO: calibrar Dave
    }
}

/**
 * Obtiene el perfil de una emoción específica para un modelo dado.
 * Si la emoción no tiene perfil propio, cae en NEUTRAL.
 */
fun getEmotionProfile(model: TtsModel, emotion: NarrationEmotion): EmotionVoiceProfile {
    val profiles = getVoiceProfilesFor(model)
    return profiles[emotion] ?: profiles[NarrationEmotion.NEUTRAL]!!
}
