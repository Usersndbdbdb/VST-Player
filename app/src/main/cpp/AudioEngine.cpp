#include "AudioEngine.h"
#include <algorithm>

AudioEngine::AudioEngine() {
    mLiveRingBuffer.assign(LIVE_BUFFER_CAPACITY_FLOATS, 0.0f);
}

AudioEngine::~AudioEngine() {
    teardown();
}

bool AudioEngine::init() {
    return createPlaybackStream();
}

bool AudioEngine::createPlaybackStream() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Exclusive)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    int32_t targetDeviceId = mDeviceId.load();
    if (targetDeviceId != oboe::kUnspecified) {
        builder.setDeviceId(targetDeviceId);
    }

    oboe::Result result = builder.openStream(mStream);
    if (result != oboe::Result::OK) {
        LOGE("Failed to open Oboe stream in Exclusive mode (device %d): %s. Retrying in Shared mode...",
             targetDeviceId, oboe::convertToText(result));
        builder.setSharingMode(oboe::SharingMode::Shared);
        result = builder.openStream(mStream);
    }

    if (result != oboe::Result::OK) {
        LOGE("Failed to open Oboe stream: %s", oboe::convertToText(result));
        return false;
    }

    mSampleRate = mStream->getSampleRate();
    float sr = static_cast<float>(mSampleRate);

    mDspChain.prepare(sr, 1024, 2);

    LOGI("Audio Stream Opened Successfully on Device ID %d! Sample Rate: %d, Channels: %d, Buffer: %d",
         mStream->getDeviceId(), mSampleRate, mStream->getChannelCount(), mStream->getBufferSizeInFrames());
    return true;
}

void AudioEngine::setLiveStreamingEnabled(bool enabled) {
    mIsLiveStreaming.store(enabled, std::memory_order_release);
    if (!enabled) {
        std::lock_guard<std::mutex> lock(mWriterMutex);
        mLiveReadFrame.store(0, std::memory_order_release);
        mLiveWriteFrame.store(0, std::memory_order_release);
        mLeftoverChannelCount = 0;
        std::fill(std::begin(mLeftoverChannelBuffer), std::end(mLeftoverChannelBuffer), 0.0f);
    }
}

size_t AudioEngine::getLiveRingBufferOccupancy() const {
    size_t writeFrame = mLiveWriteFrame.load(std::memory_order_relaxed);
    size_t readFrame = mLiveReadFrame.load(std::memory_order_relaxed);
    return (writeFrame + LIVE_BUFFER_CAPACITY_FRAMES - readFrame) % LIVE_BUFFER_CAPACITY_FRAMES;
}

void AudioEngine::writeLivePcmData(const float *pcmData, int32_t numSamples, int32_t channels) {
    if (!mIsLiveStreaming.load(std::memory_order_acquire) || pcmData == nullptr || numSamples <= 0) return;

    int inChannels = (channels <= 1) ? 1 : ((channels > static_cast<int32_t>(MAX_CHANNELS)) ? static_cast<int32_t>(MAX_CHANNELS) : channels);
    if (inChannels == 3 || inChannels == 5 || inChannels == 7) {
        LOGW("Unsupported channel layout count: %d. Rejecting write.", inChannels);
        return;
    }

    std::lock_guard<std::mutex> lock(mWriterMutex);
    if (!mIsLiveStreaming.load(std::memory_order_acquire)) return;

    size_t inSampleIdx = 0;
    size_t subchunkFloatIdx = 0;

    auto flushSubchunk = [&]() {
        size_t framesToWrite = subchunkFloatIdx / 2;
        if (framesToWrite == 0) return;

        size_t writeFrame = mLiveWriteFrame.load(std::memory_order_relaxed);
        size_t readFrame = mLiveReadFrame.load(std::memory_order_acquire);

        size_t availableReadFrames = (writeFrame + LIVE_BUFFER_CAPACITY_FRAMES - readFrame) % LIVE_BUFFER_CAPACITY_FRAMES;
        size_t availableWriteFrames = LIVE_BUFFER_CAPACITY_FRAMES - 1 - availableReadFrames;

        size_t framesAccepted = std::min(framesToWrite, availableWriteFrames);
        if (framesAccepted < framesToWrite) {
            mOverflowCount.fetch_add(framesToWrite - framesAccepted, std::memory_order_relaxed);
        }

        for (size_t f = 0; f < framesAccepted; ++f) {
            size_t bufIdx = ((writeFrame + f) % LIVE_BUFFER_CAPACITY_FRAMES) * 2;
            mLiveRingBuffer[bufIdx] = mSubchunkStereoBuffer[f * 2];
            mLiveRingBuffer[bufIdx + 1] = mSubchunkStereoBuffer[f * 2 + 1];
        }

        mLiveWriteFrame.store((writeFrame + framesAccepted) % LIVE_BUFFER_CAPACITY_FRAMES, std::memory_order_release);
        subchunkFloatIdx = 0;
    };

    while (inSampleIdx < static_cast<size_t>(numSamples)) {
        float frame[MAX_CHANNELS]{0.0f};
        size_t samplesInFrame = 0;

        if (mLeftoverChannelCount > 0) {
            for (size_t k = 0; k < mLeftoverChannelCount; ++k) {
                frame[k] = mLeftoverChannelBuffer[k];
            }
            samplesInFrame = mLeftoverChannelCount;
            mLeftoverChannelCount = 0;
        }

        while (samplesInFrame < static_cast<size_t>(inChannels) && inSampleIdx < static_cast<size_t>(numSamples)) {
            frame[samplesInFrame++] = pcmData[inSampleIdx++];
        }

        if (samplesInFrame < static_cast<size_t>(inChannels)) {
            for (size_t k = 0; k < samplesInFrame; ++k) {
                mLeftoverChannelBuffer[k] = frame[k];
            }
            mLeftoverChannelCount = samplesInFrame;
            break;
        }

        float outL = 0.0f;
        float outR = 0.0f;

        if (inChannels == 1) { // Mono
            outL = frame[0];
            outR = frame[0];
        } else if (inChannels == 2) { // Stereo
            outL = frame[0];
            outR = frame[1];
        } else if (inChannels == 6) { // 5.1 Surround (L, R, C, LFE, Ls, Rs)
            float l = frame[0], r = frame[1], c = frame[2], lfe = frame[3], ls = frame[4], rs = frame[5];
            outL = 0.343f * (l + 0.7071f * c + 0.7071f * ls + 0.5f * lfe);
            outR = 0.343f * (r + 0.7071f * c + 0.7071f * rs + 0.5f * lfe);
        } else if (inChannels == 8) { // 7.1 Surround (L, R, C, LFE, Ls, Rs, Rls, Rrs)
            float l = frame[0], r = frame[1], c = frame[2], lfe = frame[3], ls = frame[4], rs = frame[5], rls = frame[6], rrs = frame[7];
            outL = 0.292f * (l + 0.7071f * c + 0.7071f * ls + 0.5f * rls + 0.5f * lfe);
            outR = 0.292f * (r + 0.7071f * c + 0.7071f * rs + 0.5f * rrs + 0.5f * lfe);
        }

        mSubchunkStereoBuffer[subchunkFloatIdx++] = outL;
        mSubchunkStereoBuffer[subchunkFloatIdx++] = outR;

        if (subchunkFloatIdx >= SUBCHUNK_STEREO_FLOATS) {
            flushSubchunk();
        }
    }

    if (subchunkFloatIdx > 0) {
        flushSubchunk();
    }
}

float AudioEngine::getOutputPeakDb() {
    float peak = mOutputPeak.exchange(0.0f);
    if (peak < 1e-5f) return -100.0f;
    return 20.0f * std::log10(peak);
}

bool AudioEngine::setDeviceId(int32_t deviceId) {
    if (mDeviceId.load() == deviceId && mStream != nullptr) {
        return true;
    }

    mDeviceId.store(deviceId);
    LOGI("Changing Oboe Audio Output Device ID to: %d", deviceId);

    bool wasRunning = mIsRunning.load();
    if (mStream) {
        mStream->stop();
        mStream->close();
        mStream.reset();
    }

    if (wasRunning) {
        return start();
    } else {
        return createPlaybackStream();
    }
}

bool AudioEngine::start() {
    if (!mStream) {
        if (!createPlaybackStream()) {
            return false;
        }
    }

    oboe::Result result = mStream->requestStart();
    if (result == oboe::Result::OK) {
        mIsRunning.store(true);
        LOGI("Oboe Audio Stream Started on Device ID %d", mStream->getDeviceId());
        return true;
    } else {
        LOGE("Error starting audio stream: %s", oboe::convertToText(result));
        return false;
    }
}

bool AudioEngine::stop() {
    if (!mStream) {
        mIsRunning.store(false);
        return true;
    }

    oboe::Result result = mStream->requestStop();
    mIsRunning.store(false);
    if (result != oboe::Result::OK) {
        LOGE("Error stopping audio stream: %s", oboe::convertToText(result));
        return false;
    }
    LOGI("Oboe Audio Stream Stopped");
    return true;
}

void AudioEngine::teardown() {
    stop();
    if (mStream) {
        mStream->close();
        mStream.reset();
    }
}

int32_t AudioEngine::getSampleRate() const {
    return mStream ? mStream->getSampleRate() : mSampleRate;
}

int32_t AudioEngine::getChannelCount() const {
    return mStream ? mStream->getChannelCount() : 2;
}

int32_t AudioEngine::getBufferSize() const {
    return mStream ? mStream->getBufferSizeInFrames() : 0;
}

int32_t AudioEngine::getFramesPerBurst() const {
    return mStream ? mStream->getFramesPerBurst() : 0;
}

int32_t AudioEngine::getXRunCount() const {
    if (!mStream) return 0;
    auto result = mStream->getXRunCount();
    return result ? result.value() : 0;
}

int32_t AudioEngine::getActiveDeviceId() const {
    return mStream ? mStream->getDeviceId() : 0;
}

double AudioEngine::getLatencyMillis() const {
    if (!mStream) return 0.0;
    auto result = mStream->calculateLatencyMillis();
    return result ? result.value() : 0.0;
}

const char* AudioEngine::getSharingModeName() const {
    if (!mStream) return "Unknown";
    return (mStream->getSharingMode() == oboe::SharingMode::Exclusive) ? "Exclusive" : "Shared";
}

const char* AudioEngine::getPerformanceModeName() const {
    if (!mStream) return "Unknown";
    return (mStream->getPerformanceMode() == oboe::PerformanceMode::LowLatency) ? "LowLatency" : "None";
}

const char* AudioEngine::getFormatName() const {
    if (!mStream) return "Float (32-bit)";
    return (mStream->getFormat() == oboe::AudioFormat::Float) ? "Float (32-bit)" : "PCM 16-bit";
}

// 10-Band EQ DSP Controls
void AudioEngine::setEqEnabled(bool enabled) { mDspChain.params().eqEnabled.store(enabled); }
bool AudioEngine::isEqEnabled() const { return mDspChain.params().eqEnabled.load(); }

void AudioEngine::setEqBandGain(int bandIndex, float gainDb) {
    switch (bandIndex) {
        case 0: mDspChain.params().eqBandsDb0.store(gainDb); break;
        case 1: mDspChain.params().eqBandsDb1.store(gainDb); break;
        case 2: mDspChain.params().eqBandsDb2.store(gainDb); break;
        case 3: mDspChain.params().eqBandsDb3.store(gainDb); break;
        case 4: mDspChain.params().eqBandsDb4.store(gainDb); break;
        case 5: mDspChain.params().eqBandsDb5.store(gainDb); break;
        case 6: mDspChain.params().eqBandsDb6.store(gainDb); break;
        case 7: mDspChain.params().eqBandsDb7.store(gainDb); break;
        case 8: mDspChain.params().eqBandsDb8.store(gainDb); break;
        case 9: mDspChain.params().eqBandsDb9.store(gainDb); break;
        default: break;
    }
}

float AudioEngine::getEqBandGain(int bandIndex) const {
    switch (bandIndex) {
        case 0: return mDspChain.params().eqBandsDb0.load();
        case 1: return mDspChain.params().eqBandsDb1.load();
        case 2: return mDspChain.params().eqBandsDb2.load();
        case 3: return mDspChain.params().eqBandsDb3.load();
        case 4: return mDspChain.params().eqBandsDb4.load();
        case 5: return mDspChain.params().eqBandsDb5.load();
        case 6: return mDspChain.params().eqBandsDb6.load();
        case 7: return mDspChain.params().eqBandsDb7.load();
        case 8: return mDspChain.params().eqBandsDb8.load();
        case 9: return mDspChain.params().eqBandsDb9.load();
        default: return 0.0f;
    }
}

// Dynamic Range Compressor DSP Controls
void AudioEngine::setCompressorEnabled(bool enabled) { mDspChain.params().compEnabled.store(enabled); }
void AudioEngine::setCompressorThresholdDb(float thresholdDb) { mDspChain.params().compThresholdDb.store(thresholdDb); }
void AudioEngine::setCompressorRatio(float ratio) { mDspChain.params().compRatio.store(ratio); }
void AudioEngine::setCompressorAttackMs(float attackMs) { mDspChain.params().compAttackMs.store(attackMs); }
void AudioEngine::setCompressorReleaseMs(float releaseMs) { mDspChain.params().compReleaseMs.store(releaseMs); }
void AudioEngine::setCompressorMakeupGainDb(float makeupDb) { mDspChain.params().compMakeupDb.store(makeupDb); }
void AudioEngine::setCompressorWet(float wet) { mDspChain.params().compWet.store(wet); }
bool AudioEngine::isCompressorEnabled() const { return mDspChain.params().compEnabled.load(); }
float AudioEngine::getCompressorGainReductionDb() const { return mDspChain.getCompressorGainReductionDb(); }

// Digital Delay DSP Controls
void AudioEngine::setDelayEnabled(bool enabled) { mDspChain.params().delayEnabled.store(enabled); }
void AudioEngine::setDelayTimeMs(float timeMs) { mDspChain.params().delayTimeMs.store(timeMs); }
void AudioEngine::setDelayFeedback(float feedback) { mDspChain.params().delayFeedback.store(feedback); }
void AudioEngine::setDelayWet(float wet) { mDspChain.params().delayWet.store(wet); }
bool AudioEngine::isDelayEnabled() const { return mDspChain.params().delayEnabled.load(); }
float AudioEngine::getDelayTimeMs() const { return mDspChain.params().delayTimeMs.load(); }
float AudioEngine::getDelayFeedback() const { return mDspChain.params().delayFeedback.load(); }
float AudioEngine::getDelayWet() const { return mDspChain.params().delayWet.load(); }

// Reverb DSP Controls
void AudioEngine::setReverbEnabled(bool enabled) { mDspChain.params().reverbEnabled.store(enabled); }
void AudioEngine::setReverbRoomSize(float size) { mDspChain.params().reverbRoomSize.store(size); }
void AudioEngine::setReverbDamping(float damp) { mDspChain.params().reverbDamping.store(damp); }
void AudioEngine::setReverbWet(float wet) { mDspChain.params().reverbWet.store(wet); }
void AudioEngine::setReverbDry(float dry) { mDspChain.params().reverbDry.store(dry); }
void AudioEngine::setReverbWidth(float width) { mDspChain.params().reverbWidth.store(width); }
bool AudioEngine::isReverbEnabled() const { return mDspChain.params().reverbEnabled.load(); }
float AudioEngine::getReverbRoomSize() const { return mDspChain.params().reverbRoomSize.load(); }
float AudioEngine::getReverbDamping() const { return mDspChain.params().reverbDamping.load(); }
float AudioEngine::getReverbWet() const { return mDspChain.params().reverbWet.load(); }

// Brickwall Peak Limiter DSP Controls
void AudioEngine::setLimiterEnabled(bool enabled) { mDspChain.params().limiterEnabled.store(enabled); }
void AudioEngine::setLimiterCeilingDb(float ceilingDb) { mDspChain.params().limiterCeilingDb.store(ceilingDb); }
void AudioEngine::setLimiterThresholdDb(float thresholdDb) { mDspChain.params().limiterThresholdDb.store(thresholdDb); }
void AudioEngine::setLimiterReleaseMs(float releaseMs) { mDspChain.params().limiterReleaseMs.store(releaseMs); }
bool AudioEngine::isLimiterEnabled() const { return mDspChain.params().limiterEnabled.load(); }
float AudioEngine::getLimiterGainReductionDb() const { return mDspChain.getLimiterGainReductionDb(); }

void AudioEngine::setWavVolume(float volume) {
    mTrackVol.store(volume);
}

void AudioEngine::setMasterVolume(float volume) {
    float gainDb = (volume > 1e-4f) ? 20.0f * std::log10(volume) : -60.0f;
    mDspChain.params().outputGainDb.store(gainDb);
}

void AudioEngine::loadAudioBuffer(const float *sampleData, int32_t totalSamples, int32_t channels, int32_t sampleRate) {
    std::lock_guard<std::mutex> lock(mBufferMutex);
    mIsLiveStreaming.store(false);
    mIsAudioPlaying.store(false);
    mPlaybackIndex.store(0);
    mBufferChannels.store(channels);

    mAudioBuffer.assign(sampleData, sampleData + totalSamples);
    LOGI("Loaded WAV/MP3 Audio Buffer into Native C++ Core: %d samples, %d channels, %d Hz",
         totalSamples, channels, sampleRate);
}

void AudioEngine::playAudio() {
    if (!mAudioBuffer.empty()) {
        mIsLiveStreaming.store(false);
        mIsAudioPlaying.store(true);
    }
}

void AudioEngine::pauseAudio() {
    mIsAudioPlaying.store(false);
}

void AudioEngine::stopAudio() {
    mIsAudioPlaying.store(false);
    mPlaybackIndex.store(0);
}

void AudioEngine::seekTo(float progressRatio) {
    std::lock_guard<std::mutex> lock(mBufferMutex);
    if (mAudioBuffer.empty()) return;

    size_t totalFrames = mAudioBuffer.size() / mBufferChannels.load();
    auto targetFrame = static_cast<size_t>(progressRatio * static_cast<float>(totalFrames));
    size_t targetIndex = targetFrame * mBufferChannels.load();

    if (targetIndex >= mAudioBuffer.size()) {
        targetIndex = 0;
    }
    mPlaybackIndex.store(targetIndex);
}

void AudioEngine::setLooping(bool loop) {
    mIsLooping.store(loop);
}

float AudioEngine::getPlaybackProgress() const {
    if (mAudioBuffer.empty()) return 0.0f;
    return static_cast<float>(mPlaybackIndex.load()) / static_cast<float>(mAudioBuffer.size());
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
        oboe::AudioStream *oboeStream,
        void *audioData,
        int32_t numFrames) {

    auto *outputBuffer = static_cast<float *>(audioData);
    bool audioPlaying = mIsAudioPlaying.load();
    bool isLiveStreaming = mIsLiveStreaming.load();

    size_t currentPlaybackIdx = mPlaybackIndex.load();
    size_t bufferSize = mAudioBuffer.size();
    int32_t bufferChannels = mBufferChannels.load();
    bool looping = mIsLooping.load();
    float wavVol = mTrackVol.load();

    size_t liveReadFrame = mLiveReadFrame.load(std::memory_order_relaxed);
    size_t liveWriteFrame = mLiveWriteFrame.load(std::memory_order_acquire);

    size_t availableReadFrames = (liveWriteFrame + LIVE_BUFFER_CAPACITY_FRAMES - liveReadFrame) % LIVE_BUFFER_CAPACITY_FRAMES;
    size_t framesToRead = std::min(static_cast<size_t>(numFrames), availableReadFrames);

    if (isLiveStreaming && framesToRead < static_cast<size_t>(numFrames)) {
        mUnderflowCount.fetch_add(numFrames - framesToRead, std::memory_order_relaxed);
    }

    for (int i = 0; i < numFrames; ++i) {
        float liveLeft = 0.0f;
        float liveRight = 0.0f;

        if (isLiveStreaming && static_cast<size_t>(i) < framesToRead) {
            size_t bufIdx = ((liveReadFrame + i) % LIVE_BUFFER_CAPACITY_FRAMES) * 2;
            liveLeft = mLiveRingBuffer[bufIdx];
            liveRight = mLiveRingBuffer[bufIdx + 1];
        }

        float wavLeft = 0.0f;
        float wavRight = 0.0f;

        if (audioPlaying && bufferSize > 0 && currentPlaybackIdx < bufferSize) {
            if (bufferChannels == 1) {
                wavLeft = mAudioBuffer[currentPlaybackIdx] * wavVol;
                wavRight = wavLeft;
                currentPlaybackIdx += 1;
            } else {
                wavLeft = mAudioBuffer[currentPlaybackIdx] * wavVol;
                wavRight = ((currentPlaybackIdx + 1 < bufferSize) ? mAudioBuffer[currentPlaybackIdx + 1] : mAudioBuffer[currentPlaybackIdx]) * wavVol;
                currentPlaybackIdx += 2;
            }

            if (currentPlaybackIdx >= bufferSize) {
                if (looping) {
                    currentPlaybackIdx = 0;
                } else {
                    audioPlaying = false;
                    currentPlaybackIdx = 0;
                    mIsAudioPlaying.store(false);
                }
            }
        }

        outputBuffer[i * 2] = liveLeft + wavLeft;
        outputBuffer[i * 2 + 1] = liveRight + wavRight;
    }

    if (isLiveStreaming && framesToRead > 0) {
        mLiveReadFrame.store((liveReadFrame + framesToRead) % LIVE_BUFFER_CAPACITY_FRAMES, std::memory_order_release);
    }

    mPlaybackIndex.store(currentPlaybackIdx);

    // Process entire block through standalone dsp_core module
    mDspChain.process(outputBuffer, numFrames);

    // Update Output Peak Meter
    float blockPeak = 0.0f;
    for (int i = 0; i < numFrames * 2; ++i) {
        blockPeak = std::max(blockPeak, std::abs(outputBuffer[i]));
    }
    float currentPeak = mOutputPeak.load();
    mOutputPeak.store(std::max(currentPeak, blockPeak));

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(
        oboe::AudioStream *oboeStream,
        oboe::Result error) {
    LOGW("Audio stream closed with error: %s. Re-creating stream...", oboe::convertToText(error));
    if (error == oboe::Result::ErrorDisconnected) {
        teardown();
        start();
    }
}
