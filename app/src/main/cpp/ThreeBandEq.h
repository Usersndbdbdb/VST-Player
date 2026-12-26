#ifndef VSTPLAYER_THREE_BAND_EQ_H
#define VSTPLAYER_THREE_BAND_EQ_H

#include "BiquadFilter.h"
#include "ParameterSmoother.h"
#include <atomic>
#include <mutex>

class ThreeBandEq {
public:
    ThreeBandEq() = default;

    void setSampleRate(float sampleRate) {
        if (sampleRate <= 0.0f) return;
        std::lock_guard<std::mutex> lock(mMutex);
        mSampleRate = sampleRate;
        mLowSmoother.setSampleRate(sampleRate, 15.0f);
        mMidSmoother.setSampleRate(sampleRate, 15.0f);
        mHighSmoother.setSampleRate(sampleRate, 15.0f);
        updateFilters();
    }

    void setEnabled(bool enabled) {
        mEnabled.store(enabled);
    }

    bool isEnabled() const {
        return mEnabled.load();
    }

    void setLowGain(float gainDb) {
        mLowSmoother.setTarget(gainDb);
    }

    void setMidGain(float gainDb) {
        mMidSmoother.setTarget(gainDb);
    }

    void setHighGain(float gainDb) {
        mHighSmoother.setTarget(gainDb);
    }

    float getLowGain() const { return mLowSmoother.getTargetValue(); }
    float getMidGain() const { return mMidSmoother.getTargetValue(); }
    float getHighGain() const { return mHighSmoother.getTargetValue(); }

    void processStereo(float &left, float &right) {
        if (!mEnabled.load()) return;

        std::lock_guard<std::mutex> lock(mMutex);

        if (mLowSmoother.isSmoothing() || mMidSmoother.isSmoothing() || mHighSmoother.isSmoothing()) {
            float lowGain = mLowSmoother.getNextValue();
            float midGain = mMidSmoother.getNextValue();
            float highGain = mHighSmoother.getNextValue();

            mLowFilter.setLowShelf(mSampleRate, 250.0f, lowGain, 0.7071f);
            mMidFilter.setPeaking(mSampleRate, 1000.0f, midGain, 1.0f);
            mHighFilter.setHighShelf(mSampleRate, 4000.0f, highGain, 0.7071f);
        }

        left = mLowFilter.processSample(left, 0);
        left = mMidFilter.processSample(left, 0);
        left = mHighFilter.processSample(left, 0);

        right = mLowFilter.processSample(right, 1);
        right = mMidFilter.processSample(right, 1);
        right = mHighFilter.processSample(right, 1);
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mMutex);
        mLowFilter.reset();
        mMidFilter.reset();
        mHighFilter.reset();
    }

private:
    std::atomic<bool> mEnabled{true};
    float mSampleRate{48000.0f};
    std::mutex mMutex;

    ParameterSmoother mLowSmoother{0.0f};
    ParameterSmoother mMidSmoother{0.0f};
    ParameterSmoother mHighSmoother{0.0f};

    BiquadFilter mLowFilter;
    BiquadFilter mMidFilter;
    BiquadFilter mHighFilter;

    void updateFilters() {
        mLowFilter.setLowShelf(mSampleRate, 250.0f, mLowSmoother.getCurrentValue(), 0.7071f);
        mMidFilter.setPeaking(mSampleRate, 1000.0f, mMidSmoother.getCurrentValue(), 1.0f);
        mHighFilter.setHighShelf(mSampleRate, 4000.0f, mHighSmoother.getCurrentValue(), 0.7071f);
    }
};

#endif // VSTPLAYER_THREE_BAND_EQ_H
