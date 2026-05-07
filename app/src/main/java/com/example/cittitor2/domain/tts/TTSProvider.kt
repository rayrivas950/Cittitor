package com.example.cittitor2.domain.tts

/**
 * Interfaz fundamental que define el patrón Strategy para los motores TTS (Text-to-Speech).
 * Permite a la aplicación cambiar de motor (Piper VITS, Sherpa-ONNX)
 * en tiempo real sin modificar la lógica del reproductor ni la UI.
 */
interface TTSProvider {
    
    /**
     * Identificador único del motor (Ej: "Sherpa-ONNX", "Piper-Clud", "Piper-Miro-High").
     */
    val engineName: String
    
    /**
     * Inicializa el motor TTS, carga de modelos en RAM y configuración de JNI.
     */
    suspend fun initialize()
    
    /**
     * Convierte texto a audio. Puede retornar un flujo continuo de bytes PCM
     * o escribir directamente a un buffer interno si el motor lo soporta.
     * 
     * @param text La frase a leer.
     */
    suspend fun synthesize(text: String)
    
    /**
     * Detiene cualquier síntesis en progreso de forma inmediata.
     */
    fun stop()
    
    /**
     * Libera los recursos de forma segura (descarga el modelo de la memoria).
     */
    fun release()
}
