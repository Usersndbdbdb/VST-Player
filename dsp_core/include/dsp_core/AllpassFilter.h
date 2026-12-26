#ifndef DSP_CORE_ALLPASS_FILTER_H
#define DSP_CORE_ALLPASS_FILTER_H

#include <vector>
#include <cmath>
#include "ParameterSmoother.h"

namespace dsp_core {

class AllpassFilter {
public:
    AllpassFilter() noexcept = default;

    void setBuffer(int delaySamples) noexcept {
        mBuffer.assign(static_cast<size_t>(delaySamples > 1 ? delaySamples : 1), 0.0f);
        mBufferIndex = 0;
    }

    inline float process(float input, float feedback = 0.5f) noexcept {
        if (mBuffer.empty()) return input;

        float bufOut = mBuffer[mBufferIndex];
        float out = -input + bufOut;

        mBuffer[mBufferIndex] = flushDenormal(input + (bufOut * feedback));
        mBufferIndex = (mBufferIndex + 1) % mBuffer.size();

        return out;
    }

    void reset() noexcept {
        std::fill(mBuffer.begin(), mBuffer.end(), 0.0f);
        mBufferIndex = 0;
    }

private:
    std::vector<float> mBuffer;
    size_t mBufferIndex{0};
};

} // namespace dsp_core

#endif // DSP_CORE_ALLPASS_FILTER_H
