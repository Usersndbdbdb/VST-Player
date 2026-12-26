#ifndef VSTPLAYER_DELAY_EFFECT_H
#define VSTPLAYER_DELAY_EFFECT_H

#include <vector>
#include <atomic>
#include <mutex>
#include <cmath>
#include <algorithm>

class DelayEffect {
public:
    DelayEffect() {
        initBuffers(48000.0f);
    }

    void setSampleRate(float sampleRate) {
        if (sampleRate <= 0.0f) return;
        std::lock_guard<std::mutex> lock(mMutex);
        mSampleRate = sampleRate;
        initBuffers(mSampleRate);
    }

    void setEnabled(bool enabled) { mEnabled.store(enabled); }
    bool isEnabled() const { return mEnabled.load(); }

    void setDelayTimeMs(float timeMs) {
        mDelayTimeMs.store(std::clamp(timeMs, 10.0f, 1000.0f));
    }

    void setFeedback(float feedback) {
        mFeedback.store(std::clamp(feedback, 0.0f, 0.95f));
    }

    void setWet(float wet) {
        mWet.store(std::clamp(wet, 0.0f, 1.0f));
    }

    void setDry(float dry) {
        mDry.store(std::clamp(dry, 0.0f, 1.0f));
    }

    float getDelayTimeMs() const { return mDelayTimeMs.load(); }
    float getFeedback() const { return mFeedback.load(); }
    float getWet() const { return mWet.load(); }
    float getDry() const { return mDry.load(); }

    void processStereo(float &left, float &right) {
        if (!mEnabled.load() || mMaxDelaySamples <= 0) return;

        std::lock_guard<std::mutex> lock(mMutex);

        float delayMs = mDelayTimeMs.load();
        float feedback = mFeedback.load();
        float wet = mWet.load();
        float dry = mDry.load();

        float delaySamples = (delayMs / 1000.0f) * mSampleRate;
        delaySamples = std::clamp(delaySamples, 1.0f, static_cast<float>(mMaxDelaySamples - 1));

        float readPosL = static_cast<float>(mWriteIdxL) - delaySamples;
        if (readPosL < 0.0f) readPosL += static_cast<float>(mMaxDelaySamples);

        float readPosR = static_cast<float>(mWriteIdxR) - delaySamples;
        if (readPosR < 0.0f) readPosR += static_cast<float>(mMaxDelaySamples);

        float delayedL = readInterpolated(mBufferL, readPosL);
        float delayedR = readInterpolated(mBufferR, readPosR);

        mBufferL[mWriteIdxL] = left + (delayedL * feedback);
        mBufferR[mWriteIdxR] = right + (delayedR * feedback);

        if (++mWriteIdxL >= mMaxDelaySamples) mWriteIdxL = 0;
        if (++mWriteIdxR >= mMaxDelaySamples) mWriteIdxR = 0;

        left = (left * dry) + (delayedL * wet);
        right = (right * dry) + (delayedR * wet);
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mMutex);
        std::fill(mBufferL.begin(), mBufferL.end(), 0.0f);
        std::fill(mBufferR.begin(), mBufferR.end(), 0.0f);
        mWriteIdxL = 0;
        mWriteIdxR = 0;
    }

private:
    std::atomic<bool> mEnabled{false};
    std::atomic<float> mDelayTimeMs{250.0f}; // 10 ms to 1000 ms
    std::atomic<float> mFeedback{0.40f};     // 0.0 to 0.95
    std::atomic<float> mWet{0.40f};          // 0.0 to 1.0
    std::atomic<float> mDry{1.0f};           // 0.0 to 1.0

    float mSampleRate{48000.0f};
    int mMaxDelaySamples{96000};
    std::vector<float> mBufferL;
    std::vector<float> mBufferR;
    int mWriteIdxL{0};
    int mWriteIdxR{0};
    std::mutex mMutex;

    void initBuffers(float sampleRate) {
        mMaxDelaySamples = static_cast<int>(sampleRate * 2.0f);
        if (mMaxDelaySamples < 44100) mMaxDelaySamples = 44100;
        mBufferL.assign(mMaxDelaySamples, 0.0f);
        mBufferR.assign(mMaxDelaySamples, 0.0f);
        mWriteIdxL = 0;
        mWriteIdxR = 0;
    }

    float readInterpolated(const std::vector<float> &buffer, float readPos) {
        int idx0 = static_cast<int>(readPos);
        int idx1 = idx0 + 1;
        if (idx1 >= mMaxDelaySamples) idx1 = 0;

        float frac = readPos - static_cast<float>(idx0);
        return buffer[idx0] + frac * (buffer[idx1] - buffer[idx0]);
    }
};

#endif // VSTPLAYER_DELAY_EFFECT_H
