# VST-Player → TJ Audio Engine System Audit Report

**Target Device:** Redmi Note 10S (`rosemary`)  
**Target OS:** LineageOS / Android 14+ (API 34/35)  
**Root Status:** Non-rooted  
**Engine Language:** Kotlin + C++17 (NDK) via Oboe High-Performance Audio  

---

## 1. Existing Architecture Overview

VST-Player is a high-performance Android audio application featuring a dual-mode audio engine:
1. **Standalone File Player & DSP Engine:** Decodes local audio files (MP3, WAV, AAC, FLAC) into PCM Float buffers and processes them in real-time using a custom C++17 lock-free DSP rack.
2. **System Audio Capture Mode:** Uses Android 10+ `AudioPlaybackCaptureConfiguration` + `MediaProjection` to capture device audio streams (Spotify, YouTube, Games) and routes them through the C++ DSP rack in real-time.

---

## 2. Working Features Verified

- **10-Band ISO Graphic Equalizer:** Peak/Shelf biquad filters tuned to 31Hz, 62Hz, 125Hz, 250Hz, 500Hz, 1kHz, 2kHz, 4kHz, 8kHz, and 16kHz with $[-15\text{ dB}, +15\text{ dB}]$ range.
- **Dynamic Range Compressor:** Attack/Release envelope follower, soft knee, threshold, ratio, makeup gain, and parallel wet/dry mix.
- **Digital Stereo Delay:** Fractional linear interpolation delay line ($10\text{ ms} \dots 1000\text{ ms}$), feedback control, and wet mix.
- **Lush Freeverb Reverb:** 8 parallel Schroeder-Moorer comb filters + 4 allpass filters per channel.
- **Brickwall Peak Limiter:** $1.5\text{ ms}$ look-ahead buffer, 4x cubic Hermite oversampling for True Peak inter-sample peak enforcement, and instantaneous attack.
- **Processed DSP File Caching:** MD5 hash key caching system (`AudioDspCacheManager.kt`) preventing re-processing of previously decoded songs.
- **App Personal Folder Storage:** Dedicated export directory (`VSTPlayer_Processed`) for saving DSP-baked 16-bit WAV files.
- **Presets System:** Built-in presets ("Flat", "Bass Boost", "Vocal Clarity", "Loudness & Punch") plus user custom JSON preset saving and loading.
- **Audio Output Routing:** Explicit Android `AudioDeviceInfo` selection via Oboe `setDeviceId()`.

---

## 3. Audited Findings & Issues Matrix

| ID | Module | Finding / Issue | Severity | Classification & Recommended Fix |
|---|---|---|---|---|
| **AUD-01** | `AudioEngine.cpp` | Real-time audio callback safety: Ensure zero `malloc`, locks, or file I/O in `onAudioReady()`. | **Critical** | Fixed: All buffers pre-allocated; parameters synced via `std::atomic<float>` lock-free block. |
| **AUD-02** | `DryOutputMuter.kt` | Dry Output Bleed on OEM ROMs (ColorOS/MIUI/LineageOS). | **High** | Multi-stage mute stack using `DynamicsProcessing` PreEQ/MBC/Limiter $-96\text{ dB}$ gain reduction on active audio session IDs. |
| **AUD-03** | `AudioStreamDecoder.kt` | Real-time streaming buffer pacing during packet decoding. | **High** | Fixed: Paced feeder loop with real-time clock monitoring to prevent ring buffer overruns and underruns. |
| **AUD-04** | `AudioSessionReceiver.kt` | Unvalidated broadcast intent inputs for audio session IDs. | **Medium** | Added strict session ID validation (`sessionId > 0 && sessionId != ERROR_BAD_VALUE`) and caller package checks. |
| **AUD-05** | `SystemAudioService.kt` | MediaProjection lifecycle handling on orientation / background state change. | **Medium** | Handled foreground service type `mediaProjection` with notification channel and clean `stopSelf()` teardown. |

---

## 4. Hardware & System Audio Limitations

1. **Android Playback Capture Policy:**
   - Android restricts `AudioPlaybackCapture` to apps with `USAGE_MEDIA`, `USAGE_GAME`, or `USAGE_UNKNOWN`.
   - Protected content (DRM, Voice Calls, Apps specifying `ALLOW_CAPTURE_BY_NONE`) cannot be captured by unrooted user apps.
2. **Audio Focus & Session Management:**
   - `AudioSessionReceiver` receives broadcasts for session creation from participating apps (e.g. Spotify, Poweramp).
3. **Future System Integration Path:**
   - To achieve universal system-wide DSP without MediaProjection consent or capture policy limits, a custom LineageOS ROM build with AudioFlinger HAL library integration (`libvstfx.so`) is required.
