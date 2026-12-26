#ifndef VSTPLAYER_COMPRESSOR_EFFECT_H
#define VSTPLAYER_COMPRESSOR_EFFECT_H

#include <atomic>
#include <cmath>
#include <algorithm>
#include <mutex>

class CompressorEffect {
public:
    CompressorEffect() {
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

    void setThresholdDb(float thresholdDb) {
        mThresholdDb.store(std::clamp(thresholdDb, -60.0f, 0.0f));
    }

    void setRatio(float ratio) {
        mRatio.store(std::clamp(ratio, 1.0f, 30.0f));
    }

    void setAttackMs(float attackMs) {
        mAttackMs.store(std::clamp(attackMs, 0.1f, 500.0f));
        std::lock_guard<std::mutex> lock(mMutex);
        updateCoefficients();
    }

    void setReleaseMs(float releaseMs) {
        mReleaseMs.store(std::clamp(releaseMs, 5.0f, 2000.0f));
        std::lock_guard<std::mutex> lock(mMutex);
        updateCoefficients();
    }

    void setMakeupGainDb(float makeupDb) {
        mMakeupGainDb.store(std::clamp(makeupDb, 0.0f, 24.0f));
    }

    void setWet(float wet) {
        mWet.store(std::clamp(wet, 0.0f, 1.0f));
    }

    float getThresholdDb() const { return mThresholdDb.load(); }
    float getRatio() const { return mRatio.load(); }
    float getAttackMs() const { return mAttackMs.load(); }
    float getReleaseMs() const { return mReleaseMs.load(); }
    float getMakeupGainDb() const { return mMakeupGainDb.load(); }
    float getWet() const { return mWet.load(); }
    float getGainReductionDb() const { return mGainReductionDb.load(); }

    void processStereo(float &left, float &right) {
        if (!mEnabled.load()) {
            mGainReductionDb.store(0.0f);
            return;
        }

        std::lock_guard<std::mutex> lock(mMutex);

        float dryL = left;
        float dryR = right;

        float maxSample = std::max(std::abs(left), std::abs(right));
        float sampleDb = 20.0f * std::log10(std::max(maxSample, 1e-6f));

        float threshold = mThresholdDb.load();
        float ratio = mRatio.load();

        float overDb = sampleDb - threshold;
        float targetGainDb = 0.0f;

        if (overDb > 0.0f) {
            targetGainDb = (1.0f / ratio - 1.0f) * overDb;
        }

        if (targetGainDb < mEnvelopeDb) {
            mEnvelopeDb = mAttackCoef * mEnvelopeDb + (1.0f - mAttackCoef) * targetGainDb;
        } else {
            mEnvelopeDb = mReleaseCoef * mEnvelopeDb + (1.0f - mReleaseCoef) * targetGainDb;
        }

        mGainReductionDb.store(mEnvelopeDb);

        float makeupLinear = std::pow(10.0f, mMakeupGainDb.load() / 20.0f);
        float totalGainLinear = std::pow(10.0f, mEnvelopeDb / 20.0f) * makeupLinear;

        float wetL = left * totalGainLinear;
        float wetR = right * totalGainLinear;

        float wetMix = mWet.load();
        left = dryL * (1.0f - wetMix) + wetL * wetMix;
        right = dryR * (1.0f - wetMix) + wetR * wetMix;
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mMutex);
        mEnvelopeDb = 0.0f;
        mGainReductionDb.store(0.0f);
    }

private:
    std::atomic<bool> mEnabled{false};
    std::atomic<float> mThresholdDb{-18.0f};
    std::atomic<float> mRatio{4.0f};
    std::atomic<float> mAttackMs{20.0f};
    std::atomic<float> mReleaseMs{150.0f};
    std::atomic<float> mMakeupGainDb{0.0f};
    std::atomic<float> mWet{1.0f};
    std::atomic<float> mGainReductionDb{0.0f};

    float mSampleRate{48000.0f};
    float mEnvelopeDb{0.0f};
    float mAttackCoef{0.0f};
    float mReleaseCoef{0.0f};
    std::mutex mMutex;

    void updateCoefficients() {
        float attackSamples = (mAttackMs.load() * 0.001f) * mSampleRate;
        float releaseSamples = (mReleaseMs.load() * 0.001f) * mSampleRate;

        mAttackCoef = std::exp(-1.0f / std::max(attackSamples, 1.0f));
        mReleaseCoef = std::exp(-1.0f / std::max(releaseSamples, 1.0f));
    }
};

#endif // VSTPLAYER_COMPRESSOR_EFFECT_H
