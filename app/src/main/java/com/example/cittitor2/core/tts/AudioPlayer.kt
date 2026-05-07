package com.example.cittitor2.core.tts
import com.example.cittitor2.core.audio.AudioEngine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlin.coroutines.coroutineContext

private const val TAG = "AudioPlayer"

/**
 * Reproductor de bajo nivel para muestras PCM generadas por Sherpa-ONNX.
 * Usa AudioTrack en modo STREAM para una latencia mínima.
 */
class AudioPlayer {
    private var audioTrack: AudioTrack? = null
    private var sampleRate = 24000 // Valor por defecto, se ajusta al recibir audio

    suspend fun play(samples: FloatArray, sr: Int) {
        if (sampleRate != sr || audioTrack == null) {
            Log.d("READER_DEBUG", "Configurando AudioTrack: ${sr}Hz")
            sampleRate = sr
            setupAudioTrack()
        }

        if (AudioEngine.isEngineReady()) {
            AudioEngine.writeAudioData(samples, samples.size)
            return
        }

        val track = audioTrack ?: return
        try {
            // Protección contra clipping: Limitamos suavemente la amplitud máxima
            for (i in samples.indices) {
                if (samples[i] > 0.98f) samples[i] = 0.98f
                else if (samples[i] < -0.98f) samples[i] = -0.98f
            }

            track.play()
            var written = 0
            val totalSize = samples.size
            
            // Escribimos en ráfagas (chunks) para mayor estabilidad y respuesta
            val chunkSize = (sr * 0.1).toInt() // Trozos de 100ms
            
            while (written < totalSize) {
                coroutineContext.ensureActive()

                val toWrite = Math.min(chunkSize, totalSize - written)
                val result = track.write(samples, written, toWrite, AudioTrack.WRITE_NON_BLOCKING)
                
                if (result > 0) {
                    written += result
                } else if (result < 0) {
                    Log.e(TAG, "Error en AudioTrack.write: $result")
                    break
                }
                
                if (result == 0) {
                    delay(1)
                }
            }
        } catch (e: CancellationException) {
            // No logueamos cancelación, es un comportamiento esperado al pulsar Stop.
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error reproduciendo audio", e)
        }
    }

    private fun setupAudioTrack() {
        audioTrack?.release()

        val minBufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )

        val bufferSize = minBufferSize * 4
        
        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        
        Log.d("READER_DEBUG", "AudioTrack inicializado. BufferSize: $bufferSize bytes")
    }

    fun stop() {
        audioTrack?.stop()
        audioTrack?.flush()
    }

    fun pause() {
        audioTrack?.pause()
    }

    fun resume() {
        audioTrack?.play()
    }

    fun release() {
        audioTrack?.stop()
        audioTrack?.release()
        audioTrack = null
    }
}
