#ifndef DSP_CORE_THREE_BAND_EQ_H
#define DSP_CORE_THREE_BAND_EQ_H

#include "BiquadFilter.h"
#include "ParameterSmoother.h"

namespace dsp_core {

class ThreeBandEq {
public:
    ThreeBandEq() noexcept = default;

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = sampleRate;
        mLowL.configure(FilterType::LowShelf, 250.0f, 0.7071f, sampleRate);
        mLowR.configure(FilterType::LowShelf, 250.0f, 0.7071f, sampleRate);

        mMidL.configure(FilterType::Peaking, 1000.0f, 1.0f, sampleRate);
        mMidR.configure(FilterType::Peaking, 1000.0f, 1.0f, sampleRate);

        mHighL.configure(FilterType::HighShelf, 4000.0f, 0.7071f, sampleRate);
        mHighR.configure(FilterType::HighShelf, 4000.0f, 0.7071f, sampleRate);

        mLowSmoother.setSampleRate(sampleRate, 15.0f);
        mMidSmoother.setSampleRate(sampleRate, 15.0f);
        mHighSmoother.setSampleRate(sampleRate, 15.0f);
    }

    void setGains(float lowGainDb, float midGainDb, float highGainDb) noexcept {
        mLowSmoother.setTarget(lowGainDb);
        mMidSmoother.setTarget(midGainDb);
        mHighSmoother.setTarget(highGainDb);
    }

    inline void processStereo(float& left, float& right) noexcept {
        float lowGain = mLowSmoother.getNextValue();
        float midGain = mMidSmoother.getNextValue();
        float highGain = mHighSmoother.getNextValue();

        mLowL.setGainDb(lowGain);
        mLowR.setGainDb(lowGain);
        mMidL.setGainDb(midGain);
        mMidR.setGainDb(midGain);
        mHighL.setGainDb(highGain);
        mHighR.setGainDb(highGain);

        left = mLowL.process(left);
        left = mMidL.process(left);
        left = mHighL.process(left);

        right = mLowR.process(right);
        right = mMidR.process(right);
        right = mHighR.process(right);
    }

    void reset() noexcept {
        mLowL.reset(); mLowR.reset();
        mMidL.reset(); mMidR.reset();
        mHighL.reset(); mHighR.reset();
    }

private:
    float mSampleRate{48000.0f};

    BiquadFilter mLowL, mLowR;
    BiquadFilter mMidL, mMidR;
    BiquadFilter mHighL, mHighR;

    ParameterSmoother mLowSmoother{0.0f};
    ParameterSmoother mMidSmoother{0.0f};
    ParameterSmoother mHighSmoother{0.0f};
};

} // namespace dsp_core

#endif // DSP_CORE_THREE_BAND_EQ_H
