#ifndef DSP_CORE_PARAM_BLOCK_H
#define DSP_CORE_PARAM_BLOCK_H

#include <atomic>

namespace dsp_core {

static_assert(std::atomic<float>::is_always_lock_free, "std::atomic<float> must be lock-free on target platform!");

struct ParamBlock {
    // Master Controls
    std::atomic<bool> masterBypass{false};
    std::atomic<float> inputGainDb{0.0f};
    std::atomic<float> outputGainDb{0.0f};

    // 10-Band EQ Parameters (31Hz, 62Hz, 125Hz, 250Hz, 500Hz, 1kHz, 2kHz, 4kHz, 8kHz, 16kHz)
    std::atomic<bool> eqEnabled{true};
    std::atomic<float> eqBandsDb0{0.0f};  // 31 Hz
    std::atomic<float> eqBandsDb1{0.0f};  // 62 Hz
    std::atomic<float> eqBandsDb2{0.0f};  // 125 Hz
    std::atomic<float> eqBandsDb3{0.0f};  // 250 Hz
    std::atomic<float> eqBandsDb4{0.0f};  // 500 Hz
    std::atomic<float> eqBandsDb5{0.0f};  // 1 kHz
    std::atomic<float> eqBandsDb6{0.0f};  // 2 kHz
    std::atomic<float> eqBandsDb7{0.0f};  // 4 kHz
    std::atomic<float> eqBandsDb8{0.0f};  // 8 kHz
    std::atomic<float> eqBandsDb9{0.0f};  // 16 kHz

    // Dynamic Range Compressor Parameters
    std::atomic<bool> compEnabled{false};
    std::atomic<float> compThresholdDb{-18.0f};
    std::atomic<float> compRatio{4.0f};
    std::atomic<float> compAttackMs{20.0f};
    std::atomic<float> compReleaseMs{150.0f};
    std::atomic<float> compMakeupDb{0.0f};
    std::atomic<float> compKneeDb{3.0f};
    std::atomic<float> compWet{1.0f};

    // Digital Delay Parameters
    std::atomic<bool> delayEnabled{false};
    std::atomic<float> delayTimeMs{250.0f};
    std::atomic<float> delayFeedback{0.4f};
    std::atomic<float> delayWet{0.4f};

    // Spatial Stereo Processor (M/S Width & Crossfeed)
    std::atomic<bool> spatialEnabled{false};
    std::atomic<float> spatialWidth{1.0f};    // 0.0 = Mono, 1.0 = Stereo, 2.0 = Extra Wide
    std::atomic<float> spatialCrossfeed{0.0f};// 0.0 = None, 1.0 = Max Crossfeed

    // Reverb Parameters (Freeverb)
    std::atomic<bool> reverbEnabled{false};
    std::atomic<float> reverbRoomSize{0.5f};
    std::atomic<float> reverbDamping{0.5f};
    std::atomic<float> reverbWet{0.33f};
    std::atomic<float> reverbDry{1.0f};
    std::atomic<float> reverbWidth{1.0f};

    // Brickwall Peak Limiter Parameters
    std::atomic<bool> limiterEnabled{true};
    std::atomic<float> limiterCeilingDb{-0.1f};
    std::atomic<float> limiterThresholdDb{-0.5f};
    std::atomic<float> limiterReleaseMs{50.0f};
};

} // namespace dsp_core

#endif // DSP_CORE_PARAM_BLOCK_H
