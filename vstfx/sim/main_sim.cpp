#include <iostream>
#include <vector>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include "hardware/audio_effect.h"

int main(int argc, char* argv[]) {
    std::cout << "========== vstfx_sim - Host Effect Simulator ==========\n";

    const char* libPath = (argc > 1) ? argv[1] : "./libvstfx.so";
    std::cout << "Loading shared library: " << libPath << "\n";

    void* handle = dlopen(libPath, RTLD_NOW | RTLD_LOCAL);
    if (!handle) {
        std::cerr << "FAILED to dlopen " << libPath << ": " << dlerror() << "\n";
        return 1;
    }

    auto* aeli = reinterpret_cast<audio_effect_library_t*>(dlsym(handle, "AELI"));
    if (!aeli) {
        std::cerr << "FAILED to find symbol 'AELI': " << dlerror() << "\n";
        dlclose(handle);
        return 1;
    }

    std::cout << "Found AELI Symbol: Name = '" << aeli->name << "', Implementor = '" << aeli->implementor << "'\n";

    // 1. Get Descriptor
    effect_descriptor_t desc;
    effect_uuid_t typeUuid = {0xc2e5d5f0, 0x94bd, 0x4763, 0x9cac, {0x4e, 0x23, 0x4d, 0x06, 0x83, 0x9e}};
    int res = aeli->get_descriptor(&typeUuid, &desc);
    std::cout << "AELI get_descriptor res: " << res << " | Effect Name: " << desc.name << "\n";

    // 2. Create Effect
    effect_handle_t fxHandle = nullptr;
    res = aeli->create_effect(&typeUuid, 1024 /* sessionId */, 1 /* ioId */, &fxHandle);
    if (res != 0 || fxHandle == nullptr) {
        std::cerr << "FAILED to create effect instance: " << res << "\n";
        dlclose(handle);
        return 1;
    }
    std::cout << "Created Effect Instance Handle: " << fxHandle << "\n";

    // 3. Command: INIT
    int32_t replyStatus = -1;
    uint32_t replySize = sizeof(int32_t);
    res = (*fxHandle)->command(fxHandle, EFFECT_CMD_INIT, 0, nullptr, &replySize, &replyStatus);
    std::cout << "CMD_INIT res: " << res << ", status: " << replyStatus << "\n";

    // 4. Command: SET_CONFIG (48kHz, Stereo, PCM Float)
    effect_config_t config;
    std::memset(&config, 0, sizeof(effect_config_t));
    config.inputCfg.samplingRate = 48000;
    config.inputCfg.format = AUDIO_FORMAT_PCM_FLOAT;
    config.inputCfg.accessMode = EFFECT_BUFFER_ACCESS_WRITE;
    config.outputCfg.samplingRate = 48000;
    config.outputCfg.format = AUDIO_FORMAT_PCM_FLOAT;
    config.outputCfg.accessMode = EFFECT_BUFFER_ACCESS_WRITE;

    replySize = sizeof(int32_t);
    res = (*fxHandle)->command(fxHandle, EFFECT_CMD_SET_CONFIG, sizeof(effect_config_t), &config, &replySize, &replyStatus);
    std::cout << "CMD_SET_CONFIG res: " << res << ", status: " << replyStatus << "\n";

    // 5. Command: ENABLE
    replySize = sizeof(int32_t);
    res = (*fxHandle)->command(fxHandle, EFFECT_CMD_ENABLE, 0, nullptr, &replySize, &replyStatus);
    std::cout << "CMD_ENABLE res: " << res << ", status: " << replyStatus << "\n";

    // 6. Process PCM Float Buffers - Measure Pre-Change Peak
    float inAmp = 0.5f; // Pre-change input amplitude: 0.5 linear (-6.0206 dBFS)
    size_t numFrames = 480;
    std::vector<float> inPcmFloat(numFrames * 2, inAmp);
    std::vector<float> outPcmFloat(numFrames * 2, 0.0f);

    audio_buffer_t inBufFloat{numFrames, {inPcmFloat.data()}};
    audio_buffer_t outBufFloat{numFrames, {outPcmFloat.data()}};

    for (int i = 0; i < 50; ++i) {
        res = (*fxHandle)->process(fxHandle, &inBufFloat, &outBufFloat);
    }

    float prePeak = outPcmFloat[0];
    float prePeakDb = 20.0f * std::log10(prePeak);
    std::cout << "Pre-Change Input Amplitude: " << inAmp << " | Pre-Change Peak: " << prePeak
              << " (" << prePeakDb << " dBFS)\n";

    // 7. Command: SET_PARAM - Diagnostic "-6 dB test mode" (Param ID 99)
    struct {
        int32_t paramId;
        float value;
    } paramCmd = {99, -6.0f};

    replySize = sizeof(int32_t);
    res = (*fxHandle)->command(fxHandle, EFFECT_CMD_SET_PARAM, sizeof(paramCmd), &paramCmd, &replySize, &replyStatus);
    std::cout << "CMD_SET_PARAM '-6 dB test mode' res: " << res << ", status: " << replyStatus << "\n";

    // Process 200 blocks to allow parameter smoother to reach steady state
    for (int i = 0; i < 200; ++i) {
        res = (*fxHandle)->process(fxHandle, &inBufFloat, &outBufFloat);
    }

    float postPeak = outPcmFloat[0];
    float postPeakDb = 20.0f * std::log10(postPeak);
    float diffDb = postPeakDb - prePeakDb;

    std::cout << "Post-Change Peak (after 200 blocks): " << postPeak << " (" << postPeakDb << " dBFS)\n";
    std::cout << "Measured Attenuation Difference: " << diffDb << " dB (Expected: -6.0 +/- 0.1 dB)\n";

    if (std::abs(diffDb - (-6.0f)) <= 0.1f) {
        std::cout << "-6 dB Test Mode Verification: PASSED!\n";
    } else {
        std::cout << "-6 dB Test Mode Verification: FAILED!\n";
    }

    // 8. Process PCM 16-bit Buffers
    config.inputCfg.format = AUDIO_FORMAT_PCM_16_BIT;
    config.outputCfg.format = AUDIO_FORMAT_PCM_16_BIT;
    replySize = sizeof(int32_t);
    (*fxHandle)->command(fxHandle, EFFECT_CMD_SET_CONFIG, sizeof(effect_config_t), &config, &replySize, &replyStatus);

    std::vector<int16_t> inPcm16(numFrames * 2, 16384); // 0.5 linear
    std::vector<int16_t> outPcm16(numFrames * 2, 0);

    audio_buffer_t inBuf16{numFrames, {inPcm16.data()}};
    audio_buffer_t outBuf16{numFrames, {outPcm16.data()}};

    for (int i = 0; i < 50; ++i) {
        res = (*fxHandle)->process(fxHandle, &inBuf16, &outBuf16);
    }
    std::cout << "Processed PCM 16-bit. Output PCM 16 Peak: " << outPcm16[0] << "\n";

    // 9. Command: DISABLE & Release
    replySize = sizeof(int32_t);
    res = (*fxHandle)->command(fxHandle, EFFECT_CMD_DISABLE, 0, nullptr, &replySize, &replyStatus);
    std::cout << "CMD_DISABLE res: " << res << ", status: " << replyStatus << "\n";

    res = aeli->release_effect(fxHandle);
    std::cout << "AELI release_effect res: " << res << "\n";

    dlclose(handle);
    std::cout << "========== vstfx_sim completed SUCCESSFULLY! ==========\n";
    return 0;
}
