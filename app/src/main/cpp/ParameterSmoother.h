#ifndef VSTPLAYER_PARAMETER_SMOOTHER_H
#define VSTPLAYER_PARAMETER_SMOOTHER_H

#include <cmath>
#include <algorithm>

class ParameterSmoother {
public:
    explicit ParameterSmoother(float initialValue = 0.0f)
        : mCurrentValue(initialValue), mTargetValue(initialValue) {
        setSampleRate(48000.0f, 15.0f);
    }

    void setSampleRate(float sampleRate, float smoothTimeMs = 15.0f) {
        if (sampleRate <= 0.0f) return;
        float timeInSamples = (smoothTimeMs * 0.001f) * sampleRate;
        mA = std::exp(-1.0f / std::max(timeInSamples, 1.0f));
        mB = 1.0f - mA;
    }

    void setTarget(float target) {
        mTargetValue = target;
    }

    void reset(float value) {
        mCurrentValue = value;
        mTargetValue = value;
    }

    float getNextValue() {
        mCurrentValue = mA * mCurrentValue + mB * mTargetValue;
        return mCurrentValue;
    }

    float getCurrentValue() const {
        return mCurrentValue;
    }

    float getTargetValue() const {
        return mTargetValue;
    }

    bool isSmoothing() const {
        return std::abs(mCurrentValue - mTargetValue) > 1e-5f;
    }

private:
    float mCurrentValue{0.0f};
    float mTargetValue{0.0f};
    float mA{0.99f};
    float mB{0.01f};
};

#endif // VSTPLAYER_PARAMETER_SMOOTHER_H
