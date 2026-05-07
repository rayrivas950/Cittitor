package com.example.cittitor2.data.tts

import com.example.cittitor2.domain.tts.TTSProvider

/**
 * Implementación del TTSProvider orientada a usar motores ONNX a través de Sherpa-ONNX.
 * Ideal para modelos VITS como Piper.
 */
class SherpaTTSProvider : TTSProvider {

    override val engineName: String = "Sherpa-ONNX-Piper"

    override suspend fun initialize() {
        // TODO: Instanciar SherpaOnnxOfflineTts
        // Load model config map, tokens, and inference parameters
    }

    override suspend fun synthesize(text: String) {
        // TODO: Enviar texto al motor SherpaONNX y emitir el audio hacia el AudioTrack
    }

    override fun stop() {
        // TODO: Flush buffers
    }

    override fun release() {
        // TODO: Destruir la instancia C++ del Obejto Sherpa
    }
}
