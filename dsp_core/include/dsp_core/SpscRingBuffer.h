#ifndef DSP_CORE_SPSC_RING_BUFFER_H
#define DSP_CORE_SPSC_RING_BUFFER_H

#include <atomic>
#include <vector>
#include <algorithm>
#include <cstddef>
#include <cstdint>

namespace dsp_core {

template <size_t CapacityFrames>
class SpscRingBuffer {
public:
    static constexpr size_t CAPACITY_FRAMES = CapacityFrames;
    static constexpr size_t CAPACITY_FLOATS = CAPACITY_FRAMES * 2;

    SpscRingBuffer() {
        mBuffer.assign(CAPACITY_FLOATS, 0.0f);
    }

    size_t getOccupancyFrames() const noexcept {
        size_t wFr = mWriteFrame.load(std::memory_order_relaxed);
        size_t rFr = mReadFrame.load(std::memory_order_relaxed);
        return (wFr + CAPACITY_FRAMES - rFr) % CAPACITY_FRAMES;
    }

    uint64_t getOverflowCount() const noexcept { return mOverflowCount.load(std::memory_order_relaxed); }
    uint64_t getUnderflowCount() const noexcept { return mUnderflowCount.load(std::memory_order_relaxed); }

    void resetConsumerReadIndex() noexcept {
        mReadFrame.store(0, std::memory_order_release);
    }

    void resetProducerWriteIndex() noexcept {
        mWriteFrame.store(0, std::memory_order_release);
    }

    size_t writeStereoFrames(const float* stereoPcm, size_t numFrames) noexcept {
        if (stereoPcm == nullptr || numFrames == 0) return 0;

        size_t wFr = mWriteFrame.load(std::memory_order_relaxed);
        size_t rFr = mReadFrame.load(std::memory_order_acquire);

        size_t availRead = (wFr + CAPACITY_FRAMES - rFr) % CAPACITY_FRAMES;
        size_t availWrite = CAPACITY_FRAMES - 1 - availRead;

        size_t framesAccepted = std::min(numFrames, availWrite);
        if (framesAccepted < numFrames) {
            mOverflowCount.fetch_add(numFrames - framesAccepted, std::memory_order_relaxed);
        }

        for (size_t f = 0; f < framesAccepted; ++f) {
            size_t bufIdx = ((wFr + f) % CAPACITY_FRAMES) * 2;
            mBuffer[bufIdx] = stereoPcm[f * 2];
            mBuffer[bufIdx + 1] = stereoPcm[f * 2 + 1];
        }

        mWriteFrame.store((wFr + framesAccepted) % CAPACITY_FRAMES, std::memory_order_release);
        return framesAccepted;
    }

    size_t readStereoFrames(float* outputStereoPcm, size_t numFramesRequested) noexcept {
        if (outputStereoPcm == nullptr || numFramesRequested == 0) return 0;

        size_t rFr = mReadFrame.load(std::memory_order_relaxed);
        size_t wFr = mWriteFrame.load(std::memory_order_acquire);

        size_t availRead = (wFr + CAPACITY_FRAMES - rFr) % CAPACITY_FRAMES;
        size_t framesToRead = std::min(numFramesRequested, availRead);

        if (framesToRead < numFramesRequested) {
            mUnderflowCount.fetch_add(numFramesRequested - framesToRead, std::memory_order_relaxed);
        }

        for (size_t f = 0; f < framesToRead; ++f) {
            size_t bufIdx = ((rFr + f) % CAPACITY_FRAMES) * 2;
            outputStereoPcm[f * 2] = mBuffer[bufIdx];
            outputStereoPcm[f * 2 + 1] = mBuffer[bufIdx + 1];
        }

        for (size_t f = framesToRead; f < numFramesRequested; ++f) {
            outputStereoPcm[f * 2] = 0.0f;
            outputStereoPcm[f * 2 + 1] = 0.0f;
        }

        mReadFrame.store((rFr + framesToRead) % CAPACITY_FRAMES, std::memory_order_release);
        return framesToRead;
    }

private:
    std::vector<float> mBuffer;
    std::atomic<size_t> mReadFrame{0};
    std::atomic<size_t> mWriteFrame{0};
    std::atomic<uint64_t> mOverflowCount{0};
    std::atomic<uint64_t> mUnderflowCount{0};
};

} // namespace dsp_core

#endif // DSP_CORE_SPSC_RING_BUFFER_H
