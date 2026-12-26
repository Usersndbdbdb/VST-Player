#ifndef VSTPLAYER_ALLPASS_FILTER_H
#define VSTPLAYER_ALLPASS_FILTER_H

#include <vector>
#include <algorithm>

class AllpassFilter {
public:
    AllpassFilter() = default;

    void setBuffer(int size) {
        if (size <= 0) return;
        mBuffer.assign(size, 0.0f);
        mBufferSize = size;
        mBufferIdx = 0;
    }

    float process(float input, float feedback = 0.5f) {
        if (mBufferSize <= 0) return input;

        float bufOut = mBuffer[mBufferIdx];
        float output = -input + bufOut;

        mBuffer[mBufferIdx] = input + (bufOut * feedback);

        if (++mBufferIdx >= mBufferSize) {
            mBufferIdx = 0;
        }

        return output;
    }

    void reset() {
        std::fill(mBuffer.begin(), mBuffer.end(), 0.0f);
        mBufferIdx = 0;
    }

private:
    std::vector<float> mBuffer;
    int mBufferSize{0};
    int mBufferIdx{0};
};

#endif // VSTPLAYER_ALLPASS_FILTER_H
