# Custom LineageOS System-Wide Audio DSP Integration Guide

## 1. Executive Overview

This document provides technical design specifications for integrating **TJ Audio Engine** (`libvstfx.so`) directly into a custom LineageOS / Android Open Source Project (AOSP) ROM build for Redmi Note 10S (`rosemary`).

When compiled directly into AOSP/LineageOS, `libvstfx.so` acts as a native **AudioFlinger Sub-Mixer Effect Library**, processing all unencrypted media audio output globally at the Audio HAL layer without requiring `MediaProjection` screen capture consent or runtime capture policy checks.

---

## 2. Audio Processing Architecture & Path Distinctions

Understanding the distinction between Android audio stream categories is critical for custom ROM integration:

| Stream / Path Category | Routing Mechanism | Custom ROM Integration Capability |
|---|---|---|
| **Standard Unencrypted Media** (Spotify, YouTube, Local Files, Games) | AudioFlinger `AUDIO_STREAM_MUSIC` Mixer | ✅ **Full Global Capture & DSP Insert** via `libvstfx.so` in `audio_effects.xml`. |
| **Protected DRM Audio** (Netflix, Widevine L1 Secure Content) | Hardware Secure Memory Path directly to SoC Audio DSP | ⚠️ **Direct Hardware Path Bypasses Software AudioFlinger.** Processing requires modifying vendor HAL drivers. |
| **Telephony / Voice Call Audio** | Cellular Modem CP DSP connected directly to Earpiece / Mic HAL | ❌ **Isolated Hardware Path.** Cellular voice audio does not pass through AudioFlinger media sub-mixers. |

---

## 3. Capabilities Matrix Comparison

| Capability | Standard Android App (Unrooted) | Custom LineageOS ROM Build |
|---|---|---|
| Local Audio File DSP Processing | ✅ Full Support | ✅ Full Support |
| App-specific Audio Session Effects | ✅ Supported (if session ID broadcasted) | ✅ Full Support |
| Media Capture (`AudioPlaybackCapture`) | ⚠️ Restricted by capture policy & consent | ✅ Full Global Capture |
| Unencrypted System Media Processing | ⚠️ Requires MediaProjection consent | ✅ Built-in AudioFlinger Sub-Mixer Insert |
| Hardware Protected DRM / Telephony Audio | ❌ Blocked by Android OS & Secure HAL | ⚠️ Requires SoC Vendor HAL DSP Driver Patching |

---

## 4. AudioFlinger & Audio HAL Integration Architecture

### A. Android Effect Library Descriptor (`AELI` Export)
The shared library `libvstfx.so` exports the standardized Android Effect Library Interface (`AELI` symbol) and C factory methods:
```cpp
extern "C" {
    __attribute__((visibility("default")))
    audio_effect_library_t AELI = {
        .tag = AUDIO_EFFECT_LIBRARY_TAG,
        .version = EFFECT_LIBRARY_API_VERSION,
        .name = "TJ Audio Engine Master DSP Library",
        .implementor = "TJ Audio Team",
        .create_effect = vstfx_create_effect,
        .release_effect = vstfx_release_effect,
        .get_descriptor = vstfx_lib_get_descriptor
    };
}
```

### B. AOSP / LineageOS System Configuration Files

To register `libvstfx.so` in LineageOS, append the effect definition to `/vendor/etc/audio_effects.xml` or `/system/etc/audio_effects.xml`:

```xml
<audio_effects_conf version="2.0" xmlns="http://schemas.android.com/audio/audio_effects_conf/v2_0">
    <libraries>
        <library name="tjaudio_dsp" path="libvstfx.so"/>
    </libraries>
    <effects>
        <effect name="tjaudio_master" library="tjaudio_dsp" uuid="e4a1b2c3-8f90-4a5e-b123-9876543210ab"/>
    </effects>
    <preprocess>
        <!-- Optional pre-processing insert -->
    </preprocess>
    <postprocess>
        <stream type="music">
            <apply effect="tjaudio_master"/>
        </stream>
    </postprocess>
</audio_effects_conf>
```

### C. AOSP Android.bp Build Rule

Add the build module to `device/xiaomi/rosemary/Android.bp`:

```bp
cc_library_shared {
    name: "libvstfx",
    vendor: true,
    srcs: [
        "vstfx_effect.cpp",
        "dsp_core/src/DspChain.cpp",
    ],
    include_dirs: [
        "frameworks/av/include",
        "hardware/libhardware/include",
    ],
    shared_libs: [
        "liblog",
        "libcutils",
        "libutils",
    ],
    cflags: [
        "-O3",
        "-ffast-math",
        "-fvisibility=hidden",
    ],
}
```

---

## 5. Verification & Testing Procedure on Custom ROM

1. **Build ROM Image:** Compile LineageOS `mka bacon` with `libvstfx.so` included in vendor partition.
2. **Verify Registration:** Execute `adb shell dumpsys media.audio_flinger` and confirm `tjaudio_master` is listed under active system effect chains.
3. **Log Verification:** Monitor Logcat for `[VSTFX]` initialization tags.
