#ifndef VSTPLAYER_LIMITER_EFFECT_H
#define VSTPLAYER_LIMITER_EFFECT_H

#include <atomic>
#include <cmath>
#include <algorithm>
#include <mutex>

class LimiterEffect {
public:
    LimiterEffect() {
        updateCoefficients();
    }

    void setSampleRate(float sampleRate) {
        if (sampleRate <= 0.0f) return;
        std::lock_guard<std::mutex> lock(mMutex);
        mSampleRate = sampleRate;
        updateCoefficients();
    }

    void setEnabled(bool enabled) { mEnabled.store(enabled); }
    bool isEnabled() const { return mEnabled.load(); }

    void setCeilingDb(float ceilingDb) {
        mCeilingDb.store(std::clamp(ceilingDb, -12.0f, 0.0f));
    }

    void setThresholdDb(float thresholdDb) {
        mThresholdDb.store(std::clamp(thresholdDb, -12.0f, 0.0f));
    }

    void setReleaseMs(float releaseMs) {
        mReleaseMs.store(std::clamp(releaseMs, 5.0f, 1000.0f));
        std::lock_guard<std::mutex> lock(mMutex);
        updateCoefficients();
    }

    float getCeilingDb() const { return mCeilingDb.load(); }
    float getThresholdDb() const { return mThresholdDb.load(); }
    float getReleaseMs() const { return mReleaseMs.load(); }
    float getGainReductionDb() const { return mGainReductionDb.load(); }

    void processStereo(float &left, float &right) {
        if (!mEnabled.load()) {
            mGainReductionDb.store(0.0f);
            return;
        }

        std::lock_guard<std::mutex> lock(mMutex);

        float maxSample = std::max(std::abs(left), std::abs(right));
        float ceilingLinear = std::pow(10.0f, mCeilingDb.load() / 20.0f);
        float thresholdLinear = std::pow(10.0f, mThresholdDb.load() / 20.0f);

        float targetGain = 1.0f;
        if (maxSample > thresholdLinear && maxSample > 1e-6f) {
            targetGain = std::min(thresholdLinear, ceilingLinear) / maxSample;
        }

        if (targetGain < mCurrentGain) {
            mCurrentGain = mAttackCoef * mCurrentGain + (1.0f - mAttackCoef) * targetGain;
        } else {
            mCurrentGain = mReleaseCoef * mCurrentGain + (1.0f - mReleaseCoef) * targetGain;
        }

        float reductionDb = 20.0f * std::log10(std::max(mCurrentGain, 1e-6f));
        mGainReductionDb.store(reductionDb);

        left *= mCurrentGain;
        right *= mCurrentGain;

        left = std::clamp(left, -ceilingLinear, ceilingLinear);
        right = std::clamp(right, -ceilingLinear, ceilingLinear);
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mMutex);
        mCurrentGain = 1.0f;
        mGainReductionDb.store(0.0f);
    }

private:
    std::atomic<bool> mEnabled{true};
    std::atomic<float> mCeilingDb{-0.1f};
    std::atomic<float> mThresholdDb{-0.5f};
    std::atomic<float> mReleaseMs{50.0f};
    std::atomic<float> mGainReductionDb{0.0f};

    float mSampleRate{48000.0f};
    float mCurrentGain{1.0f};
    float mAttackCoef{0.90f};
    float mReleaseCoef{0.999f};
    std::mutex mMutex;

    void updateCoefficients() {
        float attackSamples = 0.0001f * mSampleRate;
        float releaseSamples = (mReleaseMs.load() * 0.001f) * mSampleRate;

        mAttackCoef = std::exp(-1.0f / std::max(attackSamples, 1.0f));
        mReleaseCoef = std::exp(-1.0f / std::max(releaseSamples, 1.0f));
    }
};

#endif // VSTPLAYER_LIMITER_EFFECT_H
