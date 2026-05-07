package com.example.cittitor2.core.audio

/**
 * Puente JNI para el motor de audio nativo desarrollado en C++.
 * Gestiona la carga de la librería 'audio-engine' y las llamadas a Oboe / Rubber Band.
 */
object AudioEngine {
    
    private var isInitialized = false

    init {
        try {
            System.loadLibrary("audio-engine")
        } catch (e: Exception) {
            android.util.Log.e("AudioEngine", "ALERTA: No se pudo cargar la librería nativa audio-engine.", e)
        }
    }

    fun isEngineReady() = isInitialized

    /**
     * Prueba de conectividad con el motor nativo.
     */
    external fun getNativeStatus(): String

    /**
     * Inicializa el motor Oboe y Rubber Band.
     */
    fun start(sampleRate: Int, channels: Int, highQuality: Boolean = false): Boolean {
        if (isInitialized) return true
        isInitialized = initAudio(sampleRate, channels, highQuality)
        return isInitialized
    }

    /**
     * Apaga y limpia recursos del motor de audio.
     */
    fun stop() {
        if (isInitialized) {
            shutdownAudio()
            isInitialized = false
        }
    }

    private external fun initAudio(sampleRate: Int, channels: Int, highQuality: Boolean): Boolean
    private external fun shutdownAudio()

    /**
     * Ajusta el perfil de voz en tiempo real usando Rubber Band, BiQuad EQ y efectos espaciales.
     * @param pitch Factor de Pitch (1.0 = normal).
     * @param formant Factor de Formante (1.0 = normal).
     * @param tempo Factor de Velocidad (1.0 = normal).
     * @param bass Ganancia de graves en dB.
     * @param treble Ganancia de agudos en dB.
     * @param reverb Mix de Reverb (0.0 a 1.0).
     * @param delay Mix de Delay (0.0 a 1.0).
     * @param jitter Variación aleatoria de frecuencia (0.0 a 1.0).
     * @param shimmer Variación aleatoria de amplitud (0.0 a 1.0).
     */
    external fun setVoiceProfile(
        pitch: Double, 
        formant: Double, 
        tempo: Double, 
        bass: Double, 
        treble: Double,
        reverb: Double,
        delay: Double,
        jitter: Double,
        shimmer: Double
    )

    /**
     * Empuja PCM generado por Sherpa al buffer nativo (que procesará y entregará a Oboe).
     * @param audioData El array de muestras en Float (-1.0f a 1.0f)
     * @param numFrames Cantidad de frames a pasar (usualmente data.size si es mono)
     */
    external fun writeAudioData(audioData: FloatArray, numFrames: Int)
}
