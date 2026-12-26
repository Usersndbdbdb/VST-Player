#ifndef VSTPLAYER_REVERB_EFFECT_H
#define VSTPLAYER_REVERB_EFFECT_H

#include "CombFilter.h"
#include "AllpassFilter.h"
#include <atomic>
#include <mutex>
#include <cmath>
#include <algorithm>

class ReverbEffect {
public:
    ReverbEffect() {
        initBuffers();
    }

    void setSampleRate(float sampleRate) {
        if (sampleRate <= 0.0f) return;
        std::lock_guard<std::mutex> lock(mMutex);
        mSampleRate = sampleRate;
        float scale = sampleRate / 44100.0f;
        initBuffers(scale);
    }

    void setEnabled(bool enabled) { mEnabled.store(enabled); }
    bool isEnabled() const { return mEnabled.load(); }

    void setRoomSize(float size) {
        mRoomSize.store(std::clamp(size, 0.0f, 1.0f));
    }

    void setDamping(float damp) {
        mDamping.store(std::clamp(damp, 0.0f, 1.0f));
    }

    void setWet(float wet) {
        mWet.store(std::clamp(wet, 0.0f, 1.0f));
    }

    void setDry(float dry) {
        mDry.store(std::clamp(dry, 0.0f, 1.0f));
    }

    void setWidth(float width) {
        mWidth.store(std::clamp(width, 0.0f, 1.0f));
    }

    float getRoomSize() const { return mRoomSize.load(); }
    float getDamping() const { return mDamping.load(); }
    float getWet() const { return mWet.load(); }
    float getDry() const { return mDry.load(); }
    float getWidth() const { return mWidth.load(); }

    void processStereo(float &left, float &right) {
        if (!mEnabled.load()) return;

        std::lock_guard<std::mutex> lock(mMutex);

        float inMono = (left + right) * 0.5f * 0.015f;
        float outL = 0.0f;
        float outR = 0.0f;

        float feedback = mRoomSize.load() * 0.28f + 0.70f;
        float damp = mDamping.load() * 0.4f;

        for (int i = 0; i < 8; ++i) {
            outL += mCombL[i].process(inMono, feedback, damp);
            outR += mCombR[i].process(inMono, feedback, damp);
        }

        for (int i = 0; i < 4; ++i) {
            outL = mAllpassL[i].process(outL, 0.5f);
            outR = mAllpassR[i].process(outR, 0.5f);
        }

        float wet = mWet.load();
        float dry = mDry.load();
        float width = mWidth.load();

        float wet1 = wet * (width * 0.5f + 0.5f);
        float wet2 = wet * ((1.0f - width) * 0.5f);

        float finalL = left * dry + outL * wet1 + outR * wet2;
        float finalR = right * dry + outR * wet1 + outL * wet2;

        left = finalL;
        right = finalR;
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mMutex);
        for (int i = 0; i < 8; ++i) {
            mCombL[i].reset();
            mCombR[i].reset();
        }
        for (int i = 0; i < 4; ++i) {
            mAllpassL[i].reset();
            mAllpassR[i].reset();
        }
    }

private:
    std::atomic<bool> mEnabled{false};
    std::atomic<float> mRoomSize{0.5f}; // 0.0 to 1.0
    std::atomic<float> mDamping{0.5f};  // 0.0 to 1.0
    std::atomic<float> mWet{0.33f};     // 0.0 to 1.0
    std::atomic<float> mDry{1.0f};      // 0.0 to 1.0
    std::atomic<float> mWidth{1.0f};    // 0.0 to 1.0

    float mSampleRate{48000.0f};
    std::mutex mMutex;

    CombFilter mCombL[8];
    CombFilter mCombR[8];

    AllpassFilter mAllpassL[4];
    AllpassFilter mAllpassR[4];

    void initBuffers(float scale = 1.0f) {
        static const int combLengths[8] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        static const int allpassLengths[4] = {556, 441, 341, 225};
        static const int stereoSpread = 23;

        for (int i = 0; i < 8; ++i) {
            int lenL = static_cast<int>(combLengths[i] * scale);
            int lenR = static_cast<int>((combLengths[i] + stereoSpread) * scale);
            mCombL[i].setBuffer(lenL);
            mCombR[i].setBuffer(lenR);
        }

        for (int i = 0; i < 4; ++i) {
            int lenL = static_cast<int>(allpassLengths[i] * scale);
            int lenR = static_cast<int>((allpassLengths[i] + stereoSpread) * scale);
            mAllpassL[i].setBuffer(lenL);
            mAllpassR[i].setBuffer(lenR);
        }
    }
};

#endif // VSTPLAYER_REVERB_EFFECT_H
