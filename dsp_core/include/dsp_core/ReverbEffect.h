#ifndef DSP_CORE_REVERB_EFFECT_H
#define DSP_CORE_REVERB_EFFECT_H

#include "CombFilter.h"
#include "AllpassFilter.h"
#include "ParameterSmoother.h"
#include <algorithm>

namespace dsp_core {

class ReverbEffect {
public:
    ReverbEffect() noexcept {
        initBuffers(44100.0f);
    }

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 44100.0f;
        initBuffers(mSampleRate);

        mRoomSizeSmoother.setSampleRate(mSampleRate, 15.0f);
        mDampSmoother.setSampleRate(mSampleRate, 15.0f);
        mWetSmoother.setSampleRate(mSampleRate, 15.0f);
        mDrySmoother.setSampleRate(mSampleRate, 15.0f);
        mWidthSmoother.setSampleRate(mSampleRate, 15.0f);
    }

    void setParams(float roomSize, float damping, float wet, float dry = 1.0f, float width = 1.0f) noexcept {
        mRoomSizeSmoother.setTarget(std::clamp(roomSize, 0.0f, 1.0f));
        mDampSmoother.setTarget(std::clamp(damping, 0.0f, 1.0f));
        mWetSmoother.setTarget(std::clamp(wet, 0.0f, 1.0f));
        mDrySmoother.setTarget(std::clamp(dry, 0.0f, 1.0f));
        mWidthSmoother.setTarget(std::clamp(width, 0.0f, 1.0f));
    }

    inline void processStereo(float& left, float& right) noexcept {
        float roomSize = mRoomSizeSmoother.getNextValue();
        float damping = mDampSmoother.getNextValue();
        float wet = mWetSmoother.getNextValue();
        float dry = mDrySmoother.getNextValue();
        float width = mWidthSmoother.getNextValue();

        float feedback = 0.7f + (roomSize * 0.28f);
        float damp = damping * 0.4f;

        float inMix = (left + right) * 0.015f;

        float outL = 0.0f;
        float outR = 0.0f;

        for (int i = 0; i < 8; ++i) {
            outL += mCombsL[i].process(inMix, feedback, damp);
            outR += mCombsR[i].process(inMix, feedback, damp);
        }

        for (int i = 0; i < 4; ++i) {
            outL = mAllpassesL[i].process(outL);
            outR = mAllpassesR[i].process(outR);
        }

        float wet1 = wet * (width * 0.5f + 0.5f);
        float wet2 = wet * ((1.0f - width) * 0.5f);

        left = left * dry + outL * wet1 + outR * wet2;
        right = right * dry + outR * wet1 + outL * wet2;
    }

    void reset() noexcept {
        for (int i = 0; i < 8; ++i) { mCombsL[i].reset(); mCombsR[i].reset(); }
        for (int i = 0; i < 4; ++i) { mAllpassesL[i].reset(); mAllpassesR[i].reset(); }
    }

private:
    float mSampleRate{44100.0f};

    ParameterSmoother mRoomSizeSmoother{0.5f};
    ParameterSmoother mDampSmoother{0.5f};
    ParameterSmoother mWetSmoother{0.33f};
    ParameterSmoother mDrySmoother{1.0f};
    ParameterSmoother mWidthSmoother{1.0f};

    CombFilter mCombsL[8];
    CombFilter mCombsR[8];
    AllpassFilter mAllpassesL[4];
    AllpassFilter mAllpassesR[4];

    void initBuffers(float sr) noexcept {
        float scale = sr / 44100.0f;

        static const int combDelaysL[8] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        static const int combDelaysR[8] = {1139, 1211, 1300, 1379, 1445, 1514, 1580, 1640};
        static const int allpassDelaysL[4] = {556, 441, 341, 225};
        static const int allpassDelaysR[4] = {579, 464, 364, 248};

        for (int i = 0; i < 8; ++i) {
            mCombsL[i].setBuffer(static_cast<int>(combDelaysL[i] * scale));
            mCombsR[i].setBuffer(static_cast<int>(combDelaysR[i] * scale));
        }

        for (int i = 0; i < 4; ++i) {
            mAllpassesL[i].setBuffer(static_cast<int>(allpassDelaysL[i] * scale));
            mAllpassesR[i].setBuffer(static_cast<int>(allpassDelaysR[i] * scale));
        }
    }
};

} // namespace dsp_core

#endif // DSP_CORE_REVERB_EFFECT_H
