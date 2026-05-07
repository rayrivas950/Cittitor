package com.example.cittitor2.domain.service

import kotlinx.coroutines.flow.StateFlow

/**
 * Interfaz para el motor de voz (TTS).
 * Desacopla la UI y el ViewModel de la implementación concreta (Sherpa-ONNX).
 */
interface SpeechManager {
    /** Estado actual de la reproducción */
    val playbackState: StateFlow<PlaybackState>

    /** Inicia la lectura de un texto en un índice específico de página */
    fun play(text: String, pageIndex: Int, sentenceIndex: Int = 0)

    /** Pausa la lectura */
    fun pause()

    /** Detiene la lectura y libera recursos */
    fun stop()

    /** Ajusta parámetros de voz */
    fun setRate(rate: Float)
    fun setPitch(pitch: Float)
}

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentPageIndex: Int = 0,
    val currentSentenceIndex: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null
)
