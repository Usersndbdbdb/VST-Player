#ifndef DSP_CORE_TEN_BAND_EQ_H
#define DSP_CORE_TEN_BAND_EQ_H

#include "BiquadFilter.h"
#include "ParameterSmoother.h"

namespace dsp_core {

class TenBandEq {
public:
    static constexpr int NUM_BANDS = 10;
    static constexpr float FREQUENCIES[NUM_BANDS] = {
        31.0f, 62.0f, 125.0f, 250.0f, 500.0f, 1000.0f, 2000.0f, 4000.0f, 8000.0f, 16000.0f
    };

    TenBandEq() noexcept {
        for (int b = 0; b < NUM_BANDS; ++b) {
            mGainSmoothers[b].reset(0.0f);
        }
    }

    void setSampleRate(float sampleRate) noexcept {
        mSampleRate = (sampleRate > 0.0f) ? sampleRate : 48000.0f;

        // Band 0: Low Shelf at 31 Hz
        mFiltersL[0].configure(FilterType::LowShelf, FREQUENCIES[0], 0.7071f, mSampleRate);
        mFiltersR[0].configure(FilterType::LowShelf, FREQUENCIES[0], 0.7071f, mSampleRate);

        // Bands 1-8: Peaking filters (Q = 1.414 for 1-octave band spacing)
        for (int b = 1; b < NUM_BANDS - 1; ++b) {
            mFiltersL[b].configure(FilterType::Peaking, FREQUENCIES[b], 1.414f, mSampleRate);
            mFiltersR[b].configure(FilterType::Peaking, FREQUENCIES[b], 1.414f, mSampleRate);
        }

        // Band 9: High Shelf at 16 kHz
        mFiltersL[9].configure(FilterType::HighShelf, FREQUENCIES[9], 0.7071f, mSampleRate);
        mFiltersR[9].configure(FilterType::HighShelf, FREQUENCIES[9], 0.7071f, mSampleRate);

        for (int b = 0; b < NUM_BANDS; ++b) {
            mGainSmoothers[b].setSampleRate(mSampleRate, 15.0f);
        }
    }

    void setBandGain(int bandIndex, float gainDb) noexcept {
        if (bandIndex >= 0 && bandIndex < NUM_BANDS) {
            mGainSmoothers[bandIndex].setTarget(gainDb);
        }
    }

    inline void processStereo(float& left, float& right) noexcept {
        for (int b = 0; b < NUM_BANDS; ++b) {
            float gainDb = mGainSmoothers[b].getNextValue();
            mFiltersL[b].setGainDb(gainDb);
            mFiltersR[b].setGainDb(gainDb);

            left = mFiltersL[b].process(left);
            right = mFiltersR[b].process(right);
        }
    }

    void reset() noexcept {
        for (int b = 0; b < NUM_BANDS; ++b) {
            mFiltersL[b].reset();
            mFiltersR[b].reset();
        }
    }

private:
    float mSampleRate{48000.0f};
    BiquadFilter mFiltersL[NUM_BANDS];
    BiquadFilter mFiltersR[NUM_BANDS];
    ParameterSmoother mGainSmoothers[NUM_BANDS];
};

} // namespace dsp_core

#endif // DSP_CORE_TEN_BAND_EQ_H
