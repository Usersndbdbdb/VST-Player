#ifndef VSTPLAYER_COMB_FILTER_H
#define VSTPLAYER_COMB_FILTER_H

#include <vector>
#include <algorithm>

class CombFilter {
public:
    CombFilter() = default;

    void setBuffer(int size) {
        if (size <= 0) return;
        mBuffer.assign(size, 0.0f);
        mBufferSize = size;
        mBufferIdx = 0;
        mFilterStore = 0.0f;
    }

    float process(float input, float feedback, float damp) {
        if (mBufferSize <= 0) return input;

        float output = mBuffer[mBufferIdx];
        mFilterStore = (output * (1.0f - damp)) + (mFilterStore * damp);

        mBuffer[mBufferIdx] = input + (mFilterStore * feedback);

        if (++mBufferIdx >= mBufferSize) {
            mBufferIdx = 0;
        }

        return output;
    }

    void reset() {
        std::fill(mBuffer.begin(), mBuffer.end(), 0.0f);
        mFilterStore = 0.0f;
        mBufferIdx = 0;
    }

private:
    std::vector<float> mBuffer;
    int mBufferSize{0};
    int mBufferIdx{0};
    float mFilterStore{0.0f};
};

#endif // VSTPLAYER_COMB_FILTER_H
