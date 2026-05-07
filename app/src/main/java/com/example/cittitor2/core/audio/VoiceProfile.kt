package com.example.cittitor2.core.audio

/**
 * Representa la configuración de modulación de una voz.
 */
data class VoiceProfile(
    val id: String,
    val name: String,
    val pitch: Double,
    val formant: Double,
    val tempo: Double = 1.0,
    val bass: Double = 0.0,
    val treble: Double = 0.0,
    val reverb: Double = 0.0,
    val delay: Double = 0.0,
    val jitter: Double = 0.0,
    val shimmer: Double = 0.0,
    val description: String = ""
)

/**
 * Registro de voces predefinidas según el plan de implementación.
 */
object VoiceRegistry {

    // Clase Base FEMENINA (Basada en el modelo TTS Femenino)
    val FEMALE_PROFILES = listOf(
        VoiceProfile(
            id = "f_narrator",
            name = "Narradora (Base)",
            pitch = 1.0,
            formant = 1.0,
            description = "Voz original del modelo sin modificaciones."
        ),
        VoiceProfile(
            id = "f_soft",
            name = "Voz Femenina Fina",
            pitch = 1.07,
            formant = 1.12,
            description = "Voz más aguda y suave, tono jovial."
        ),
        VoiceProfile(
            id = "f_deep",
            name = "Voz Femenina Grave",
            pitch = 0.94,
            formant = 0.88,
            description = "Voz más autoritaria y profunda."
        )
    )

    // Clase Base MASCULINA (Modulada desde base femenina)
    val MALE_PROFILES = listOf(
        VoiceProfile(
            id = "m_average",
            name = "Hombre Promedio",
            pitch = 0.82,
            formant = 0.78,
            description = "Modulación drástica para simular rango masculino."
        ),
        VoiceProfile(
            id = "m_robust",
            name = "Hombre Robusto",
            pitch = 0.73,
            formant = 0.68,
            description = "Voz masculina profunda y resonante."
        ),
        VoiceProfile(
            id = "m_high",
            name = "Hombre Agudo",
            pitch = 0.88,
            formant = 0.82,
            description = "Hombre joven o con voz más ligera."
        )
    )

    fun getAllProfiles() = FEMALE_PROFILES + MALE_PROFILES

    fun getProfileById(id: String) = getAllProfiles().find { it.id == id } ?: FEMALE_PROFILES[0]
}
