# Changelog

All notable changes to Voice Recorder will be documented in this file.

## [2.0.3] - 2026-12-13 (Version Code 17)

### Fixed
- **TalkBack & Google TTS Release Notes Viewer Fix:** Upgraded `MarkdownViewer` to split continuous or unpunctuated release notes into structured headings, bullet items, and readable sentences with proper newlines and terminal punctuation (periods and dari) rendered as individual accessible text blocks, eliminating long Google TTS buffering pauses while improving visual readability.
- **Structured Atom Feed Fallback Formatting:** Preserved headings and list item boundaries when converting HTML release notes from fallback feeds.

## [2.0.2] - 2026-12-12 (Version Code 16)

### Added
- **ABI-Split Release APKs (`64bit` & `32bit`) with Isolated Update Streams:** Split release packaging into smaller **64-bit** (`arm64-v8a` + `x86_64`) and **32-bit** (`armeabi-v7a` + `x86`) APKs with dedicated `update-manifest-64bit.json` and `update-manifest-32bit.json` feeds and strict variant verification inside the APK updater so devices always receive updates matching their installed variant.
- **Android TV Support & Remote D-Pad Navigation:** Added Android TV Leanback launcher & banner support (`tv_banner.xml`), `res/layout-television/tv_recording_layout.xml`, crisp focus highlights across all screens, auto-selecting top **Record / Recordings** tabs on D-pad focus, instant `Down → Record → Pause (auto-focused) → Resume → Right → Save → Up → Header → Right → More Options` remote navigation, and hardware media key / Left-Right `-10s`/`+10s` playback control.
- **Android TV USB Flash Drive Support:** Added USB pen drive detection, TV-specific **USB Drive** labels & prompts, direct directory fallback on Android TV ROMs, and automatic `.mp3` recording on connected USB drives (`.m4a` on Internal Storage).

## [2.0.1] - 2026-12-10 (Version Code 15)

### Improved
- **Concurrent Dual-Microphone Interview Mode:** Upgraded Interview Mode to capture both built-in microphones in parallel on dedicated urgent-audio reader threads with smart front/back mic pairing, DC-offset removal, automatic inter-mic gain leveling, and automatic HAL silence fallback.
- **Plain-Text Update Release Notes:** Simplified the Update screen changelog viewer to display release notes in clean single-text formatting using natural newlines, commas, and dashes without Markdown hash symbols or divider lines.
- **FFmpeg 6.1.2 Engine & Build Optimization:** Updated the FFmpeg 6.1.2 native build configuration with AAC/M4A encoding and muxing alongside optimized LAME MP3 support.

### Added
- **Storage-Aware Auto Audio Format Selection:** Automatically records directly in `.m4a` (AAC-LC) when saving to Internal Storage for richer mobile playback, and automatically switches to `.mp3` when saving to an SD Card for reliable playback on Bluetooth speakers and external hardware players.

## [2.0] - 2026-12-01 (Version Code 14)

### Changed
- **Accessible Recording Transport Labels:** Simplified primary transport button names and removed verbose `contentDescription` overrides so buttons cleanly announce and display **Record**, **Pause**, **Resume**, and **Save** instead of `"Start MP3 recording"`, `"Pause recording"`, `"Resume recording"`, or `"Save MP3"`.
- **TalkBack Heading Semantics Across Settings Sections:** Applied merged heading semantics (`semantics(mergeDescendants = true) { heading() }`) directly onto every Settings section header (**Appearance**, **Recording**, **Audio Preferences**, **Record with TalkBack Speech**, **Mode Settings**, **Other Options**) and Quality Settings subsections for seamless TalkBack heading navigation.

## [1.0.9] - 2026-12-01 (Version Code 13)

### Changed
- **Redesigned Settings Screen:** Reorganized Settings into clear, accessible Material Design 3 sections with TalkBack-navigable headings: **Appearance** (**Theme**), **Recording** (**Quality Settings**, **Storage Location**), **Audio Preferences** (**Noise Reduction**, **Noise Cancelling**), **Record with TalkBack Speech** (**Speak TalkBack sound while recording**), **Mode Settings** (**Mode** dropdown on multi-mic devices), and **Other Options** (**View Source Code on GitHub**).

### Improved
- **Zero-Leak TalkBack Speech & Sound Feedback Shield:** Expanded TalkBack audio classification to catch `SoundPool` earcons and TTS streams across additional `AudioAttributes` usages, upgraded pre-encode rollback lookahead to 300 ms with continuous 25 ms urgent-audio safety polling, synchronized resume debouncing (260 ms) to bridge TTS phrase gaps and speaker tails, and prevented trailing TalkBack leakage when stopping a paused recording.

## [1.0.8.1] - 2026-11-30 (Version Code 12)

### Improved
- **Zero-Leakage TalkBack Speech & Sound Feedback Auto-Pause:** Upgraded **Speak TalkBack sound while recording** to monitor both `USAGE_ASSISTANCE_ACCESSIBILITY` and TalkBack `USAGE_ASSISTANCE_SONIFICATION` sound effects on a dedicated urgent-audio thread, backed by a 140 ms pre-encode lookahead rollback buffer and post-resume guard so TalkBack earcons and speech onset never leak into recordings.
- **Instant Auto-Pause & Auto-Resume:** Reduced TalkBack resume debounce to 110 ms with active playback safety re-checks so recording pauses and resumes in the blink of an eye.

## [1.0.8] - 2026-11-30 (Version Code 11)

### Fixed
- **SD Card Prompt Shown Once Per Insertion:** Persisted the prompted SD card identifier so `"Save recordings to SD cards?"` appears once when an SD card is inserted and does not repeat on every app launch unless the SD card is removed and re-inserted.
- **Automatic Fallback to Internal Storage on SD Card Removal:** Automatically switches **Storage Location** back to **Internal Storage** (including in **Settings**) whenever the SD card is removed or unmounted.
- **Interview Mode Noise Cancelling & Noise Reduction Optimization:** Bypassed harsh VoIP hardware echo cancellation/suppression during **Interview Mode**, upgraded PCM processing to per-channel envelope tracking with speech hangover and sample-rate-calibrated high-pass + vocal clarity filtering, and balanced dual-mic mono mixing so interview voices sound clear and natural without watery noise distortion.

## [1.0.7] - 2026-11-29 (Version Code 10)

### Added
- **Expanded MP3 Quality Options:** Added new bitrates (`48 kbps`, `64 kbps`, `160 kbps`, `256 kbps`) and new sample rates (`8 kHz`, `16 kHz`, `32 kHz`) inside **Settings → Quality Settings**.
- **Conditional Interview Mode (Dual Built-in Microphones):** Automatically checks whether the device has multiple built-in microphones; when 2 or more built-in mics are detected, reveals a **Mode** dropdown menu in **Settings** (defaulting to **Standard (Single Microphone)**) and an **Interview Mode** radio button in **More Options** to capture audio using multiple built-in microphones simultaneously. Hidden on single-microphone devices.
- **Noise Reduction & Noise Cancelling Switches:** Added **Noise Reduction** and **Noise Cancelling** switches in **Settings** (both enabled by default) powered by hardware audio pre-processing and PCM filtering.
- **Speak TalkBack Sound While Recording Switch:** Added an accessible switch in **Settings** that automatically pauses recording whenever TalkBack starts speaking and resumes once TalkBack stops, preventing screen reader speech from entering the recording.

## [1.0.6.2] - 2026-11-28 (Version Code 9)

### Fixed
- **Accessible Update Screen & Clean Version Copy:** Changed the update badge to sentence case (`Update available`) so TalkBack reads it naturally instead of spelling out uppercase letters, updated the release header to display `Version <new>` followed by `Current: Version <current>`, and removed external release titles and asset filenames from update screens.
- **Check for Updates Copy:** Updated the up-to-date state to display `This app is up to date` and `You are running the latest version.` with clean server-neutral messaging.
- **Explicit Install Control & Active Session Tracking:** Stopped automatic installation immediately after APK download or permission grant so users explicitly tap **Install Now**, added a 5-minute **Update Later** reminder, and kept **Install Now** disabled if the system package installer closes while an installation is still running in the background.

## [1.0.6.1] - 2026-11-27 (Version Code 8)

### Changed
- **Record Screen & Active Recording Controls Redesign:** Upgraded the active recording transport layout with an elevated 3-button Studio Transport Dock (`Discard`, `Pause`/`Resume`, and high-contrast `Save`) featuring larger touch targets, clear action labels, tactile haptic feedback, and a live status badge (`REC` / `PAUSED` / `MP3`).
- **Faster Startup & Smoother UI Performance:** Moved recording file target creation off the main thread onto `Dispatchers.IO`, eliminated top-level Compose recompositions during active recording ticks, optimized waveform Canvas rendering to zero per-frame list allocations, and added SQL filtering to MediaStore queries.
- **Durable & Responsive UX:** Added tabular timecode numerals (`tnum`) to prevent timer jitter, quick-clear title button, adaptive waveform height on compact screens, and kept all `1.0.6` features intact.
- **Bumped App Version:** Updated `versionName` to `1.0.6.1` and `versionCode` to `8`.

## [1.0.5] - 2026-11-26 (Version Code 6)

### Changed
- **Default English Recording Filename Format:** Updated default recording filenames to `Recording_dd_MM_yyyy_HH_mm_ss.mp3` (with `"Recording"` in English before the timestamp).
- **Direct Internal Storage Saving (No Cache):** Recordings are now encoded and saved directly to `/storage/emulated/0/Music/Voice Recorder` via `MediaStore` (and direct public `Music/Voice Recorder` on Android 7–9) without using temporary or private cache files.
- **Bumped App Version:** Updated `versionName` to `1.0.5` and `versionCode` to `6`.

### Added
- **Direct SD Card Saving (`Music/Voice Recorder`):** Added support for saving MP3 recordings directly to `Music/Voice Recorder` on an inserted SD card.
- **SD Card Launch Prompt:** Automatically displays a `"Save recordings to SD cards?"` dialog with **Cancel** and **Change** buttons when opening the app with an SD card inserted while using Internal Storage.
- **More Options Storage Switcher:** Added **"Change storage location to Internal Storage"** and **"Change storage location to SD card"** options in the top-right **More Options (`⋮`)** menu whenever an SD card is available.

## [1.0.4] - 2026-11-26 (Version Code 5)

### Fixed
- **Eliminated GitHub REST API Rate Limit Completely:** Replaced `api.github.com` runtime polling with a dedicated rate-limit-free `update-manifest.json` feed published directly by the APK build workflow (`raw.githubusercontent.com/.../update-feed/update-manifest.json` + GitHub Release `update-manifest.json` asset), backed by `releases.atom` and `/releases/expanded_assets/{tag}` fallbacks.
- **Conditional HTTP & Local Metadata Caching:** Added `ETag` / `Last-Modified` (`304 Not Modified`) headers and persistent release metadata caching so repeated 1-minute checks transfer near-zero payload without ever hitting API quotas.

### Added
- **1-Minute Continuous Update Polling & Instant In-App Banner:** Updated the APK build workflow to generate and publish `update-manifest.json` (with exact APK size and SHA-256 checksum) on every build, configured 1-minute update polling inside the app and chained `JobScheduler` background checks, and added an immediate in-app **Update Available** banner and automatic update prompt as soon as a new release is detected.

### Security
- **Locked Official Repository (`webapandroid-oss/Voice-recorder-MP3`):** Permanently pinned all update checks and APK downloads to `webapandroid-oss/Voice-recorder-MP3` and removed repository configuration/editing UI and preferences to prevent malicious repository hijacking or spoofed app updates.
- **Strict Download & Package Integrity Verification:** Enforced HTTPS-only GitHub/CDN host allowlists, SHA-256 APK checksum verification, exact package-name validation, anti-downgrade `versionCode` checks, and signing certificate verification on release builds before in-app installation.

### Changed
- Bumped semantic bugfix version to `1.0.4` and `versionCode` to `5`.

## [1.0.3] - 2026-11-25 (Version Code 4)

### Added
- Pre-configured default GitHub Releases repository (`webapandroid-oss/Voice-recorder-MP3`) with support for full GitHub repository URLs.
- In-app `PackageInstaller` session installation (`ApkInstallReceiver`) with automatic install launch after download and after granting Unknown Sources permission.
- APK package integrity, signing certificate compatibility, and local cached APK reuse checks prior to installation.

### Changed
- Kept the entire update download and installation workflow inside the app with no external browser redirection.
- Bumped `versionName` to `1.0.3` and `versionCode` to `4`.

## [1.0.2] - 2026-11-25 (Version Code 3)

### Added
- Automatic GitHub Releases update detection on launch and manual **Check for Updates** menu action.
- Dedicated Update screen displaying current vs. latest version, APK size, and full GitHub release notes.
- In-app APK downloader with live progress indicator and morphing action button (**Download Update** → **Install Now** → **Allow Unknown App Permission** → **Install Now**).
- Seamless Android Package Installer integration with automatic Unknown Sources permission check and resume-time re-verification.

### Changed
- Signed release builds using the pinned 4096-bit RSA release keystore (`system_runtime_workflow/release.jks`) with APK Signature Schemes v2, v3, and v3.1.
- From now on, use the release key instead of the debug key in changelog.md. You do not need to uninstall the previous app; just do this once, and this mistake won't happen again.

## [1.0.1] - 2026-11-25 (Version Code 2)

### Changed
- Redesigned the UI to a clean, minimalistic Material Design 3 layout using standard Material buttons and icons.
- Removed unnecessary status/card text labels (including `libffmpeg.so` engine text and extra card descriptions).
- Removed the separate inline quality settings button and moved **Quality Settings** into the top-right **More Options** (`⋮`) popup menu, opening the Quality Settings bottom sheet.
- Updated `versionName` to `1.0.1` and `versionCode` to `2`.

## [1.0] - 2026-11-23 (Version Code 1)

### Added
- Native FFmpeg (`libffmpeg.so`) MP3 voice recording and audio-to-MP3 conversion.
- Real-time waveform visualizer and dBFS level metering.
- Configurable MP3 bitrate, sample rate, and channel mode settings.
- Background recording foreground service with persistent controls.
- Recordings library with search, sorting, inline MP3 playback, rename, export, and sharing.
