package com.tj.vstplayer.audio

import android.util.Log

data class AudioEngineStats(
    val isRunning: Boolean = false,
    val deviceId: Int = 0,
    val sampleRate: Int = 0,
    val bufferSize: Int = 0,
    val framesPerBurst: Int = 0,
    val underrunCount: Int = 0,
    val channelCount: Int = 2,
    val formatName: String = "Float (32-bit)",
    val sharingMode: String = "Exclusive",
    val performanceMode: String = "LowLatency",
    val latencyMillis: Double = 0.0,
)

class AudioEngineManager {

    companion object {
        private const val TAG = "AudioEngineManager"
        private var isLibraryLoaded = false

        init {
            try {
                System.loadLibrary("vstplayer")
                isLibraryLoaded = true
                Log.i(TAG, "Native library 'vstplayer' loaded successfully")
            } catch (e: UnsatisfiedLinkError) {
                Log.e(TAG, "Failed to load native library 'vstplayer'", e)
            }
        }
    }

    fun initAudioEngine(): Boolean {
        if (!isLibraryLoaded) return false
        return nInit()
    }

    fun startAudioEngine(): Boolean {
        if (!isLibraryLoaded) return false
        return nStart()
    }

    fun stopAudioEngine(): Boolean {
        if (!isLibraryLoaded) return false
        return nStop()
    }

    fun setLiveStreamingEnabled(enabled: Boolean) {
        if (isLibraryLoaded) nSetLiveStreamingEnabled(enabled)
    }

    fun writeLivePcmData(pcmData: FloatArray, numSamples: Int, channels: Int = 2) {
        if (isLibraryLoaded) nWriteLivePcmData(pcmData, numSamples, channels)
    }

    fun getOutputPeakDb(): Float {
        return if (isLibraryLoaded) nGetOutputPeakDb() else -100.0f
    }

    fun setAudioOutputDevice(deviceId: Int): Boolean {
        if (!isLibraryLoaded) return false
        return nSetDeviceId(deviceId)
    }

    fun teardownAudioEngine() {
        if (isLibraryLoaded) {
            nTeardown()
        }
    }

    fun isRunning(): Boolean {
        return isLibraryLoaded && nIsRunning()
    }

    fun getStats(): AudioEngineStats {
        if (!isLibraryLoaded) return AudioEngineStats()
        return AudioEngineStats(
            isRunning = nIsRunning(),
            deviceId = nGetActiveDeviceId(),
            sampleRate = nGetSampleRate(),
            bufferSize = nGetBufferSize(),
            framesPerBurst = nGetFramesPerBurst(),
            underrunCount = nGetXRunCount(),
            formatName = nGetFormatName(),
            sharingMode = nGetSharingMode(),
            performanceMode = nGetPerformanceMode(),
            latencyMillis = nGetLatencyMillis()
        )
    }

    // 10-Band EQ Methods
    fun setEqEnabled(enabled: Boolean) { if (isLibraryLoaded) nSetEqEnabled(enabled) }
    fun setEqBandGain(bandIndex: Int, gainDb: Float) { if (isLibraryLoaded) nSetEqBandGain(bandIndex, gainDb) }

    // Dynamic Range Compressor Methods
    fun setCompressorEnabled(enabled: Boolean) { if (isLibraryLoaded) nSetCompressorEnabled(enabled) }
    fun setCompressorThresholdDb(thresholdDb: Float) { if (isLibraryLoaded) nSetCompressorThresholdDb(thresholdDb) }
    fun setCompressorRatio(ratio: Float) { if (isLibraryLoaded) nSetCompressorRatio(ratio) }
    fun setCompressorAttackMs(attackMs: Float) { if (isLibraryLoaded) nSetCompressorAttackMs(attackMs) }
    fun setCompressorReleaseMs(releaseMs: Float) { if (isLibraryLoaded) nSetCompressorReleaseMs(releaseMs) }
    fun setCompressorMakeupGainDb(makeupDb: Float) { if (isLibraryLoaded) nSetCompressorMakeupGainDb(makeupDb) }
    fun setCompressorWet(wet: Float) { if (isLibraryLoaded) nSetCompressorWet(wet) }
    fun getCompressorGainReductionDb(): Float { return if (isLibraryLoaded) nGetCompressorGainReductionDb() else 0.0f }

    // Digital Delay Methods
    fun setDelayEnabled(enabled: Boolean) { if (isLibraryLoaded) nSetDelayEnabled(enabled) }
    fun setDelayTimeMs(timeMs: Float) { if (isLibraryLoaded) nSetDelayTimeMs(timeMs) }
    fun setDelayFeedback(feedback: Float) { if (isLibraryLoaded) nSetDelayFeedback(feedback) }
    fun setDelayWet(wet: Float) { if (isLibraryLoaded) nSetDelayWet(wet) }

    // Reverb Methods
    fun setReverbEnabled(enabled: Boolean) { if (isLibraryLoaded) nSetReverbEnabled(enabled) }
    fun setReverbRoomSize(size: Float) { if (isLibraryLoaded) nSetReverbRoomSize(size) }
    fun setReverbDamping(damp: Float) { if (isLibraryLoaded) nSetReverbDamping(damp) }
    fun setReverbWet(wet: Float) { if (isLibraryLoaded) nSetReverbWet(wet) }
    fun setReverbDry(dry: Float) { if (isLibraryLoaded) nSetReverbDry(dry) }
    fun setReverbWidth(width: Float) { if (isLibraryLoaded) nSetReverbWidth(width) }

    // Brickwall Peak Limiter Methods
    fun setLimiterEnabled(enabled: Boolean) { if (isLibraryLoaded) nSetLimiterEnabled(enabled) }
    fun setLimiterCeilingDb(ceilingDb: Float) { if (isLibraryLoaded) nSetLimiterCeilingDb(ceilingDb) }
    fun setLimiterThresholdDb(thresholdDb: Float) { if (isLibraryLoaded) nSetLimiterThresholdDb(thresholdDb) }
    fun setLimiterReleaseMs(releaseMs: Float) { if (isLibraryLoaded) nSetLimiterReleaseMs(releaseMs) }
    fun getLimiterGainReductionDb(): Float { return if (isLibraryLoaded) nGetLimiterGainReductionDb() else 0.0f }

    fun setWavVolume(volume: Float) {
        if (isLibraryLoaded) {
            nSetWavVolume(volume)
        }
    }

    fun setMasterVolume(volume: Float) {
        if (isLibraryLoaded) {
            nSetMasterVolume(volume)
        }
    }

    fun loadAudioBuffer(pcmData: FloatArray, channels: Int, sampleRate: Int) {
        if (isLibraryLoaded) {
            nLoadAudioBuffer(pcmData, channels, sampleRate)
        }
    }

    fun playAudio() {
        if (isLibraryLoaded) {
            nPlayAudio()
        }
    }

    fun pauseAudio() {
        if (isLibraryLoaded) {
            nPauseAudio()
        }
    }

    fun stopAudio() {
        if (isLibraryLoaded) {
            nStopAudio()
        }
    }

    fun seekTo(progressRatio: Float) {
        if (isLibraryLoaded) {
            nSeekTo(progressRatio)
        }
    }

    fun setLooping(loop: Boolean) {
        if (isLibraryLoaded) {
            nSetLooping(loop)
        }
    }

    fun isAudioPlaying(): Boolean {
        return isLibraryLoaded && nIsAudioPlaying()
    }

    fun getPlaybackProgress(): Float {
        if (!isLibraryLoaded) return 0f
        return nGetPlaybackProgress()
    }

    // Native Method Declarations
    private external fun nInit(): Boolean
    private external fun nStart(): Boolean
    private external fun nStop(): Boolean
    private external fun nTeardown()
    private external fun nSetLiveStreamingEnabled(enabled: Boolean)
    private external fun nWriteLivePcmData(pcmData: FloatArray, numSamples: Int, channels: Int)
    private external fun nGetOutputPeakDb(): Float
    private external fun nSetDeviceId(deviceId: Int): Boolean
    private external fun nIsRunning(): Boolean
    private external fun nGetSampleRate(): Int
    private external fun nGetBufferSize(): Int
    private external fun nGetFramesPerBurst(): Int
    private external fun nGetXRunCount(): Int
    private external fun nGetActiveDeviceId(): Int
    private external fun nGetLatencyMillis(): Double
    private external fun nGetSharingMode(): String
    private external fun nGetPerformanceMode(): String
    private external fun nGetFormatName(): String

    private external fun nSetEqEnabled(enabled: Boolean)
    private external fun nSetEqBandGain(bandIndex: Int, gainDb: Float)

    private external fun nSetCompressorEnabled(enabled: Boolean)
    private external fun nSetCompressorThresholdDb(thresholdDb: Float)
    private external fun nSetCompressorRatio(ratio: Float)
    private external fun nSetCompressorAttackMs(attackMs: Float)
    private external fun nSetCompressorReleaseMs(releaseMs: Float)
    private external fun nSetCompressorMakeupGainDb(makeupDb: Float)
    private external fun nSetCompressorWet(wet: Float)
    private external fun nGetCompressorGainReductionDb(): Float

    private external fun nSetDelayEnabled(enabled: Boolean)
    private external fun nSetDelayTimeMs(timeMs: Float)
    private external fun nSetDelayFeedback(feedback: Float)
    private external fun nSetDelayWet(wet: Float)

    private external fun nSetReverbEnabled(enabled: Boolean)
    private external fun nSetReverbRoomSize(size: Float)
    private external fun nSetReverbDamping(damp: Float)
    private external fun nSetReverbWet(wet: Float)
    private external fun nSetReverbDry(dry: Float)
    private external fun nSetReverbWidth(width: Float)

    private external fun nSetLimiterEnabled(enabled: Boolean)
    private external fun nSetLimiterCeilingDb(ceilingDb: Float)
    private external fun nSetLimiterThresholdDb(thresholdDb: Float)
    private external fun nSetLimiterReleaseMs(releaseMs: Float)
    private external fun nGetLimiterGainReductionDb(): Float

    private external fun nSetWavVolume(volume: Float)
    private external fun nSetMasterVolume(volume: Float)
    private external fun nLoadAudioBuffer(pcmData: FloatArray, channels: Int, sampleRate: Int)
    private external fun nPlayAudio()
    private external fun nPauseAudio()
    private external fun nStopAudio()
    private external fun nSeekTo(progressRatio: Float)
    private external fun nSetLooping(loop: Boolean)
    private external fun nIsAudioPlaying(): Boolean
    private external fun nGetPlaybackProgress(): Float
}
