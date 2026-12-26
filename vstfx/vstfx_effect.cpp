#include <android/log.h>
#include <cerrno>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <algorithm>

#include "hardware/audio_effect.h"
#include "dsp_core/DspChain.h"
#include "dsp_core/ParamBlock.h"

#define LOG_TAG "VSTFX"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// Shared static ParamBlock across all effect instances
static dsp_core::ParamBlock gSharedParamBlock;

// Unique UUIDs for VSTFX Effect
// Type UUID: c2e5d5f0-94bd-4763-9cac-4e234d06839e (Global Insert / Post Processing)
// Impl UUID: e4a1b2c3-8f90-4a5e-b123-9876543210ab (Random v4 UUID)
static const effect_uuid_t VSTFX_TYPE_UUID = {
    0xc2e5d5f0, 0x94bd, 0x4763, 0x9cac, {0x4e, 0x23, 0x4d, 0x06, 0x83, 0x9e}
};

static const effect_uuid_t VSTFX_IMPL_UUID = {
    0xe4a1b2c3, 0x8f90, 0x4a5e, 0xb123, {0x98, 0x76, 0x54, 0x32, 0x10, 0xab}
};

static const effect_descriptor_t VSTFX_DESCRIPTOR = {
    VSTFX_TYPE_UUID,
    VSTFX_IMPL_UUID,
    0x00020000, // API version 2.0
    EFFECT_FLAG_TYPE_INSERT | EFFECT_FLAG_INSERT_LAST,
    10, // 10% CPU load
    1,  // 1 MB memory
    "VST Player Master DSP Effect",
    "VST Player Team"
};

struct VstFxContext {
    struct effect_interface_s* itfe;
    dsp_core::DspChain chain;
    effect_config_t config;
    bool enabled;
    int32_t sessionId;

    VstFxContext() : itfe(nullptr), enabled(false), sessionId(0) {
        std::memset(&config, 0, sizeof(effect_config_t));
    }
};

bool isUuidEqual(const effect_uuid_t* a, const effect_uuid_t* b) {
    if (a == nullptr || b == nullptr) return false;
    return (a->timeLow == b->timeLow &&
            a->timeMid == b->timeMid &&
            a->timeMaxAndVersion == b->timeMaxAndVersion &&
            a->clockSeq == b->clockSeq &&
            std::memcmp(a->node, b->node, 6) == 0);
}

void syncContextParams(VstFxContext* ctx) {
    ctx->chain.params().masterBypass.store(gSharedParamBlock.masterBypass.load());
    ctx->chain.params().inputGainDb.store(gSharedParamBlock.inputGainDb.load());
    ctx->chain.params().outputGainDb.store(gSharedParamBlock.outputGainDb.load());

    ctx->chain.params().eqEnabled.store(gSharedParamBlock.eqEnabled.load());
    ctx->chain.params().eqLowGainDb.store(gSharedParamBlock.eqLowGainDb.load());
    ctx->chain.params().eqMidGainDb.store(gSharedParamBlock.eqMidGainDb.load());
    ctx->chain.params().eqHighGainDb.store(gSharedParamBlock.eqHighGainDb.load());

    ctx->chain.params().compEnabled.store(gSharedParamBlock.compEnabled.load());
    ctx->chain.params().compThresholdDb.store(gSharedParamBlock.compThresholdDb.load());
    ctx->chain.params().compRatio.store(gSharedParamBlock.compRatio.load());
    ctx->chain.params().compAttackMs.store(gSharedParamBlock.compAttackMs.load());
    ctx->chain.params().compReleaseMs.store(gSharedParamBlock.compReleaseMs.load());
    ctx->chain.params().compMakeupDb.store(gSharedParamBlock.compMakeupDb.load());

    ctx->chain.params().limiterEnabled.store(gSharedParamBlock.limiterEnabled.load());
    ctx->chain.params().limiterCeilingDb.store(gSharedParamBlock.limiterCeilingDb.load());
    ctx->chain.params().limiterThresholdDb.store(gSharedParamBlock.limiterThresholdDb.load());
    ctx->chain.params().limiterReleaseMs.store(gSharedParamBlock.limiterReleaseMs.load());
}

int32_t vstfx_process(effect_handle_t self, audio_buffer_t* inBuffer, audio_buffer_t* outBuffer) {
    if (self == nullptr || inBuffer == nullptr || outBuffer == nullptr) return -EINVAL;

    auto* ctx = reinterpret_cast<VstFxContext*>(self);
    size_t frameCount = inBuffer->frameCount;
    if (frameCount == 0) return 0;

    uint8_t format = ctx->config.inputCfg.format;
    uint8_t accessMode = ctx->config.outputCfg.accessMode;

    if (!ctx->enabled) {
        if (inBuffer->raw != outBuffer->raw) {
            if (accessMode == EFFECT_BUFFER_ACCESS_WRITE) {
                size_t byteCount = frameCount * 2 * ((format == AUDIO_FORMAT_PCM_FLOAT) ? sizeof(float) : sizeof(int16_t));
                std::memcpy(outBuffer->raw, inBuffer->raw, byteCount);
            } else if (accessMode == EFFECT_BUFFER_ACCESS_ACCUMULATE) {
                if (format == AUDIO_FORMAT_PCM_FLOAT) {
                    for (size_t i = 0; i < frameCount * 2; ++i) {
                        outBuffer->f32[i] += inBuffer->f32[i];
                    }
                } else {
                    for (size_t i = 0; i < frameCount * 2; ++i) {
                        int32_t acc = static_cast<int32_t>(outBuffer->s16[i]) + inBuffer->s16[i];
                        outBuffer->s16[i] = static_cast<int16_t>(std::clamp(acc, -32768, 32767));
                    }
                }
            }
        }
        return 0;
    }

    // Sync parameters lock-free
    syncContextParams(ctx);

    // Scratch float buffer on stack for up to 1024 frames stereo
    float scratch[2048];
    size_t processFrames = std::min(frameCount, static_cast<size_t>(1024));

    if (format == AUDIO_FORMAT_PCM_FLOAT) {
        std::memcpy(scratch, inBuffer->f32, processFrames * 2 * sizeof(float));
    } else { // PCM 16-bit
        for (size_t i = 0; i < processFrames * 2; ++i) {
            scratch[i] = inBuffer->s16[i] / 32768.0f;
        }
    }

    // Process through standalone C++17 dsp_core
    ctx->chain.process(scratch, static_cast<int>(processFrames));

    if (format == AUDIO_FORMAT_PCM_FLOAT) {
        if (accessMode == EFFECT_BUFFER_ACCESS_WRITE) {
            std::memcpy(outBuffer->f32, scratch, processFrames * 2 * sizeof(float));
        } else {
            for (size_t i = 0; i < processFrames * 2; ++i) {
                outBuffer->f32[i] += scratch[i];
            }
        }
    } else { // PCM 16-bit
        if (accessMode == EFFECT_BUFFER_ACCESS_WRITE) {
            for (size_t i = 0; i < processFrames * 2; ++i) {
                float s = std::clamp(scratch[i], -1.0f, 1.0f);
                outBuffer->s16[i] = static_cast<int16_t>(s * 32767.0f);
            }
        } else {
            for (size_t i = 0; i < processFrames * 2; ++i) {
                float s = std::clamp(scratch[i], -1.0f, 1.0f);
                int16_t val = static_cast<int16_t>(s * 32767.0f);
                int32_t acc = static_cast<int32_t>(outBuffer->s16[i]) + val;
                outBuffer->s16[i] = static_cast<int16_t>(std::clamp(acc, -32768, 32767));
            }
        }
    }

    return 0;
}

int32_t vstfx_command(effect_handle_t self, uint32_t cmdCode, uint32_t cmdSize, void* pCmdData, uint32_t* replySize, void* pReplyData) {
    if (self == nullptr) return -EINVAL;

    auto* ctx = reinterpret_cast<VstFxContext*>(self);

    switch (cmdCode) {
        case EFFECT_CMD_INIT: {
            ctx->chain.reset();
            if (replySize && pReplyData && *replySize >= sizeof(int32_t)) {
                *reinterpret_cast<int32_t*>(pReplyData) = 0;
                *replySize = sizeof(int32_t);
            }
            LOGI("[VSTFX_CMD] INIT executed successfully for Session %d", ctx->sessionId);
            return 0;
        }
        case EFFECT_CMD_SET_CONFIG: {
            if (cmdSize < sizeof(effect_config_t) || pCmdData == nullptr) return -EINVAL;
            auto* cfg = reinterpret_cast<effect_config_t*>(pCmdData);
            ctx->config = *cfg;

            uint32_t sr = cfg->inputCfg.samplingRate;
            if (sr == 0) sr = 48000;
            ctx->chain.prepare(static_cast<float>(sr), 1024, 2);

            if (replySize && pReplyData && *replySize >= sizeof(int32_t)) {
                *reinterpret_cast<int32_t*>(pReplyData) = 0;
                *replySize = sizeof(int32_t);
            }
            LOGI("[VSTFX_CMD] SET_CONFIG executed: SampleRate=%u Hz, Format=%u, AccessMode=%u",
                 sr, cfg->inputCfg.format, cfg->outputCfg.accessMode);
            return 0;
        }
        case EFFECT_CMD_GET_CONFIG: {
            if (replySize == nullptr || pReplyData == nullptr || *replySize < sizeof(effect_config_t)) return -EINVAL;
            std::memcpy(pReplyData, &ctx->config, sizeof(effect_config_t));
            *replySize = sizeof(effect_config_t);
            LOGI("[VSTFX_CMD] GET_CONFIG executed");
            return 0;
        }
        case EFFECT_CMD_RESET: {
            ctx->chain.reset();
            LOGI("[VSTFX_CMD] RESET executed");
            return 0;
        }
        case EFFECT_CMD_ENABLE: {
            ctx->enabled = true;
            if (replySize && pReplyData && *replySize >= sizeof(int32_t)) {
                *reinterpret_cast<int32_t*>(pReplyData) = 0;
                *replySize = sizeof(int32_t);
            }
            LOGI("[VSTFX_CMD] ENABLE executed for Session %d", ctx->sessionId);
            return 0;
        }
        case EFFECT_CMD_DISABLE: {
            ctx->enabled = false;
            if (replySize && pReplyData && *replySize >= sizeof(int32_t)) {
                *reinterpret_cast<int32_t*>(pReplyData) = 0;
                *replySize = sizeof(int32_t);
            }
            LOGI("[VSTFX_CMD] DISABLE executed for Session %d", ctx->sessionId);
            return 0;
        }
        case EFFECT_CMD_SET_PARAM: {
            if (cmdSize < sizeof(int32_t) + sizeof(float) || pCmdData == nullptr) return -EINVAL;
            auto* paramData = reinterpret_cast<int32_t*>(pCmdData);
            int32_t paramId = paramData[0];
            float paramVal = *reinterpret_cast<float*>(&paramData[1]);

            switch (paramId) {
                case 1: gSharedParamBlock.eqLowGainDb.store(paramVal); break;
                case 2: gSharedParamBlock.eqMidGainDb.store(paramVal); break;
                case 3: gSharedParamBlock.eqHighGainDb.store(paramVal); break;
                case 4: gSharedParamBlock.compThresholdDb.store(paramVal); break;
                case 5: gSharedParamBlock.compRatio.store(paramVal); break;
                case 6: gSharedParamBlock.limiterCeilingDb.store(paramVal); break;
                case 99: // Diagnostic "-6 dB test mode"
                    gSharedParamBlock.outputGainDb.store(-6.0f);
                    LOGI("[VSTFX_DIAGNOSTIC] '-6 dB test mode' activated!");
                    break;
                default:
                    LOGE("[VSTFX_CMD] SET_PARAM unknown param ID: %d", paramId);
                    return -EINVAL;
            }

            if (replySize && pReplyData && *replySize >= sizeof(int32_t)) {
                *reinterpret_cast<int32_t*>(pReplyData) = 0;
                *replySize = sizeof(int32_t);
            }
            LOGI("[VSTFX_CMD] SET_PARAM ParamId: %d -> Value: %.2f", paramId, paramVal);
            return 0;
        }
        case EFFECT_CMD_GET_PARAM: {
            if (cmdSize < sizeof(int32_t) || pCmdData == nullptr || replySize == nullptr || pReplyData == nullptr) return -EINVAL;
            int32_t paramId = *reinterpret_cast<int32_t*>(pCmdData);
            float val = 0.0f;

            switch (paramId) {
                case 1: val = gSharedParamBlock.eqLowGainDb.load(); break;
                case 2: val = gSharedParamBlock.eqMidGainDb.load(); break;
                case 3: val = gSharedParamBlock.eqHighGainDb.load(); break;
                case 4: val = gSharedParamBlock.compThresholdDb.load(); break;
                case 5: val = gSharedParamBlock.compRatio.load(); break;
                case 6: val = gSharedParamBlock.limiterCeilingDb.load(); break;
                case 99: val = gSharedParamBlock.outputGainDb.load(); break;
                default: return -EINVAL;
            }

            *reinterpret_cast<float*>(pReplyData) = val;
            *replySize = sizeof(float);
            LOGI("[VSTFX_CMD] GET_PARAM ParamId: %d -> Value: %.2f", paramId, val);
            return 0;
        }
        case EFFECT_CMD_SET_DEVICE:
        case EFFECT_CMD_SET_VOLUME:
        case EFFECT_CMD_SET_AUDIO_MODE: {
            if (replySize && pReplyData && *replySize >= sizeof(int32_t)) {
                *reinterpret_cast<int32_t*>(pReplyData) = 0;
                *replySize = sizeof(int32_t);
            }
            return 0;
        }
        default:
            LOGE("[VSTFX_CMD] Unknown command code: %u", cmdCode);
            return -EINVAL;
    }
}

int32_t vstfx_get_descriptor(effect_handle_t self, effect_descriptor_t* pDescriptor) {
    if (pDescriptor == nullptr) return -EINVAL;
    *pDescriptor = VSTFX_DESCRIPTOR;
    return 0;
}

struct effect_interface_s gVstFxInterface = {
    vstfx_process,
    vstfx_command,
    vstfx_get_descriptor,
    nullptr
};

} // namespace

// C-export Audio Effect Library Interface (AELI)
extern "C" {

__attribute__((visibility("default")))
int32_t vstfx_create_effect(const effect_uuid_t* uuid, int32_t sessionId, int32_t ioId, effect_handle_t* pHandle) {
    if (uuid == nullptr || pHandle == nullptr) return -EINVAL;

    if (!isUuidEqual(uuid, &VSTFX_DESCRIPTOR.uuid) && !isUuidEqual(uuid, &VSTFX_DESCRIPTOR.type)) {
        LOGE("[AELI_CREATE_FAILED] UUID mismatch");
        return -EINVAL;
    }

    auto* ctx = new (std::nothrow) VstFxContext();
    if (ctx == nullptr) return -ENOMEM;

    ctx->itfe = &gVstFxInterface;
    ctx->sessionId = sessionId;

    *pHandle = reinterpret_cast<effect_handle_t>(ctx);
    LOGI("[AELI_CREATE_SUCCESS] Created VSTFX Effect Instance for Session %d | Handle: %p", sessionId, *pHandle);
    return 0;
}

__attribute__((visibility("default")))
int32_t vstfx_release_effect(effect_handle_t handle) {
    if (handle == nullptr) return -EINVAL;
    auto* ctx = reinterpret_cast<VstFxContext*>(handle);
    LOGI("[AELI_RELEASE_SUCCESS] Released VSTFX Effect Instance for Session %d", ctx->sessionId);
    delete ctx;
    return 0;
}

__attribute__((visibility("default")))
int32_t vstfx_lib_get_descriptor(const effect_uuid_t* uuid, effect_descriptor_t* pDescriptor) {
    if (uuid == nullptr || pDescriptor == nullptr) return -EINVAL;

    if (!isUuidEqual(uuid, &VSTFX_DESCRIPTOR.uuid) && !isUuidEqual(uuid, &VSTFX_DESCRIPTOR.type)) {
        LOGE("[AELI_GET_DESC_FAILED] UUID mismatch");
        return -EINVAL;
    }

    *pDescriptor = VSTFX_DESCRIPTOR;
    LOGI("[AELI_GET_DESC_SUCCESS] Returned VSTFX Effect Descriptor");
    return 0;
}

__attribute__((visibility("default")))
audio_effect_library_t AUDIO_EFFECT_LIBRARY_INFO_SYM = {
    0x23041977, // Tag
    0x00020000, // Version 2.0
    "VST Player Master DSP Library",
    "VST Player Team",
    vstfx_create_effect,
    vstfx_release_effect,
    vstfx_lib_get_descriptor
};

} // extern "C"
