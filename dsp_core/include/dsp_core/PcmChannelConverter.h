#ifndef DSP_CORE_PCM_CHANNEL_CONVERTER_H
#define DSP_CORE_PCM_CHANNEL_CONVERTER_H

#include <cstddef>
#include <cstdint>
#include <algorithm>

namespace dsp_core {

class PcmChannelConverter {
public:
    static constexpr size_t MAX_CHANNELS = 8;

    static bool isSupportedChannelCount(int32_t channels) noexcept {
        return (channels == 1 || channels == 2 || channels == 6 || channels == 8);
    }

    void reset() noexcept {
        mLeftoverCount = 0;
        std::fill(std::begin(mLeftoverBuffer), std::end(mLeftoverBuffer), 0.0f);
        mCurrentChannels = 0;
    }

    size_t convertToStereoFrames(
        const float* inputPcm,
        size_t numSamples,
        int32_t channels,
        float* outputStereoPcm,
        size_t maxStereoFramesOutput
    ) noexcept {
        if (inputPcm == nullptr || numSamples == 0 || outputStereoPcm == nullptr || maxStereoFramesOutput == 0) {
            return 0;
        }

        if (!isSupportedChannelCount(channels)) {
            return 0;
        }

        // Format change detection: if input channels changed, discard old leftover frame
        if (mCurrentChannels != channels) {
            mCurrentChannels = channels;
            mLeftoverCount = 0;
        }

        size_t inSampleIdx = 0;
        size_t framesProduced = 0;

        while (inSampleIdx < numSamples && framesProduced < maxStereoFramesOutput) {
            float frame[MAX_CHANNELS]{0.0f};
            size_t samplesInFrame = 0;

            if (mLeftoverCount > 0) {
                for (size_t k = 0; k < mLeftoverCount; ++k) {
                    frame[k] = mLeftoverBuffer[k];
                }
                samplesInFrame = mLeftoverCount;
                mLeftoverCount = 0;
            }

            while (samplesInFrame < static_cast<size_t>(channels) && inSampleIdx < numSamples) {
                frame[samplesInFrame++] = inputPcm[inSampleIdx++];
            }

            if (samplesInFrame < static_cast<size_t>(channels)) {
                // Incomplete frame at chunk boundary: save into leftover buffer
                for (size_t k = 0; k < samplesInFrame; ++k) {
                    mLeftoverBuffer[k] = frame[k];
                }
                mLeftoverCount = samplesInFrame;
                break;
            }

            float outL = 0.0f;
            float outR = 0.0f;

            if (channels == 1) { // Mono
                outL = frame[0];
                outR = frame[0];
            } else if (channels == 2) { // Stereo
                outL = frame[0];
                outR = frame[1];
            } else if (channels == 6) { // 5.1 Surround (L, R, C, LFE, Ls, Rs)
                float l = frame[0], r = frame[1], c = frame[2], lfe = frame[3], ls = frame[4], rs = frame[5];
                outL = 0.3431f * (l + 0.7071f * c + 0.7071f * ls + 0.5f * lfe);
                outR = 0.3431f * (r + 0.7071f * c + 0.7071f * rs + 0.5f * lfe);
            } else if (channels == 8) { // 7.1 Surround (L, R, C, LFE, Ls, Rs, Rls, Rrs)
                float l = frame[0], r = frame[1], c = frame[2], lfe = frame[3], ls = frame[4], rs = frame[5], rls = frame[6], rrs = frame[7];
                outL = 0.2929f * (l + 0.7071f * c + 0.7071f * ls + 0.5f * rls + 0.5f * lfe);
                outR = 0.2929f * (r + 0.7071f * c + 0.7071f * rs + 0.5f * rrs + 0.5f * lfe);
            }

            outputStereoPcm[framesProduced * 2] = outL;
            outputStereoPcm[framesProduced * 2 + 1] = outR;
            framesProduced++;
        }

        return framesProduced;
    }

private:
    float mLeftoverBuffer[MAX_CHANNELS]{0.0f};
    size_t mLeftoverCount{0};
    int32_t mCurrentChannels{0};
};

} // namespace dsp_core

#endif // DSP_CORE_PCM_CHANNEL_CONVERTER_H
