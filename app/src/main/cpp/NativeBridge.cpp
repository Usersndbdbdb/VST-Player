#include <jni.h>
#include <memory>
#include "AudioEngine.h"

static std::unique_ptr<AudioEngine> gAudioEngine;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nInit(JNIEnv *env, jobject thiz) {
    if (!gAudioEngine) {
        gAudioEngine = std::make_unique<AudioEngine>();
    }
    return gAudioEngine->init() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nStart(JNIEnv *env, jobject thiz) {
    if (!gAudioEngine) {
        gAudioEngine = std::make_unique<AudioEngine>();
        if (!gAudioEngine->init()) {
            return JNI_FALSE;
        }
    }
    return gAudioEngine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nStop(JNIEnv *env, jobject thiz) {
    if (gAudioEngine) {
        return gAudioEngine->stop() ? JNI_TRUE : JNI_FALSE;
    }
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nTeardown(JNIEnv *env, jobject thiz) {
    if (gAudioEngine) {
        gAudioEngine->teardown();
        gAudioEngine.reset();
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetLiveStreamingEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    if (gAudioEngine) gAudioEngine->setLiveStreamingEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nWriteLivePcmData(JNIEnv *env, jobject thiz, jfloatArray pcmData, jint numSamples, jint channels) {
    if (!gAudioEngine || pcmData == nullptr || numSamples <= 0) return;

    jfloat *body = env->GetFloatArrayElements(pcmData, nullptr);
    if (body != nullptr) {
        gAudioEngine->writeLivePcmData(body, numSamples, channels);
        env->ReleaseFloatArrayElements(pcmData, body, JNI_ABORT);
    }
}

JNIEXPORT jfloat JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetOutputPeakDb(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getOutputPeakDb() : -100.0f;
}

JNIEXPORT jboolean JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetDeviceId(JNIEnv *env, jobject thiz, jint deviceId) {
    if (!gAudioEngine) {
        gAudioEngine = std::make_unique<AudioEngine>();
    }
    return gAudioEngine->setDeviceId(deviceId) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nIsRunning(JNIEnv *env, jobject thiz) {
    return (gAudioEngine && gAudioEngine->isRunning()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetSampleRate(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getSampleRate() : 0;
}

JNIEXPORT jint JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetBufferSize(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getBufferSize() : 0;
}

JNIEXPORT jint JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetFramesPerBurst(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getFramesPerBurst() : 0;
}

JNIEXPORT jint JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetXRunCount(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getXRunCount() : 0;
}

JNIEXPORT jint JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetActiveDeviceId(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getActiveDeviceId() : 0;
}

JNIEXPORT jdouble JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetLatencyMillis(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getLatencyMillis() : 0.0;
}

JNIEXPORT jstring JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetSharingMode(JNIEnv *env, jobject thiz) {
    const char *str = gAudioEngine ? gAudioEngine->getSharingModeName() : "Unknown";
    return env->NewStringUTF(str);
}

JNIEXPORT jstring JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetPerformanceMode(JNIEnv *env, jobject thiz) {
    const char *str = gAudioEngine ? gAudioEngine->getPerformanceModeName() : "Unknown";
    return env->NewStringUTF(str);
}

JNIEXPORT jstring JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetFormatName(JNIEnv *env, jobject thiz) {
    const char *str = gAudioEngine ? gAudioEngine->getFormatName() : "Float (32-bit)";
    return env->NewStringUTF(str);
}

// 10-Band EQ JNI Methods
JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetEqEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    if (gAudioEngine) gAudioEngine->setEqEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetEqBandGain(JNIEnv *env, jobject thiz, jint bandIndex, jfloat gainDb) {
    if (gAudioEngine) gAudioEngine->setEqBandGain(bandIndex, gainDb);
}

// Dynamic Range Compressor JNI Methods
JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    if (gAudioEngine) gAudioEngine->setCompressorEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorThresholdDb(JNIEnv *env, jobject thiz, jfloat thresholdDb) {
    if (gAudioEngine) gAudioEngine->setCompressorThresholdDb(thresholdDb);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorRatio(JNIEnv *env, jobject thiz, jfloat ratio) {
    if (gAudioEngine) gAudioEngine->setCompressorRatio(ratio);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorAttackMs(JNIEnv *env, jobject thiz, jfloat attackMs) {
    if (gAudioEngine) gAudioEngine->setCompressorAttackMs(attackMs);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorReleaseMs(JNIEnv *env, jobject thiz, jfloat releaseMs) {
    if (gAudioEngine) gAudioEngine->setCompressorReleaseMs(releaseMs);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorMakeupGainDb(JNIEnv *env, jobject thiz, jfloat makeupDb) {
    if (gAudioEngine) gAudioEngine->setCompressorMakeupGainDb(makeupDb);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetCompressorWet(JNIEnv *env, jobject thiz, jfloat wet) {
    if (gAudioEngine) gAudioEngine->setCompressorWet(wet);
}

JNIEXPORT jfloat JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetCompressorGainReductionDb(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getCompressorGainReductionDb() : 0.0f;
}

// Digital Delay JNI Methods
JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetDelayEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    if (gAudioEngine) gAudioEngine->setDelayEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetDelayTimeMs(JNIEnv *env, jobject thiz, jfloat timeMs) {
    if (gAudioEngine) gAudioEngine->setDelayTimeMs(timeMs);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetDelayFeedback(JNIEnv *env, jobject thiz, jfloat feedback) {
    if (gAudioEngine) gAudioEngine->setDelayFeedback(feedback);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetDelayWet(JNIEnv *env, jobject thiz, jfloat wet) {
    if (gAudioEngine) gAudioEngine->setDelayWet(wet);
}

// Reverb JNI Methods
JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetReverbEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    if (gAudioEngine) gAudioEngine->setReverbEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetReverbRoomSize(JNIEnv *env, jobject thiz, jfloat size) {
    if (gAudioEngine) gAudioEngine->setReverbRoomSize(size);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetReverbDamping(JNIEnv *env, jobject thiz, jfloat damp) {
    if (gAudioEngine) gAudioEngine->setReverbDamping(damp);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetReverbWet(JNIEnv *env, jobject thiz, jfloat wet) {
    if (gAudioEngine) gAudioEngine->setReverbWet(wet);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetReverbDry(JNIEnv *env, jobject thiz, jfloat dry) {
    if (gAudioEngine) gAudioEngine->setReverbDry(dry);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetReverbWidth(JNIEnv *env, jobject thiz, jfloat width) {
    if (gAudioEngine) gAudioEngine->setReverbWidth(width);
}

// Brickwall Peak Limiter JNI Methods
JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetLimiterEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    if (gAudioEngine) gAudioEngine->setLimiterEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetLimiterCeilingDb(JNIEnv *env, jobject thiz, jfloat ceilingDb) {
    if (gAudioEngine) gAudioEngine->setLimiterCeilingDb(ceilingDb);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetLimiterThresholdDb(JNIEnv *env, jobject thiz, jfloat thresholdDb) {
    if (gAudioEngine) gAudioEngine->setLimiterThresholdDb(thresholdDb);
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetLimiterReleaseMs(JNIEnv *env, jobject thiz, jfloat releaseMs) {
    if (gAudioEngine) gAudioEngine->setLimiterReleaseMs(releaseMs);
}

JNIEXPORT jfloat JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetLimiterGainReductionDb(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getLimiterGainReductionDb() : 0.0f;
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetWavVolume(JNIEnv *env, jobject thiz, jfloat volume) {
    if (gAudioEngine) {
        gAudioEngine->setWavVolume(volume);
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetMasterVolume(JNIEnv *env, jobject thiz, jfloat volume) {
    if (gAudioEngine) {
        gAudioEngine->setMasterVolume(volume);
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nLoadAudioBuffer(
        JNIEnv *env, jobject thiz, jfloatArray pcmData, jint channels, jint sampleRate) {
    if (!gAudioEngine || pcmData == nullptr) return;

    jsize len = env->GetArrayLength(pcmData);
    jfloat *body = env->GetFloatArrayElements(pcmData, nullptr);
    if (body != nullptr) {
        gAudioEngine->loadAudioBuffer(body, len, channels, sampleRate);
        env->ReleaseFloatArrayElements(pcmData, body, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nPlayAudio(JNIEnv *env, jobject thiz) {
    if (gAudioEngine) {
        gAudioEngine->playAudio();
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nPauseAudio(JNIEnv *env, jobject thiz) {
    if (gAudioEngine) {
        gAudioEngine->pauseAudio();
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nStopAudio(JNIEnv *env, jobject thiz) {
    if (gAudioEngine) {
        gAudioEngine->stopAudio();
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSeekTo(JNIEnv *env, jobject thiz, jfloat progressRatio) {
    if (gAudioEngine) {
        gAudioEngine->seekTo(progressRatio);
    }
}

JNIEXPORT void JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nSetLooping(JNIEnv *env, jobject thiz, jboolean loop) {
    if (gAudioEngine) {
        gAudioEngine->setLooping(loop == JNI_TRUE);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nIsAudioPlaying(JNIEnv *env, jobject thiz) {
    return (gAudioEngine && gAudioEngine->isAudioPlaying()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_com_tj_vstplayer_audio_AudioEngineManager_nGetPlaybackProgress(JNIEnv *env, jobject thiz) {
    return gAudioEngine ? gAudioEngine->getPlaybackProgress() : 0.0f;
}

}
