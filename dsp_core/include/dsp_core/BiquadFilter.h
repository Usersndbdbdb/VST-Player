#ifndef DSP_CORE_BIQUAD_FILTER_H
#define DSP_CORE_BIQUAD_FILTER_H

#include <cmath>
#include "ParameterSmoother.h"

namespace dsp_core {

enum class FilterType {
    LowShelf,
    Peaking,
    HighShelf
};

class BiquadFilter {
public:
    BiquadFilter() noexcept = default;

    void configure(FilterType type, float frequencyHz, float q, float sampleRate) noexcept {
        mType = type;
        mFreq = frequencyHz;
        mQ = q;
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;
    }

    void setGainDb(float gainDb) noexcept {
        if (std::abs(gainDb - mLastGainDb) > 0.001f) {
            mLastGainDb = gainDb;
            updateCoefficients(gainDb);
        }
    }

    inline float process(float inSample) noexcept {
        float out = mA0 * inSample + mA1 * mX1 + mA2 * mX2 - mB1 * mY1 - mB2 * mY2;

        mX2 = mX1;
        mX1 = inSample;
        mY2 = mY1;
        mY1 = flushDenormal(out);

        return mY1;
    }

    void reset() noexcept {
        mX1 = mX2 = mY1 = mY2 = 0.0f;
    }

private:
    FilterType mType{FilterType::Peaking};
    float mFreq{1000.0f};
    float mQ{0.7071f};
    float mSampleRate{48000.0f};
    float mLastGainDb{999.0f};

    float mA0{1.0f}, mA1{0.0f}, mA2{0.0f};
    float mB1{0.0f}, mB2{0.0f};

    float mX1{0.0f}, mX2{0.0f};
    float mY1{0.0f}, mY2{0.0f};

    void updateCoefficients(float gainDb) noexcept {
        float A = std::pow(10.0f, gainDb / 40.0f);
        float omega = 2.0f * 3.14159265358979323846f * mFreq / mSampleRate;
        float sinOmega = std::sin(omega);
        float cosOmega = std::cos(omega);
        float alpha = sinOmega / (2.0f * mQ);

        float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
        float a0 = 1.0f, a1 = 0.0f, a2 = 0.0f;

        switch (mType) {
            case FilterType::LowShelf: {
                float beta = 2.0f * std::sqrt(A) * alpha;
                b0 = A * ((A + 1.0f) - (A - 1.0f) * cosOmega + beta);
                b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosOmega);
                b2 = A * ((A + 1.0f) - (A - 1.0f) * cosOmega - beta);
                a0 = (A + 1.0f) + (A - 1.0f) * cosOmega + beta;
                a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosOmega);
                a2 = (A + 1.0f) + (A - 1.0f) * cosOmega - beta;
                break;
            }
            case FilterType::Peaking: {
                b0 = 1.0f + alpha * A;
                b1 = -2.0f * cosOmega;
                b2 = 1.0f - alpha * A;
                a0 = 1.0f + alpha / A;
                a1 = -2.0f * cosOmega;
                a2 = 1.0f - alpha / A;
                break;
            }
            case FilterType::HighShelf: {
                float beta = 2.0f * std::sqrt(A) * alpha;
                b0 = A * ((A + 1.0f) + (A - 1.0f) * cosOmega + beta);
                b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosOmega);
                b2 = A * ((A + 1.0f) + (A - 1.0f) * cosOmega - beta);
                a0 = (A + 1.0f) - (A - 1.0f) * cosOmega + beta;
                a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosOmega);
                a2 = (A + 1.0f) - (A - 1.0f) * cosOmega - beta;
                break;
            }
        }

        mA0 = b0 / a0;
        mA1 = b1 / a0;
        mA2 = b2 / a0;
        mB1 = a1 / a0;
        mB2 = a2 / a0;
    }
};

} // namespace dsp_core

#endif // DSP_CORE_BIQUAD_FILTER_H
