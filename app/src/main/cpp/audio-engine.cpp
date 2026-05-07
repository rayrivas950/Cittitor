#include <jni.h>
#include <string>
#include <cmath>
#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif
#include <android/log.h>
#include <mutex>
#include <queue>
#include <vector>
#include <memory>
#include <random>
#include <algorithm>

#include <oboe/Oboe.h>
#include "rubberband/RubberBandStretcher.h"

#define TAG "AudioEngineNative"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

using namespace oboe;
using namespace RubberBand;

// --- UTILIDAD DE FILTRADO (BiQuad) ---
class Biquad {
public:
    double b0, b1, b2, a1, a2;
    double x1, x2, y1, y2;

    Biquad() : x1(0), x2(0), y1(0), y2(0) {}

    void setLowShelf(double sampleRate, double freq, double gainDb) {
        double w0 = 2 * M_PI * freq / sampleRate;
        double alpha = sin(w0) / 2.0 * sqrt(2.0);
        double A = pow(10.0, gainDb / 40.0);
        double cosw0 = cos(w0);
        double sqrtA = sqrt(A);

        b0 = A * ((A + 1.0) - (A - 1.0) * cosw0 + 2.0 * sqrtA * alpha);
        b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosw0);
        b2 = A * ((A + 1.0) - (A - 1.0) * cosw0 - 2.0 * sqrtA * alpha);
        double a0 = (A + 1.0) + (A - 1.0) * cosw0 + 2.0 * sqrtA * alpha;
        a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosw0);
        a2 = (A + 1.0) + (A - 1.0) * cosw0 - 2.0 * sqrtA * alpha;

        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;
    }

    void setHighShelf(double sampleRate, double freq, double gainDb) {
        double w0 = 2 * M_PI * freq / sampleRate;
        double alpha = sin(w0) / 2.0 * sqrt(2.0);
        double A = pow(10.0, gainDb / 40.0);
        double cosw0 = cos(w0);
        double sqrtA = sqrt(A);

        b0 = A * ((A + 1.0) + (A - 1.0) * cosw0 + 2.0 * sqrtA * alpha);
        b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosw0);
        b2 = A * ((A + 1.0) + (A - 1.0) * cosw0 - 2.0 * sqrtA * alpha);
        double a0 = (A + 1.0) - (A - 1.0) * cosw0 + 2.0 * sqrtA * alpha;
        a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosw0);
        a2 = (A + 1.0) - (A - 1.0) * cosw0 - 2.0 * sqrtA * alpha;

        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;
    }

    float process(float in) {
        float out = b0 * in + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
        x2 = x1; x1 = in;
        y2 = y1; y1 = out;
        return out;
    }

    void setLowPass(double sampleRate, double freq) {
        double w0 = 2 * M_PI * freq / sampleRate;
        double cosw0 = cos(w0);
        double alpha = sin(w0) / 2.0 * sqrt(2.0); // Q = 0.707

        b0 = (1.0 - cosw0) / 2.0;
        b1 = 1.0 - cosw0;
        b2 = (1.0 - cosw0) / 2.0;
        double a0 = 1.0 + alpha;
        a1 = -2.0 * cosw0;
        a2 = 1.0 - alpha;

        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;
    }
};

// --- EFECTO: DELAY ---
class DelayLine {
private:
    std::vector<float> buffer;
    int writeIndex = 0;
    int delaySamps = 0;
public:
    void init(int maxSamps) { buffer.assign(maxSamps, 0.0f); }
    void setDelay(int samps) { delaySamps = samps; }
    float process(float in, float feedback, float mix) {
        int readIndex = (writeIndex - delaySamps + buffer.size()) % buffer.size();
        float delayed = buffer[readIndex];
        buffer[writeIndex] = in + (delayed * feedback);
        writeIndex = (writeIndex + 1) % buffer.size();
        return (in * (1.0f - mix)) + (delayed * mix);
    }
};

// --- EFECTO: REVERB (Sencillo) ---
class SimpleReverb {
private:
    DelayLine combs[4];
    float combFilters[4] = {0.7f, 0.72f, 0.75f, 0.77f};
public:
    void init(int sampleRate) {
        combs[0].init(sampleRate * 0.050); combs[0].setDelay(sampleRate * 0.029);
        combs[1].init(sampleRate * 0.050); combs[1].setDelay(sampleRate * 0.034);
        combs[2].init(sampleRate * 0.050); combs[2].setDelay(sampleRate * 0.041);
        combs[3].init(sampleRate * 0.050); combs[3].setDelay(sampleRate * 0.045);
    }
    float process(float in, float feedback, float mix) {
        float out = 0;
        for(int i=0; i<4; i++) out += combs[i].process(in, feedback, 1.0f);
        return (in * (1.0f - mix)) + (out * 0.25f * mix);
    }
};

class VoiceEngine : public AudioStreamDataCallback {
private:
    std::shared_ptr<AudioStream> mStream;
    RubberBandStretcher* mStretcher = nullptr;
    
    std::mutex mQueueMutex;
    std::queue<float> mAudioQueue;

    int mSampleRate = 22050; // Sherpa-onnx defecto aproximado
    int mChannels = 1;
    bool mUseHighQuality = false; // R2 (Faster) by default
    bool mSmoothing = false;

    // Herramientas de Timbre, Tempo y Especiales
    Biquad mLowShelf, mHighShelf, mNoiseFilter;
    DelayLine mDelay;
    SimpleReverb mReverb;

    // Parámetros de efectos
    float mReverbMix = 0.0f, mReverbFeed = 0.5f;
    float mDelayMix = 0.0f, mDelayFeed = 0.4f;
    float mJitter = 0.0f, mShimmer = 0.0f;
    float mLimiterThreshold = 0.95f;

    // Generador aleatorio para humanización
    std::mt19937 mRandomGen;
    std::uniform_real_distribution<float> mDist{-1.0f, 1.0f};

public:
    VoiceEngine() : mRandomGen(std::random_device{}()) {}

    ~VoiceEngine() {
        shutdown();
    }

    bool init(int sampleRate, int channels, bool highQuality = false) {
        LOGD("Inicializando motor: %d Hz, %d canales, HQ: %s", sampleRate, channels, highQuality ? "SI" : "NO");
        mSampleRate = sampleRate;
        mChannels = channels;
        mUseHighQuality = highQuality;

        // 1. Configurar Rubber Band
        size_t options = RubberBandStretcher::OptionProcessRealTime |
                         RubberBandStretcher::OptionPitchHighConsistency |
                         RubberBandStretcher::OptionFormantPreserved;
        
        if (mUseHighQuality) {
            options |= RubberBandStretcher::OptionEngineFiner; // Activa Motor R3
            options |= RubberBandStretcher::OptionWindowLong;  // Ventana larga para mayor calidez
        } else {
            options |= RubberBandStretcher::OptionEngineFaster;
        }

        if (mSmoothing) {
            options |= RubberBandStretcher::OptionSmoothingOn;
        }
        
        mStretcher = new RubberBandStretcher(mSampleRate, mChannels, options);

        // 2. Inicializar EQ y Efectos
        mLowShelf.setLowShelf(mSampleRate, 250, 0);
        mHighShelf.setHighShelf(mSampleRate, 6000, 0);
        mNoiseFilter.setLowPass(mSampleRate, 12000); // Filtro anticiseo
        
        mDelay.init(mSampleRate); // 1 sec max delay
        mDelay.setDelay(mSampleRate * 0.3); // 300ms default
        mReverb.init(mSampleRate);

        // 3. Configurar Oboe
        AudioStreamBuilder builder;
        builder.setFormat(AudioFormat::Float)
               ->setChannelCount(mChannels)
               ->setSampleRate(mSampleRate)
               ->setPerformanceMode(mUseHighQuality ? PerformanceMode::PowerSaving : PerformanceMode::LowLatency)
               ->setSharingMode(SharingMode::Shared)
               ->setDataCallback(this);

        Result result = builder.openStream(mStream);
        if (result != Result::OK) {
            LOGE("Fallo al abrir Oboe stream: %s", convertToText(result));
            return false;
        }

        mStream->requestStart();
        return true;
    }

    void shutdown() {
        if (mStream) {
            mStream->requestStop();
            mStream->close();
            mStream.reset();
        }
        if (mStretcher) {
            delete mStretcher;
            mStretcher = nullptr;
        }
    }

    void setParameters(double pitch, double formant, double tempo, double bass, double treble, 
                       double reverb = 0.0, double delay = 0.0, double jitter = 0.0, double shimmer = 0.0) {
        if (mStretcher) {
            mStretcher->setPitchScale(pitch);
            if (mUseHighQuality) mStretcher->setFormantScale(formant);
            mStretcher->setTimeRatio(1.0 / tempo);

            mLowShelf.setLowShelf(mSampleRate, 300, bass);
            mHighShelf.setHighShelf(mSampleRate, 5000, treble);
            
            mReverbMix = (float)reverb;
            mDelayMix = (float)delay;
            mJitter = (float)jitter;
            mShimmer = (float)shimmer;
        }
    }

    void processAndEnqueue(const float* inputData, int numFrames) {
        if (!mStretcher) return;

        // Rubber Band toma arreglos de canales (const float *const *inputs)
        const float* inputs[1] = { inputData };
        
        // El último bloque indica si es el final. Asumimos streaming continuo.
        mStretcher->process(inputs, numFrames, false);

        int available = mStretcher->available();
        if (available > 0) {
            std::vector<float> outChannel(available);
            float* outputs[1] = { outChannel.data() };
            mStretcher->retrieve(outputs, available);

            std::lock_guard<std::mutex> lock(mQueueMutex);
            for (int i = 0; i < available; ++i) {
                mAudioQueue.push(outChannel[i]);
            }
        }
    }

    // Callback de reproducción de Oboe. (Real-Time Thread)
    DataCallbackResult onAudioReady(AudioStream *audioStream, void *audioData, int32_t numFrames) override {
        float* floatData = static_cast<float*>(audioData);
        
        std::lock_guard<std::mutex> lock(mQueueMutex);
        for (int i = 0; i < numFrames; ++i) {
            if (!mAudioQueue.empty()) {
                float sample = mAudioQueue.front();
                mAudioQueue.pop();

                // --- PROCESAMIENTO POST-RUBBERBAND ---
                // 1. Humanización (Shimmer/Jitter micro-variaciones)
                float volMod = 1.0f + (mDist(mRandomGen) * mShimmer);
                sample *= volMod;

                // 2. Aplicar EQ y Limpieza de Ruido
                sample = mLowShelf.process(sample);
                sample = mHighShelf.process(sample);
                sample = mNoiseFilter.process(sample);
                
                // 3. Efectos Espaciales
                sample = mDelay.process(sample, mDelayFeed, mDelayMix);
                sample = mReverb.process(sample, mReverbFeed, mReverbMix);

                // 4. Limitador Soft-Clip
                if (sample > mLimiterThreshold) sample = mLimiterThreshold;
                else if (sample < -mLimiterThreshold) sample = -mLimiterThreshold;

                floatData[i] = sample;
            } else {
                floatData[i] = 0.0f; // Silencio
            }
        }
        return DataCallbackResult::Continue;
    }
};

// Singleton para el engine
static VoiceEngine g_engine;

extern "C"
JNIEXPORT jstring JNICALL
Java_com_example_cittitor2_core_audio_AudioEngine_getNativeStatus(JNIEnv* env, jobject /* this */) {
    LOGD("Motor de audio nativo inicializado correctamente");
    return env->NewStringUTF("Audio Engine Online (C++)");
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_example_cittitor2_core_audio_AudioEngine_initAudio(JNIEnv* env, jobject /* this */, jint sampleRate, jint channels, jboolean highQuality) {
    return g_engine.init(sampleRate, channels, highQuality == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_cittitor2_core_audio_AudioEngine_shutdownAudio(JNIEnv* env, jobject /* this */) {
    g_engine.shutdown();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_cittitor2_core_audio_AudioEngine_setVoiceProfile(JNIEnv* env, jobject /* this */, 
    jdouble pitch, jdouble formant, jdouble tempo, jdouble bass, jdouble treble,
    jdouble reverb, jdouble delay, jdouble jitter, jdouble shimmer) {
    g_engine.setParameters(pitch, formant, tempo, bass, treble, reverb, delay, jitter, shimmer);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_cittitor2_core_audio_AudioEngine_writeAudioData(JNIEnv* env, jobject /* this */, jfloatArray audioData, jint numFrames) {
    jfloat* data = env->GetFloatArrayElements(audioData, nullptr);
    if (data != nullptr) {
        g_engine.processAndEnqueue(data, numFrames);
        env->ReleaseFloatArrayElements(audioData, data, JNI_ABORT);
    }
}
