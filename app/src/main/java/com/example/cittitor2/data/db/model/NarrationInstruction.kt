package com.example.cittitor2.data.db.model

/**
 * Representa las instrucciones completas de narración para un párrafo.
 */
data class NarrationInstruction(
    val segments: List<NarrationSegment>
)

/**
 * Un segmento de texto con metadatos específicos para el motor TTS.
 */
data class NarrationSegment(
    val text: String,
    val characterId: Long? = null,
    val characterName: String? = null,
    val emotion: NarrationEmotion = NarrationEmotion.NEUTRAL,
    val ambientType: AmbientType? = null,
    val intensity: Float = 0.5f,
    val speedOverride: Float? = null,
    val pauseBeforeMs: Int = 0,
    val pauseAfterMs: Int = 0,
    val suggestedGender: SuggestedGender = SuggestedGender.UNKNOWN // NUEVO: Sugerencia de voz
)

/**
 * Sugerencia de género para la voz del personaje.
 */
enum class SuggestedGender {
    MALE, FEMALE, UNKNOWN
}

/**
 * Emociones o tonos que el motor TTS intentará simular.
 */
enum class NarrationEmotion {
    NEUTRAL,
    ANGRY,
    WHISPER,
    SHOUT,
    HAPPY,
    SAD,
    SUSPENSE,
    SIGH,      
    LAUGH,     
    DOUBT,     
    GASP,      
    THOUGHT    
}

/**
 * Tipos de ambientes que pueden aplicar filtros de audio o cambios en el ritmo.
 */
enum class AmbientType {
    CAVE_ECHO,
    OPEN_AIR,
    STORM,
    TAVERN,
    SMALL_ROOM,
    NATURE,
    SILENCE
}
