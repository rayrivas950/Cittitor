package com.example.cittitor2.presentation.reader

/**
 * Motores de TTS disponibles en la aplicación.
 * Usamos el formato VITS (Piper) por su excelente rendimiento en Android.
 */
enum class TtsModel(
    val id: String, 
    val displayName: String, 
    val language: String, 
    val assetPath: String,
    val onnxFilename: String,
    val jsonFilename: String = "$onnxFilename.json",
    val defaultSid: Int = 0
) {
    CLAUDE_HIGH("es_MX-claude-high", "Claude (México 🇲🇽)", "Español", "tts/piper/vits-piper-es_MX-claude-high", "es_MX-claude-high.onnx"),
    MIRO_HIGH("es_ES-miro-high", "Miro (España 🇪🇸)", "Español", "tts/piper/vits-piper-es_ES-miro-high", "es_ES-miro-high.onnx"),
    DAVEFX_MEDIUM("es_ES-davefx-medium", "Dave (España 🇪🇸)", "Español", "tts/piper/vits-piper-es_ES-davefx-medium", "es_ES-davefx.onnx")
}

/**
 * Máquina de estados de la reproducción de audio TTS.
 */
enum class TtsState {
    NOT_INITIALIZED,
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    ERROR
}
