<p align="center">
  <img src="app/src/main/res/drawable/ic_launcher_art_1795425771908.jpg" alt="Voice Recorder Icon" width="120" style="border-radius: 24px;" />
</p>

<h1 align="center">Voice-recorder-MP3</h1>

<p align="center">
  <strong>A fast, accessible, studio-grade Android voice recorder built with Kotlin, Jetpack Compose, FFmpeg 6.1.2 + LAME 3.100, and hardware AAC-LC.</strong>
</p>

<p align="center">
  <a href="https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/latest">
    <img src="https://img.shields.io/github/v/release/webapandroid-oss/Voice-recorder-MP3?style=for-the-badge&logo=github&label=Latest%20APK&color=FF3B30" alt="Latest Release" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPLv3-blue?style=for-the-badge&logo=gnu" alt="License: GPL v3" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%E2%80%9336)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin & Jetpack Compose" />
  <img src="https://img.shields.io/badge/Audio%20Engine-FFmpeg%206.1.2%20%2B%20LAME%20%2B%20AAC-007808?style=for-the-badge&logo=ffmpeg&logoColor=white" alt="FFmpeg + LAME + AAC" />
  <img src="https://img.shields.io/badge/Design-Material%203-6750A4?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material Design 3" />
</p>

<p align="center">
  <a href="#download"><strong>Download APK</strong></a> •
  <a href="#features"><strong>Features</strong></a> •
  <a href="#audio-formats--quality"><strong>Formats & Quality</strong></a> •
  <a href="#how-to-use"><strong>How to Use</strong></a> •
  <a href="#limitations"><strong>Limitations</strong></a> •
  <a href="#build-from-source"><strong>Build from Source</strong></a> •
  <a href="#license"><strong>License</strong></a>
</p>

**Voice-recorder-MP3** captures microphone audio and streams it directly to `.m4a` (`AAC-LC`) or `.mp3` (`libmp3lame`) files in real time—with zero temporary WAV files, no post-recording waiting, and full TalkBack accessibility support.

---

## Download

Download the latest signed release APK variant for your device from **[GitHub Releases](https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/latest)**:

- **`voice-recorder-vX.Y.Z-64bit-release.apk`** — Smaller build for modern 64-bit phones, tablets, and Android TVs (`arm64-v8a`, `x86_64`).
- **`voice-recorder-vX.Y.Z-32bit-release.apk`** — Dedicated build for 32-bit Android devices and TVs (`armeabi-v7a`, `x86`).
- Every APK includes 16 KB ELF page-size alignment and a dedicated per-variant in-app update stream (`64bit` or `32bit`) that verifies ABI compatibility, SHA-256 checksums, and signing certificates so 64-bit and 32-bit builds never cross-install.

---

## Features

### Recording & Audio Engine
- **Storage-Aware Format Switching:** Automatically records `.m4a` (`AAC-LC`, `audio/mp4`) on **Internal Storage** for mobile efficiency and rich clarity, and `.mp3` (`LAME 3.100`, `audio/mpeg`) on **SD Card** for universal compatibility with microSD readers and Bluetooth speakers.
- **Concurrent Dual-Microphone Interview Mode:** Automatically unlocked on phones and tablets with 2+ built-in microphones (**⋮ More Options** or **Settings → Mode Settings**). Captures primary and secondary microphones simultaneously on dedicated urgent-audio threads with DC-offset removal, smooth RMS inter-mic auto-leveling, vocal presence clarity, and automatic single-mic fallback if a device HAL silences a secondary stream.
- **Real-Time Studio Audio Processing:** Includes **Noise Reduction** (adaptive envelope tracking + hangover timer) and **Noise Cancelling** (sample-rate-calibrated high-pass rumble/hum filter and echo suppression), both configurable live in **Settings → Audio Preferences**.
- **TalkBack Speech & Sound Shield:** **Speak TalkBack sound while recording** (enabled by default in **Settings → Record with TalkBack Speech**) detects both accessibility speech and TalkBack sound-feedback earcons, pauses recording instantly, and uses a 300 ms PCM lookahead rollback buffer so screen-reader audio never leaks into your saved track.
- **Background Foreground Service:** Keeps recording reliably when your screen locks or while switching apps, with notification controls for **Pause / Resume** and **Save**.
- **Live Waveform & Tabular Meter:** Displays a 56-bar real-time waveform, 28-segment dBFS VU meter, `MM:SS.d` timer, active filename, and live encoded file size.

### Organization, Playback, Android TV & Accessibility
- **Direct Storage Saving, SD Card & Android TV USB Drive Support:** Saves directly to `Music/Voice Recorder` on Internal Storage, SD Cards, or Android TV USB flash drives without intermediate cache files. Prompts once when external media is connected and automatically falls back to Internal Storage upon removal.
- **Android TV D-Pad & Media Remote Control:** Features Leanback home banner, overscan-aware TV layout (`layout-television`), auto-selecting top **Record / Recordings** tabs on D-pad focus, instant **Pause** auto-focus on recording start, direct **Header ↔ More Options** navigation, and media key / Left-Right `-10s` / `+10s` library playback control.
- **Accessible Controls & Material 3 Themes:** Simplified transport buttons (**Record**, **Pause**, **Resume**, **Save**, **Discard**), semantic headings across every Settings section, and switchable **Dark Theme** / **Light Theme**.
- **Recordings Library & Converter:** Search by name, sort by **Newest**, **Oldest**, **Longest**, or **Largest**, rename while preserving `.m4a` / `.mp3` extensions, share, export external files to Internal Storage, or convert external audio files to MP3.
- **Inline Audio Player:** Play `.m4a` and `.mp3` recordings directly inside library cards with a seek slider, `-10s` / `+10s` skip buttons, and playback speed control (`0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`).
- **Adaptive Phone, Tablet & TV UI:** Bottom navigation on compact phones, side-by-side split view on non-TV tablets (`>= 840dp`), and top-tabbed D-pad layout on Android TVs.
- **Per-Variant In-App Release Updater:** Checks `64bit` or `32bit` release feeds automatically or on demand and renders release notes as clean, screen-reader-friendly plain text.

---

## Audio Formats & Quality

Configure **Bitrate**, **Sample Rate**, and **Channels** before recording from **⋮ More Options → Settings → Quality Settings**:

| Setting | Available Options | Default |
| :--- | :--- | :--- |
| **Bitrate** | `48`, `64`, `96`, `128`, `160`, `192`, `256`, `320 kbps` | `192 kbps` |
| **Sample Rate** | `8`, `16`, `22.05`, `32`, `44.1`, `48 kHz` | `44.1 kHz` |
| **Channels** | `Mono`, `Stereo` | `Mono` |
| **Output Format** | `.m4a` (Internal Storage) / `.mp3` (SD Card or USB Drive) | Automatic by storage |

### Bitrate Guide

| Preset | Bitrate | Approx. Size | Best For |
| :--- | :--- | :--- | :--- |
| **Ultra Compact** | `48 kbps` | ~0.36 MB/min | Extended speech notes with minimal footprint |
| **Clear Voice** | `64 kbps` | ~0.48 MB/min | Quick voice memos and reminders |
| **Compact Voice** | `96 kbps` | ~0.72 MB/min | Lectures and classroom notes |
| **Standard Quality** | `128 kbps` | ~0.96 MB/min | Everyday recordings and meetings |
| **Crisp Audio** | `160 kbps` | ~1.20 MB/min | Detailed speech clarity |
| **High Fidelity** | `192 kbps` | ~1.44 MB/min | Balanced interviews, podcasts, and voice |
| **Studio Balanced** | `256 kbps` | ~1.92 MB/min | High-clarity vocal and acoustic capture |
| **Studio Master** | `320 kbps` | ~2.40 MB/min | Maximum studio fidelity |

---

## How to Use

### Record & Save
1. Open the **Record** tab and optionally enter a custom **Title** (otherwise files auto-name as `Recording_dd_MM_yyyy_HH_mm_ss.m4a` or `.mp3`).
2. Tap **⋮ More Options → Settings** to adjust **Theme**, **Quality Settings**, **Storage Location**, **Noise Reduction / Cancelling**, **TalkBack Speech Pause**, or **Mode Settings** (on multi-mic phones).
3. Tap **Record** (grant Microphone and Notification permissions if asked).
4. During capture, tap **Pause** / **Resume**, **Discard** (prompts for recordings >= 3s), or **Save** (or tap **Save** in the notification shade).

### Listen & Manage Recordings
1. Open the **Recordings** tab (or right pane on tablets) and filter by search or **Newest / Oldest / Longest / Largest**.
2. Tap **Play** (or press **OK** / **Play** on a TV remote) on any card to use the inline seek bar, `-10s` / `+10s` skip controls (or **Left / Right** on TV), and `0.75x–2.0x` playback speed selector.
3. Tap **⋮** on any card to **Rename**, **Share**, **Save** (copy SD card or USB drive files to Internal `Music/Voice Recorder`), or **Delete**.

### Android TV Remote Controls
- **Top Tabs:** Press **Left / Right** between **Record** and **Recordings** to switch tabs immediately; press **Down** on **Record** to focus the **Record** button, or **Down** on **Recordings** to enter your library.
- **Recording Flow:** Press **OK** on **Record** to start capture (**Pause** is auto-focused in the same spot), press **OK** to switch between **Pause / Resume**, press **Right** to focus **Save**, or **Left** from **Record / Discard** to reach the **Voice Recorder** header (**Right** from header opens **More Options**).

---

## Limitations

- **Audio Converter Supported Inputs:** The native `libffmpeg.so` engine decodes **MP3, AAC/M4A, WAV, and raw PCM** (`pcm_s16le`, `pcm_s24le`, `pcm_s32le`, `pcm_f32le`, `pcm_u8`). Container formats such as `.ogg`, `.flac`, or `.opus` are not bundled to keep APK size minimal.
- **Dual-Microphone Hardware Variance:** Android OEM HAL drivers vary; some devices allow only one active hardware `AudioRecord` capture session or route both inputs similarly. On devices with 1 built-in mic, Interview Mode is hidden; on multi-mic devices, the app automatically falls back to `MIC + CAMCORDER` or stereo/single capture if dual concurrent `AudioRecord` streams are blocked by firmware.
- **Quality & Mode Changes While Idle:** Bitrate, sample rate, channel mode, microphone mode, and storage location are locked while recording or paused. Stop or discard the active session first.
- **Android 7.0–9 Permissions & SD Cards:** Saving directly to `Music/Voice Recorder` on API 24–28 requires Storage permission, and SD card writing may prompt once for folder access via the system document picker. Removing an SD card while SD card storage is selected switches storage automatically back to Internal Storage.
- **Battery Optimization & Update Permissions:** Disable aggressive OEM battery restrictions for long background sessions. Installing in-app APK updates requires **"Install unknown apps"** permission and matching release signing keys.

---

## Build from Source

### Prerequisites
- **JDK 21** and **Android SDK** (compile/target API 36, minSdk 24)
- Prebuilt `libffmpeg.so` binaries are bundled under `app/src/main/jniLibs/`

### Build Commands
```bash
git clone https://github.com/webapandroid-oss/Voice-recorder-MP3.git
cd Voice-recorder-MP3
gradle assembleDebug
```

Run local JVM & Robolectric unit tests:
```bash
gradle :app:testDebugUnitTest
```

Rebuild native `libffmpeg.so` (`FFmpeg 6.1.2` + `LAME 3.100` + `AAC`) across `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86` using Android NDK:
```bash
bash app/src/main/cpp/build_libffmpeg.sh
```

---

## License

Copyright © 2026 **webapandroid-oss**

Licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE) for full terms.

- Derivative works and redistributions must preserve copyright/license notices and be released under **GPL-3.0**.
- The native audio engine (`libffmpeg.so`) compiles **FFmpeg 6.1.2** and **LAME 3.100** via `app/src/main/cpp/build_libffmpeg.sh`.
