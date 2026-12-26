#include "dsp_core/DspChain.h"
#include <cmath>
#include <algorithm>

namespace dsp_core {

DspChain::DspChain() noexcept {
    prepare(48000.0f, 1024, 2);
}

void DspChain::prepare(float sampleRate, int maxFrames, int channels) noexcept {
    mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;
    mChannels = (channels > 0) ? channels : 2;

    mInputGainSmoother.setSampleRate(mSampleRate, 15.0f);
    mOutputGainSmoother.setSampleRate(mSampleRate, 15.0f);

    mEq.setSampleRate(mSampleRate);
    mCompressor.setSampleRate(mSampleRate);
    mDelay.setSampleRate(mSampleRate);
    mSpatial.setSampleRate(mSampleRate);
    mReverb.setSampleRate(mSampleRate);
    mLimiter.setSampleRate(mSampleRate);
}

void DspChain::reset() noexcept {
    mEq.reset();
    mCompressor.reset();
    mDelay.reset();
    mSpatial.reset();
    mReverb.reset();
    mLimiter.reset();
}

void DspChain::process(float* interleaved, int frames) noexcept {
    if (interleaved == nullptr || frames <= 0) return;

    if (mParams.masterBypass.load()) {
        return; // Pass through unprocessed
    }

    // Sync parameters from lock-free ParamBlock
    float inGainDb = mParams.inputGainDb.load();
    float outGainDb = mParams.outputGainDb.load();

    mInputGainSmoother.setTarget(std::pow(10.0f, inGainDb / 20.0f));
    mOutputGainSmoother.setTarget(std::pow(10.0f, outGainDb / 20.0f));

    bool eqEn = mParams.eqEnabled.load();
    if (eqEn) {
        mEq.setBandGain(0, mParams.eqBandsDb0.load());
        mEq.setBandGain(1, mParams.eqBandsDb1.load());
        mEq.setBandGain(2, mParams.eqBandsDb2.load());
        mEq.setBandGain(3, mParams.eqBandsDb3.load());
        mEq.setBandGain(4, mParams.eqBandsDb4.load());
        mEq.setBandGain(5, mParams.eqBandsDb5.load());
        mEq.setBandGain(6, mParams.eqBandsDb6.load());
        mEq.setBandGain(7, mParams.eqBandsDb7.load());
        mEq.setBandGain(8, mParams.eqBandsDb8.load());
        mEq.setBandGain(9, mParams.eqBandsDb9.load());
    }

    bool compEn = mParams.compEnabled.load();
    if (compEn) {
        mCompressor.setParams(
            mParams.compThresholdDb.load(),
            mParams.compRatio.load(),
            mParams.compAttackMs.load(),
            mParams.compReleaseMs.load(),
            mParams.compMakeupDb.load(),
            mParams.compWet.load(),
            mParams.compKneeDb.load()
        );
    }

    bool delayEn = mParams.delayEnabled.load();
    if (delayEn) {
        mDelay.setParams(
            mParams.delayTimeMs.load(),
            mParams.delayFeedback.load(),
            mParams.delayWet.load()
        );
    }

    bool spatialEn = mParams.spatialEnabled.load();
    if (spatialEn) {
        mSpatial.setParams(
            mParams.spatialWidth.load(),
            mParams.spatialCrossfeed.load()
        );
    }

    bool reverbEn = mParams.reverbEnabled.load();
    if (reverbEn) {
        mReverb.setParams(
            mParams.reverbRoomSize.load(),
            mParams.reverbDamping.load(),
            mParams.reverbWet.load(),
            mParams.reverbDry.load(),
            mParams.reverbWidth.load()
        );
    }

    bool limiterEn = mParams.limiterEnabled.load();
    if (limiterEn) {
        mLimiter.setParams(
            mParams.limiterCeilingDb.load(),
            mParams.limiterThresholdDb.load(),
            mParams.limiterReleaseMs.load()
        );
    }

    // Real-Time Processing Loop (In-Place)
    for (int f = 0; f < frames; ++f) {
        float inGain = mInputGainSmoother.getNextValue();
        float outGain = mOutputGainSmoother.getNextValue();

        float left = 0.0f;
        float right = 0.0f;

        if (mChannels == 1) {
            left = interleaved[f] * inGain;
            right = left;
        } else {
            left = interleaved[f * 2] * inGain;
            right = interleaved[f * 2 + 1] * inGain;
        }

        // 1. 10-Band EQ
        if (eqEn) {
            mEq.processStereo(left, right);
        }

        // 2. Dynamic Range Compressor
        if (compEn) {
            mCompressor.processStereo(left, right);
        }

        // 3. Digital Delay
        if (delayEn) {
            mDelay.processStereo(left, right);
        }

        // 4. Spatial Processor (M/S Width + Crossfeed)
        if (spatialEn) {
            mSpatial.processStereo(left, right);
        }

        // 5. Reverb
        if (reverbEn) {
            mReverb.processStereo(left, right);
        }

        // 6. Output Gain
        left *= outGain;
        right *= outGain;

        // 7. Brickwall Peak Limiter
        if (limiterEn) {
            mLimiter.processStereo(left, right);
        }

        // Write output interleaved
        if (mChannels == 1) {
            interleaved[f] = (left + right) * 0.5f;
        } else {
            interleaved[f * 2] = left;
            interleaved[f * 2 + 1] = right;
        }
    }
}

} // namespace dsp_core
