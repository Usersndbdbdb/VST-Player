#ifndef VSTPLAYER_AUDIO_ENGINE_H
#define VSTPLAYER_AUDIO_ENGINE_H

#include <oboe/Oboe.h>
#include <atomic>
#include <cmath>
#include <memory>
#include <vector>
#include <mutex>
#include <android/log.h>

#include "dsp_core/DspChain.h"

#define LOG_TAG "AudioEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

class AudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool init();
    bool start();
    bool stop();
    void teardown();

    // Live System Audio Streaming Controls
    void setLiveStreamingEnabled(bool enabled);
    bool isLiveStreaming() const { return mIsLiveStreaming.load(); }
    void writeLivePcmData(const float *pcmData, int32_t numSamples, int32_t channels = 2);
    float getOutputPeakDb();
    size_t getLiveRingBufferOccupancy() const;
    uint64_t getOverflowCount() const { return mOverflowCount.load(); }
    uint64_t getUnderflowCount() const { return mUnderflowCount.load(); }

    // Audio Output Device Routing
    bool setDeviceId(int32_t deviceId);
    int32_t getDeviceId() const { return mDeviceId.load(); }
    int32_t getActiveDeviceId() const;

    // Detailed Hardware Stream Metrics & Reporting
    bool isRunning() const { return mIsRunning.load(); }
    int32_t getSampleRate() const;
    int32_t getChannelCount() const;
    int32_t getBufferSize() const;
    int32_t getFramesPerBurst() const;
    int32_t getXRunCount() const;
    double getLatencyMillis() const;
    const char* getSharingModeName() const;
    const char* getPerformanceModeName() const;
    const char* getFormatName() const;

    // 10-Band EQ DSP Controls
    void setEqEnabled(bool enabled);
    void setEqBandGain(int bandIndex, float gainDb);
    bool isEqEnabled() const;
    float getEqBandGain(int bandIndex) const;

    // Dynamic Range Compressor DSP Controls
    void setCompressorEnabled(bool enabled);
    void setCompressorThresholdDb(float thresholdDb);
    void setCompressorRatio(float ratio);
    void setCompressorAttackMs(float attackMs);
    void setCompressorReleaseMs(float releaseMs);
    void setCompressorMakeupGainDb(float makeupDb);
    void setCompressorWet(float wet);
    bool isCompressorEnabled() const;
    float getCompressorGainReductionDb() const;

    // Digital Delay DSP Controls
    void setDelayEnabled(bool enabled);
    void setDelayTimeMs(float timeMs);
    void setDelayFeedback(float feedback);
    void setDelayWet(float wet);
    bool isDelayEnabled() const;
    float getDelayTimeMs() const;
    float getDelayFeedback() const;
    float getDelayWet() const;

    // Reverb DSP Controls
    void setReverbEnabled(bool enabled);
    void setReverbRoomSize(float size);
    void setReverbDamping(float damp);
    void setReverbWet(float wet);
    void setReverbDry(float dry);
    void setReverbWidth(float width);
    bool isReverbEnabled() const;
    float getReverbRoomSize() const;
    float getReverbDamping() const;
    float getReverbWet() const;

    // Brickwall Peak Limiter DSP Controls
    void setLimiterEnabled(bool enabled);
    void setLimiterCeilingDb(float ceilingDb);
    void setLimiterThresholdDb(float thresholdDb);
    void setLimiterReleaseMs(float releaseMs);
    bool isLimiterEnabled() const;
    float getLimiterGainReductionDb() const;

    // Audio Buffer Transport Controls
    void loadAudioBuffer(const float *sampleData, int32_t totalSamples, int32_t channels, int32_t sampleRate);
    void playAudio();
    void pauseAudio();
    void stopAudio();
    void seekTo(float progressRatio);
    void setLooping(bool loop);
    bool isAudioPlaying() const { return mIsAudioPlaying.load(); }
    float getPlaybackProgress() const;

    // Volume Controls
    void setWavVolume(float volume);
    void setMasterVolume(float volume);
    float getWavVolume() const { return mTrackVol.load(); }
    float getMasterVolume() const { return mDspChain.params().outputGainDb.load(); }

    // Oboe Callbacks
    oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream *oboeStream,
            void *audioData,
            int32_t numFrames) override;

    void onErrorAfterClose(
            oboe::AudioStream *oboeStream,
            oboe::Result error) override;

private:
    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mIsRunning{false};
    std::atomic<int32_t> mDeviceId{oboe::kUnspecified};

    // SPSC Bounded Stereo Frame Ring Buffer (192,000 stereo frames = 384,000 floats = 4s @ 48kHz)
    static constexpr size_t LIVE_BUFFER_CAPACITY_FRAMES = 192000;
    static constexpr size_t LIVE_BUFFER_CAPACITY_FLOATS = LIVE_BUFFER_CAPACITY_FRAMES * 2;

    std::vector<float> mLiveRingBuffer;
    std::atomic<size_t> mLiveReadFrame{0};
    std::atomic<size_t> mLiveWriteFrame{0};
    std::atomic<uint64_t> mOverflowCount{0};
    std::atomic<uint64_t> mUnderflowCount{0};
    std::atomic<bool> mIsLiveStreaming{false};
    std::atomic<float> mOutputPeak{0.0f};

    // Multichannel Frame Leftover Buffer (up to 8 channels: 7.1 surround)
    static constexpr size_t MAX_CHANNELS = 8;
    float mLeftoverChannelBuffer[MAX_CHANNELS]{};
    size_t mLeftoverChannelCount{0};

    // Preallocated Subchunk Conversion Storage (4096 floats = 2048 stereo frames)
    static constexpr size_t SUBCHUNK_STEREO_FLOATS = 4096;
    float mSubchunkStereoBuffer[SUBCHUNK_STEREO_FLOATS]{};

    // Writer Synchronization (Serializes producers outside Oboe audio callback)
    std::mutex mWriterMutex;

    std::atomic<float> mTrackVol{1.0f};

    // Standalone C++17 dsp_core Module
    dsp_core::DspChain mDspChain;

    int32_t mSampleRate{48000};

    // Audio File Buffer Playback
    std::vector<float> mAudioBuffer;
    std::atomic<size_t> mPlaybackIndex{0};
    std::atomic<int32_t> mBufferChannels{2};
    std::atomic<bool> mIsAudioPlaying{false};
    std::atomic<bool> mIsLooping{true};
    std::mutex mBufferMutex;

    bool createPlaybackStream();
};

#endif // VSTPLAYER_AUDIO_ENGINE_H
