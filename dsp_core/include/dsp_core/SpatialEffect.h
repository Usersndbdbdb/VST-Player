#ifndef DSP_CORE_SPATIAL_EFFECT_H
#define DSP_CORE_SPATIAL_EFFECT_H

#include <cmath>
#include <algorithm>
#include "ParameterSmoother.h"

namespace dsp_core {

class SpatialEffect {
public:
    SpatialEffect() noexcept = default;

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;
        mWidthSmoother.setSampleRate(mSampleRate, 15.0f);
        mCrossfeedSmoother.setSampleRate(mSampleRate, 15.0f);
    }

    void setParams(float width, float crossfeed) noexcept {
        mWidthSmoother.setTarget(std::clamp(width, 0.0f, 2.0f));
        mCrossfeedSmoother.setTarget(std::clamp(crossfeed, 0.0f, 1.0f));
    }

    inline void processStereo(float& left, float& right) noexcept {
        float width = mWidthSmoother.getNextValue();
        float crossfeed = mCrossfeedSmoother.getNextValue();

        // 1. Crossfeed
        if (crossfeed > 0.001f) {
            float inL = left;
            float inR = right;
            left = inL * (1.0f - 0.5f * crossfeed) + inR * (0.5f * crossfeed);
            right = inR * (1.0f - 0.5f * crossfeed) + inL * (0.5f * crossfeed);
        }

        // 2. Mid/Side Stereo Width Processor
        float mid = (left + right) * 0.5f;
        float side = (left - right) * 0.5f;

        side *= width;

        left = flushDenormal(mid + side);
        right = flushDenormal(mid - side);
    }

    void reset() noexcept {}

private:
    float mSampleRate{48000.0f};

    ParameterSmoother mWidthSmoother{1.0f};
    ParameterSmoother mCrossfeedSmoother{0.0f};
};

} // namespace dsp_core

#endif // DSP_CORE_SPATIAL_EFFECT_H
