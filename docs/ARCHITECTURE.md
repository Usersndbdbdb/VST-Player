# TJ Audio Engine — System Architecture & Component Design

## 1. High-Level Architecture Diagram

```mermaid
graph TD
    subgraph UI ["Kotlin Android Application Layer"]
        A[MainActivity - Material 3 Compose]
        B[EqEffectsScreen / DynamicsScreen / FilePlayerScreen]
        C[SettingsWindowContent / ModalBottomSheet]
        D[PresetManager - JSON / SharedPrefs]
        E[AudioDspCacheManager - MD5 Disk Cache]
        F[VstAppFolderManager - Personal Export Dir]
    end

    subgraph Service ["Android Services & Session Layer"]
        G[SystemAudioService - Foreground Service]
        H[MediaProjection + AudioPlaybackCapture]
        I[AudioSessionReceiver - Session Broadcasts]
        J[DryOutputMuter - Session AudioFX Mute Stack]
    end

    subgraph JNI ["JNI Bridge Layer"]
        K[NativeBridge.cpp - C++ JNI Calls]
        L[AudioEngineManager.kt]
    end

    subgraph Native ["Native C++17 DSP Layer (Oboe & dsp_core)"]
        M[AudioEngine.cpp - Oboe Callback]
        N[DspChain.cpp - Real-Time Processing Rack]
        O[TenBandEq.h - 10-Band Biquad Filters]
        P[CompressorEffect.h - Envelope Follower & Soft Knee]
        Q[DelayEffect.h - Fractional Linear Delay]
        R[ReverbEffect.h - Freeverb Comb/Allpass Filters]
        S[LimiterEffect.h - 1.5ms Look-Ahead & 4x True Peak]
    end

    A --> B
    A --> C
    B --> D
    B --> E
    B --> F
    A --> G
    G --> H
    I --> J
    B --> L
    L --> K
    K --> M
    M --> N
    N --> O
    N --> P
    N --> Q
    N --> R
    N --> S
```

---

## 2. Real-Time Thread Safety & Memory Model

- **Audio Thread Execution:** `AudioEngine::onAudioReady()` runs on Oboe's high-priority audio callback thread.
- **Lock-Free Communication:**
  - Parameters are passed via lock-free atomic floats (`std::atomic<float>`).
  - No `malloc()`, `new`, or heap allocations inside `onAudioReady()`.
  - All effect buffers (delay lines, comb filters, look-ahead buffers, ring buffers) are pre-allocated during `prepare()`.

---

## 3. Modular Audio Processing Order

$$\text{Input PCM} \longrightarrow \text{10-Band EQ} \longrightarrow \text{Compressor} \longrightarrow \text{Digital Delay} \longrightarrow \text{Spatial Processor} \longrightarrow \text{Reverb} \longrightarrow \text{Output Gain} \longrightarrow \text{Limiter} \longrightarrow \text{Speaker / Headphone}$$

---

## 4. Audio Processing Paths

### Path A: Internal Music Player
- **Source:** Local files (MP3, WAV, AAC, FLAC) decoded via `AudioFileDecoder` / `WavDecoder`.
- **Cache Check:** `AudioDspCacheManager` checks for MD5 hash hit (`<Uri>_<FileSize>_<DSP_Params>`).
- **Processing:** Pre-decoded or cached PCM Float buffer loaded into native core (`loadAudioBuffer`).
- **Output:** Oboe low-latency stream.

### Path B: External System Audio Capture
- **Source:** Apps allowing capture (`USAGE_MEDIA`, `USAGE_GAME`).
- **Capture:** `MediaProjection` consent $\rightarrow$ `AudioPlaybackCaptureConfiguration` $\rightarrow$ `AudioRecord` $48\text{ kHz}$ Stereo.
- **Muting Raw Output:** `DryOutputMuter` applies $-96\text{ dB}$ gain reduction via `DynamicsProcessing` on Spotify's audio session ID to eliminate dry audio bleed.
- **Processing:** Streamed into `mLiveRingBuffer` and processed through C++ `DspChain`.
- **Output:** Oboe low-latency stream.
