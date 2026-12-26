#ifndef DSP_CORE_COMPRESSOR_EFFECT_H
#define DSP_CORE_COMPRESSOR_EFFECT_H

#include <cmath>
#include <algorithm>
#include "ParameterSmoother.h"

namespace dsp_core {

class CompressorEffect {
public:
    CompressorEffect() noexcept = default;

    static inline float computeStaticGainDb(float envDb, float threshDb, float ratio, float kneeDb) noexcept {
        if (ratio <= 1.0f) return 0.0f;
        float deltaDb = envDb - threshDb;
        if (kneeDb <= 0.001f) {
            if (deltaDb > 0.0f) {
                return (1.0f / ratio - 1.0f) * deltaDb;
            }
            return 0.0f;
        }

        if (deltaDb <= -kneeDb / 2.0f) {
            return 0.0f;
        } else if (deltaDb >= kneeDb / 2.0f) {
            return (1.0f / ratio - 1.0f) * deltaDb;
        } else {
            float x = deltaDb + kneeDb / 2.0f;
            return (1.0f / ratio - 1.0f) * (x * x) / (2.0f * kneeDb);
        }
    }

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;

        mThreshSmoother.setSampleRate(mSampleRate, 15.0f);
        mRatioSmoother.setSampleRate(mSampleRate, 15.0f);
        mAtkSmoother.setSampleRate(mSampleRate, 15.0f);
        mRelSmoother.setSampleRate(mSampleRate, 15.0f);
        mMakeupSmoother.setSampleRate(mSampleRate, 15.0f);
        mWetSmoother.setSampleRate(mSampleRate, 15.0f);

        updateCoeffs(20.0f, 150.0f);
    }

    void setParams(float thresholdDb, float ratio, float attackMs, float releaseMs, float makeupDb, float wet = 1.0f, float kneeDb = 3.0f) noexcept {
        mThreshSmoother.setTarget(thresholdDb);
        mRatioSmoother.setTarget(std::max(1.0f, ratio));
        mAtkSmoother.setTarget(std::max(0.1f, attackMs));
        mRelSmoother.setTarget(std::max(1.0f, releaseMs));
        mMakeupSmoother.setTarget(makeupDb);
        mWetSmoother.setTarget(std::clamp(wet, 0.0f, 1.0f));
        mKneeDb = std::max(0.0f, kneeDb);
    }

    inline void processStereo(float& left, float& right) noexcept {
        float threshDb = mThreshSmoother.getNextValue();
        float ratio = mRatioSmoother.getNextValue();
        float atkMs = mAtkSmoother.getNextValue();
        float relMs = mRelSmoother.getNextValue();
        float makeupDb = mMakeupSmoother.getNextValue();
        float wet = mWetSmoother.getNextValue();

        updateCoeffs(atkMs, relMs);

        float inL = left;
        float inR = right;

        float maxAbs = std::max(std::abs(inL), std::abs(inR));
        float envDb = (maxAbs > 1e-5f) ? (20.0f * std::log10(maxAbs)) : -100.0f;

        // Envelope Follower
        if (envDb > mEnvelopeDb) {
            mEnvelopeDb = mAtkCoeff * mEnvelopeDb + (1.0f - mAtkCoeff) * envDb;
        } else {
            mEnvelopeDb = mRelCoeff * mEnvelopeDb + (1.0f - mRelCoeff) * envDb;
        }
        mEnvelopeDb = flushDenormal(mEnvelopeDb);

        // Compute static gain reduction
        float gainDb = computeStaticGainDb(mEnvelopeDb, threshDb, ratio, mKneeDb);
        mGainReductionDb = gainDb;

        float targetGainLinear = std::pow(10.0f, (gainDb + makeupDb) / 20.0f);

        float wetL = inL * targetGainLinear;
        float wetR = inR * targetGainLinear;

        left = (1.0f - wet) * inL + wet * wetL;
        right = (1.0f - wet) * inR + wet * wetR;
    }

    float getGainReductionDb() const noexcept { return mGainReductionDb; }

    void reset() noexcept {
        mEnvelopeDb = -100.0f;
        mGainReductionDb = 0.0f;
    }

private:
    float mSampleRate{48000.0f};

    ParameterSmoother mThreshSmoother{-18.0f};
    ParameterSmoother mRatioSmoother{4.0f};
    ParameterSmoother mAtkSmoother{20.0f};
    ParameterSmoother mRelSmoother{150.0f};
    ParameterSmoother mMakeupSmoother{0.0f};
    ParameterSmoother mWetSmoother{1.0f};
    float mKneeDb{3.0f};

    float mAtkCoeff{0.0f};
    float mRelCoeff{0.0f};
    float mEnvelopeDb{-100.0f};
    float mGainReductionDb{0.0f};

    void updateCoeffs(float attackMs, float releaseMs) noexcept {
        mAtkCoeff = std::exp(-1.0f / (attackMs * 0.001f * mSampleRate));
        mRelCoeff = std::exp(-1.0f / (releaseMs * 0.001f * mSampleRate));
    }
};

} // namespace dsp_core

#endif // DSP_CORE_COMPRESSOR_EFFECT_H
