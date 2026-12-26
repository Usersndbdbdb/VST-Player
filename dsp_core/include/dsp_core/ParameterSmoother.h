#ifndef DSP_CORE_PARAMETER_SMOOTHER_H
#define DSP_CORE_PARAMETER_SMOOTHER_H

#include <cmath>

namespace dsp_core {

inline float flushDenormal(float val) noexcept {
    return (std::abs(val) < 1e-15f) ? 0.0f : val;
}

class ParameterSmoother {
public:
    explicit ParameterSmoother(float initialValue = 0.0f) noexcept
        : mTargetValue(initialValue), mCurrentValue(initialValue) {}

    void setSampleRate(float sampleRate, float timeConstantMs = 15.0f) noexcept {
        if (sampleRate <= 0.0f) return;
        mAlpha = std::exp(-1.0f / (timeConstantMs * 0.001f * sampleRate));
    }

    void setTarget(float target) noexcept {
        mTargetValue = target;
    }

    void reset(float value) noexcept {
        mTargetValue = value;
        mCurrentValue = value;
    }

    inline float getNextValue() noexcept {
        mCurrentValue = mTargetValue + mAlpha * (mCurrentValue - mTargetValue);
        mCurrentValue = flushDenormal(mCurrentValue);
        return mCurrentValue;
    }

    inline float getCurrentValue() const noexcept { return mCurrentValue; }
    inline float getTargetValue() const noexcept { return mTargetValue; }

private:
    float mTargetValue{0.0f};
    float mCurrentValue{0.0f};
    float mAlpha{0.99f};
};

} // namespace dsp_core

#endif // DSP_CORE_PARAMETER_SMOOTHER_H
