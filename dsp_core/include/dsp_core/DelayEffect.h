#ifndef DSP_CORE_DELAY_EFFECT_H
#define DSP_CORE_DELAY_EFFECT_H

#include <vector>
#include <cmath>
#include <algorithm>
#include "ParameterSmoother.h"

namespace dsp_core {

class DelayEffect {
public:
    static constexpr size_t MAX_DELAY_SAMPLES = 192000; // 1 second @ 192kHz

    DelayEffect() noexcept {
        mBufferL.assign(MAX_DELAY_SAMPLES, 0.0f);
        mBufferR.assign(MAX_DELAY_SAMPLES, 0.0f);
    }

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;
        mTimeSmoother.setSampleRate(mSampleRate, 15.0f);
        mFeedbackSmoother.setSampleRate(mSampleRate, 15.0f);
        mWetSmoother.setSampleRate(mSampleRate, 15.0f);
    }

    void setParams(float delayTimeMs, float feedback, float wet) noexcept {
        mTimeSmoother.setTarget(std::clamp(delayTimeMs, 10.0f, 1000.0f));
        mFeedbackSmoother.setTarget(std::clamp(feedback, 0.0f, 0.95f));
        mWetSmoother.setTarget(std::clamp(wet, 0.0f, 1.0f));
    }

    inline void processStereo(float& left, float& right) noexcept {
        float timeMs = mTimeSmoother.getNextValue();
        float feedback = mFeedbackSmoother.getNextValue();
        float wet = mWetSmoother.getNextValue();

        float delaySamples = (timeMs * 0.001f) * mSampleRate;
        float readPos = static_cast<float>(mWriteIndex) - delaySamples;

        while (readPos < 0.0f) {
            readPos += static_cast<float>(MAX_DELAY_SAMPLES);
        }

        auto iPart = static_cast<size_t>(readPos);
        float frac = readPos - static_cast<float>(iPart);

        size_t idx0 = iPart % MAX_DELAY_SAMPLES;
        size_t idx1 = (idx0 + 1) % MAX_DELAY_SAMPLES;

        // Linear interpolation for fractional delay
        float delayedL = mBufferL[idx0] + frac * (mBufferL[idx1] - mBufferL[idx0]);
        float delayedR = mBufferR[idx0] + frac * (mBufferR[idx1] - mBufferR[idx0]);

        delayedL = flushDenormal(delayedL);
        delayedR = flushDenormal(delayedR);

        mBufferL[mWriteIndex] = left + delayedL * feedback;
        mBufferR[mWriteIndex] = right + delayedR * feedback;

        mWriteIndex = (mWriteIndex + 1) % MAX_DELAY_SAMPLES;

        left = left * (1.0f - wet) + delayedL * wet;
        right = right * (1.0f - wet) + delayedR * wet;
    }

    void reset() noexcept {
        std::fill(mBufferL.begin(), mBufferL.end(), 0.0f);
        std::fill(mBufferR.begin(), mBufferR.end(), 0.0f);
        mWriteIndex = 0;
    }

private:
    float mSampleRate{48000.0f};

    ParameterSmoother mTimeSmoother{250.0f};
    ParameterSmoother mFeedbackSmoother{0.4f};
    ParameterSmoother mWetSmoother{0.4f};

    std::vector<float> mBufferL;
    std::vector<float> mBufferR;
    size_t mWriteIndex{0};
};

} // namespace dsp_core

#endif // DSP_CORE_DELAY_EFFECT_H
