#ifndef VSTPLAYER_BIQUAD_FILTER_H
#define VSTPLAYER_BIQUAD_FILTER_H

#include <cmath>
#include <algorithm>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

class BiquadFilter {
public:
    BiquadFilter() = default;

    void setLowShelf(float sampleRate, float frequency, float gainDb, float Q = 0.7071f) {
        if (sampleRate <= 0.0f) return;
        float A = std::pow(10.0f, gainDb / 40.0f);
        float omega = 2.0f * M_PI * frequency / sampleRate;
        float cosOmega = std::cos(omega);
        float sinOmega = std::sin(omega);
        float alpha = sinOmega / (2.0f * Q);
        float beta = 2.0f * std::sqrt(A) * alpha;

        float b0 = A * ((A + 1.0f) - (A - 1.0f) * cosOmega + beta);
        float b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosOmega);
        float b2 = A * ((A + 1.0f) - (A - 1.0f) * cosOmega - beta);
        float a0 = (A + 1.0f) + (A - 1.0f) * cosOmega + beta;
        float a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosOmega);
        float a2 = (A + 1.0f) + (A - 1.0f) * cosOmega - beta;

        setCoefficients(b0, b1, b2, a0, a1, a2);
    }

    void setPeaking(float sampleRate, float frequency, float gainDb, float Q = 1.0f) {
        if (sampleRate <= 0.0f) return;
        float A = std::pow(10.0f, gainDb / 40.0f);
        float omega = 2.0f * M_PI * frequency / sampleRate;
        float cosOmega = std::cos(omega);
        float sinOmega = std::sin(omega);
        float alpha = sinOmega / (2.0f * Q);

        float b0 = 1.0f + alpha * A;
        float b1 = -2.0f * cosOmega;
        float b2 = 1.0f - alpha * A;
        float a0 = 1.0f + alpha / A;
        float a1 = -2.0f * cosOmega;
        float a2 = 1.0f - alpha / A;

        setCoefficients(b0, b1, b2, a0, a1, a2);
    }

    void setHighShelf(float sampleRate, float frequency, float gainDb, float Q = 0.7071f) {
        if (sampleRate <= 0.0f) return;
        float A = std::pow(10.0f, gainDb / 40.0f);
        float omega = 2.0f * M_PI * frequency / sampleRate;
        float cosOmega = std::cos(omega);
        float sinOmega = std::sin(omega);
        float alpha = sinOmega / (2.0f * Q);
        float beta = 2.0f * std::sqrt(A) * alpha;

        float b0 = A * ((A + 1.0f) + (A - 1.0f) * cosOmega + beta);
        float b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosOmega);
        float b2 = A * ((A + 1.0f) + (A - 1.0f) * cosOmega - beta);
        float a0 = (A + 1.0f) - (A - 1.0f) * cosOmega + beta;
        float a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosOmega);
        float a2 = (A + 1.0f) - (A - 1.0f) * cosOmega - beta;

        setCoefficients(b0, b1, b2, a0, a1, a2);
    }

    float processSample(float input, int channel) {
        if (channel < 0 || channel >= 2) return input;

        float &z1 = mZ1[channel];
        float &z2 = mZ2[channel];

        float output = mB0 * input + z1;
        z1 = mB1 * input - mA1 * output + z2;
        z2 = mB2 * input - mA2 * output;

        return output;
    }

    void reset() {
        mZ1[0] = mZ1[1] = 0.0f;
        mZ2[0] = mZ2[1] = 0.0f;
    }

private:
    float mB0{1.0f}, mB1{0.0f}, mB2{0.0f};
    float mA1{0.0f}, mA2{0.0f};
    float mZ1[2]{0.0f, 0.0f};
    float mZ2[2]{0.0f, 0.0f};

    void setCoefficients(float b0, float b1, float b2, float a0, float a1, float a2) {
        if (a0 == 0.0f) return;
        mB0 = b0 / a0;
        mB1 = b1 / a0;
        mB2 = b2 / a0;
        mA1 = a1 / a0;
        mA2 = a2 / a0;
    }
};

#endif // VSTPLAYER_BIQUAD_FILTER_H
