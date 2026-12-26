#include <iostream>
#include <string>
#include <vector>
#include "WavFile.h"
#include "dsp_core/DspChain.h"

int main(int argc, char* argv[]) {
    std::cout << "========== dsp_cli - Standalone DSP Core CLI ==========\n";

    if (argc < 3) {
        std::cout << "Usage: dsp_cli <in.wav> <out.wav> [--preset preset.json]\n";
        return 1;
    }

    std::string inPath = argv[1];
    std::string outPath = argv[2];

    std::vector<float> pcmData;
    uint32_t sampleRate = 48000;
    uint16_t channels = 2;

    if (!readWavFloat(inPath, pcmData, sampleRate, channels)) {
        std::cerr << "Failed to read input WAV file: " << inPath << "\n";
        return 1;
    }

    std::cout << "Loaded: " << inPath << " (" << sampleRate << " Hz, " << channels << " channels, "
              << pcmData.size() << " samples)\n";

    dsp_core::DspChain chain;
    chain.prepare(static_cast<float>(sampleRate), 1024, channels);

    // Default 10-band preset configuration
    chain.params().eqEnabled.store(true);
    chain.params().eqBandsDb0.store(3.0f);  // 31 Hz
    chain.params().eqBandsDb3.store(2.0f);  // 250 Hz
    chain.params().eqBandsDb5.store(-1.0f); // 1 kHz
    chain.params().eqBandsDb9.store(2.0f);  // 16 kHz

    chain.params().compEnabled.store(true);
    chain.params().compThresholdDb.store(-18.0f);
    chain.params().compRatio.store(4.0f);

    chain.params().limiterEnabled.store(true);
    chain.params().limiterCeilingDb.store(-0.1f);

    int maxBlockSize = 512;
    int totalFrames = static_cast<int>(pcmData.size() / channels);

    for (int frameOffset = 0; frameOffset < totalFrames; frameOffset += maxBlockSize) {
        int framesToProcess = std::min(maxBlockSize, totalFrames - frameOffset);
        float* blockPtr = pcmData.data() + (frameOffset * channels);
        chain.process(blockPtr, framesToProcess);
    }

    if (!writeWav16(outPath, pcmData, sampleRate, channels)) {
        std::cerr << "Failed to write output WAV file: " << outPath << "\n";
        return 1;
    }

    std::cout << "Processed & Saved: " << outPath << " successfully!\n";
    return 0;
}
