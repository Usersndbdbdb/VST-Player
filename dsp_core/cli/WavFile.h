#ifndef WAV_FILE_H
#define WAV_FILE_H

#include <iostream>
#include <fstream>
#include <vector>
#include <cstdint>
#include <cstring>
#include <string>
#include <algorithm>

struct WavHeader {
    char riff[4];
    uint32_t fileSize;
    char wave[4];
    char fmt[4];
    uint32_t fmtSize;
    uint16_t audioFormat;
    uint16_t numChannels;
    uint32_t sampleRate;
    uint32_t byteRate;
    uint16_t blockAlign;
    uint16_t bitsPerSample;
    char data[4];
    uint32_t dataSize;
};

inline bool readWavFloat(const std::string& path, std::vector<float>& samples, uint32_t& sampleRate, uint16_t& channels) {
    std::ifstream file(path, std::ios::binary);
    if (!file.is_open()) return false;

    WavHeader header;
    file.read(reinterpret_cast<char*>(&header), sizeof(WavHeader));

    sampleRate = header.sampleRate;
    channels = header.numChannels;

    uint32_t numSamples = header.dataSize / (header.bitsPerSample / 8);
    samples.resize(numSamples);

    if (header.bitsPerSample == 16) {
        std::vector<int16_t> pcm16(numSamples);
        file.read(reinterpret_cast<char*>(pcm16.data()), header.dataSize);
        for (size_t i = 0; i < numSamples; ++i) {
            samples[i] = pcm16[i] / 32768.0f;
        }
    } else if (header.bitsPerSample == 32 && header.audioFormat == 3) {
        file.read(reinterpret_cast<char*>(samples.data()), header.dataSize);
    } else {
        return false;
    }
    return true;
}

inline bool writeWav16(const std::string& path, const std::vector<float>& samples, uint32_t sampleRate, uint16_t channels) {
    std::ofstream file(path, std::ios::binary);
    if (!file.is_open()) return false;

    uint32_t dataSize = static_cast<uint32_t>(samples.size() * sizeof(int16_t));
    WavHeader header;
    std::memcpy(header.riff, "RIFF", 4);
    header.fileSize = sizeof(WavHeader) - 8 + dataSize;
    std::memcpy(header.wave, "WAVE", 4);
    std::memcpy(header.fmt, "fmt ", 4);
    header.fmtSize = 16;
    header.audioFormat = 1;
    header.numChannels = channels;
    header.sampleRate = sampleRate;
    header.byteRate = sampleRate * channels * 2;
    header.blockAlign = channels * 2;
    header.bitsPerSample = 16;
    std::memcpy(header.data, "data", 4);
    header.dataSize = dataSize;

    file.write(reinterpret_cast<const char*>(&header), sizeof(WavHeader));

    std::vector<int16_t> pcm16(samples.size());
    for (size_t i = 0; i < samples.size(); ++i) {
        float s = std::max(-1.0f, std::min(1.0f, samples[i]));
        pcm16[i] = static_cast<int16_t>(s * 32767.0f);
    }
    file.write(reinterpret_cast<const char*>(pcm16.data()), dataSize);
    return true;
}

#endif // WAV_FILE_H
