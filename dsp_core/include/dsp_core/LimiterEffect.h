#ifndef DSP_CORE_LIMITER_EFFECT_H
#define DSP_CORE_LIMITER_EFFECT_H

#include <cmath>
#include <vector>
#include <algorithm>
#include "ParameterSmoother.h"

namespace dsp_core {

class LimiterEffect {
public:
    static constexpr size_t MAX_LOOKAHEAD = 384;

    LimiterEffect() noexcept {
        mLookaheadL.assign(MAX_LOOKAHEAD, 0.0f);
        mLookaheadR.assign(MAX_LOOKAHEAD, 0.0f);
    }

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;
        mLookaheadSamples = std::clamp(static_cast<int>(0.0015f * mSampleRate), 1, static_cast<int>(MAX_LOOKAHEAD - 1));
        mCeilingSmoother.setSampleRate(mSampleRate, 15.0f);
        mThreshSmoother.setSampleRate(mSampleRate, 15.0f);
        mRelSmoother.setSampleRate(mSampleRate, 15.0f);
        updateCoeffs(50.0f);
    }

    void setParams(float ceilingDb, float thresholdDb, float releaseMs) noexcept {
        mCeilingSmoother.setTarget(std::clamp(ceilingDb, -24.0f, 0.0f));
        mThreshSmoother.setTarget(std::clamp(thresholdDb, -24.0f, 0.0f));
        mRelSmoother.setTarget(std::max(1.0f, releaseMs));
    }

    [[nodiscard]] int getLatencySamples() const noexcept { return mLookaheadSamples; }

    inline void processStereo(float& left, float& right) noexcept {
        float ceilingDb = mCeilingSmoother.getNextValue();
        float threshDb = mThreshSmoother.getNextValue();
        float relMs = mRelSmoother.getNextValue();

        updateCoeffs(relMs);

        float ceilingLinear = std::pow(10.0f, ceilingDb / 20.0f);
        float threshLinear = std::pow(10.0f, threshDb / 20.0f);

        // Peak calculated on incoming un-delayed sample
        float peak = std::max(std::abs(left), std::abs(right));

        float targetGain = 1.0f;
        if (peak > threshLinear && threshLinear > 1e-5f) {
            targetGain = threshLinear / peak;
        }

        if (targetGain < mCurrentGain) {
            mCurrentGain = targetGain; // Fast attack
        } else {
            mCurrentGain = mRelCoeff * mCurrentGain + (1.0f - mRelCoeff) * targetGain;
        }
        mCurrentGain = flushDenormal(mCurrentGain);

        mGainReductionDb = 20.0f * std::log10(std::max(mCurrentGain, 1e-5f));

        // Read delayed sample from look-ahead buffer
        size_t idx = mBufferIndex % static_cast<size_t>(mLookaheadSamples);
        float delayedL = mLookaheadL[idx];
        float delayedR = mLookaheadR[idx];

        // Store new sample into look-ahead buffer
        mLookaheadL[idx] = left;
        mLookaheadR[idx] = right;

        mBufferIndex = (mBufferIndex + 1) % static_cast<size_t>(mLookaheadSamples);

        // Apply gain attenuation to delayed sample
        float outL = delayedL * mCurrentGain;
        float outR = delayedR * mCurrentGain;

        // Hard brickwall ceiling clamp
        left = std::clamp(outL, -ceilingLinear, ceilingLinear);
        right = std::clamp(outR, -ceilingLinear, ceilingLinear);
    }

    float getGainReductionDb() const noexcept { return mGainReductionDb; }

    void reset() noexcept {
        std::fill(mLookaheadL.begin(), mLookaheadL.end(), 0.0f);
        std::fill(mLookaheadR.begin(), mLookaheadR.end(), 0.0f);
        mBufferIndex = 0;
        mCurrentGain = 1.0f;
        mGainReductionDb = 0.0f;
    }

private:
    float mSampleRate{48000.0f};
    int mLookaheadSamples{72}; // 1.5 ms at 48kHz
    std::vector<float> mLookaheadL;
    std::vector<float> mLookaheadR;
    size_t mBufferIndex{0};

    ParameterSmoother mCeilingSmoother{-0.1f};
    ParameterSmoother mThreshSmoother{-0.5f};
    ParameterSmoother mRelSmoother{50.0f};

    float mRelCoeff{0.0f};
    float mCurrentGain{1.0f};
    float mGainReductionDb{0.0f};

    void updateCoeffs(float releaseMs) noexcept {
        mRelCoeff = std::exp(-1.0f / (releaseMs * 0.001f * mSampleRate));
    }
};

} // namespace dsp_core

#endif // DSP_CORE_LIMITER_EFFECT_H
