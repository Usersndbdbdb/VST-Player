#ifndef DSP_CORE_DSP_CHAIN_H
#define DSP_CORE_DSP_CHAIN_H

#include "ParamBlock.h"
#include "TenBandEq.h"
#include "CompressorEffect.h"
#include "DelayEffect.h"
#include "SpatialEffect.h"
#include "ReverbEffect.h"
#include "LimiterEffect.h"
#include "ParameterSmoother.h"

namespace dsp_core {

class DspChain {
public:
    DspChain() noexcept;
    ~DspChain() noexcept = default;

    void prepare(float sampleRate, int maxFrames, int channels) noexcept;
    void process(float* interleaved, int frames) noexcept;

    ParamBlock& params() noexcept { return mParams; }
    const ParamBlock& params() const noexcept { return mParams; }

    float getCompressorGainReductionDb() const noexcept { return mCompressor.getGainReductionDb(); }
    float getLimiterGainReductionDb() const noexcept { return mLimiter.getGainReductionDb(); }

    void reset() noexcept;

private:
    ParamBlock mParams;
    float mSampleRate{48000.0f};
    int mChannels{2};

    ParameterSmoother mInputGainSmoother{1.0f};
    ParameterSmoother mOutputGainSmoother{1.0f};

    TenBandEq mEq;
    CompressorEffect mCompressor;
    DelayEffect mDelay;
    SpatialEffect mSpatial;
    ReverbEffect mReverb;
    LimiterEffect mLimiter;
};

} // namespace dsp_core

#endif // DSP_CORE_DSP_CHAIN_H
