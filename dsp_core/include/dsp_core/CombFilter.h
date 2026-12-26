#ifndef DSP_CORE_COMB_FILTER_H
#define DSP_CORE_COMB_FILTER_H

#include <vector>
#include <cmath>
#include "ParameterSmoother.h"

namespace dsp_core {

class CombFilter {
public:
    CombFilter() noexcept = default;

    void setBuffer(int delaySamples) noexcept {
        mBuffer.assign(static_cast<size_t>(delaySamples > 1 ? delaySamples : 1), 0.0f);
        mBufferIndex = 0;
        mFilterStore = 0.0f;
    }

    inline float process(float input, float feedback, float damp) noexcept {
        if (mBuffer.empty()) return input;

        float output = mBuffer[mBufferIndex];
        mFilterStore = (output * (1.0f - damp)) + (mFilterStore * damp);
        mFilterStore = flushDenormal(mFilterStore);

        mBuffer[mBufferIndex] = flushDenormal(input + (mFilterStore * feedback));

        mBufferIndex = (mBufferIndex + 1) % mBuffer.size();
        return output;
    }

    void reset() noexcept {
        std::fill(mBuffer.begin(), mBuffer.end(), 0.0f);
        mBufferIndex = 0;
        mFilterStore = 0.0f;
    }

private:
    std::vector<float> mBuffer;
    size_t mBufferIndex{0};
    float mFilterStore{0.0f};
};

} // namespace dsp_core

#endif // DSP_CORE_COMB_FILTER_H
