<p align="center">
  <img src="app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml" width="112" height="112" alt="FrameForge Logo" />
</p>

<h1 align="center">FrameForge</h1>

<p align="center">
  <b>Open-source Android Tablet 2D Animation &amp; Non-Linear Video Studio</b><br/>
  Kotlin &bull; Jetpack Compose &bull; AndroidX Media3 &bull; Rust JNI (<code>libframeforge.so</code>) &bull; GLES / AGSL
</p>

<p align="center">
  <a href="https://github.com/RengokuSensei/2d-animation-tab-test/actions/workflows/build-apk.yml"><img src="https://img.shields.io/github/actions/workflow/status/RengokuSensei/2d-animation-tab-test/build-apk.yml?branch=main&style=flat-square&label=CI%20Build%20APK" alt="CI Build Status"></a>
  <a href="https://github.com/RengokuSensei/2d-animation-tab-test/releases/latest"><img src="https://img.shields.io/github/v/release/RengokuSensei/2d-animation-tab-test?style=flat-square&color=6C7BFF&label=Latest%20APK" alt="Latest Release"></a>
  <img src="https://img.shields.io/badge/Android-API%2024--36-2EA043?style=flat-square" alt="Android API 24-36">
  <img src="https://img.shields.io/badge/Media3-1.11.1-E87148?style=flat-square" alt="AndroidX Media3 1.11.1">
  <img src="https://img.shields.io/badge/License-AGPL--3.0-blue?style=flat-square" alt="License AGPL-3.0">
</p>

---

## Overview

**FrameForge** (`com.rengoku.frameforge`) is a tablet-first Android creative studio combining **2D frame-by-frame cel animation** and **non-linear video editing** in one hardware-aware application.

Every core subsystem is stabilized against real Android hardware (verified on Brave Ark Android 16 tablet `4345952c` and automated GitHub Actions CI) with strict memory/GPU guards, clean separation between Drawing (`DRAW`) and Video (`VIDEO`) projects, and zero dual-clock A/V desync.

### Install Prebuilt APK
1. Download `app-debug.apk` from the **[GitHub Releases Page](https://github.com/RengokuSensei/2d-animation-tab-test/releases/latest)**.
2. Install on Android 7.0+ tablet/phone (tested up to Android 16 / API 36).

---

## Verified Capabilities Today (on `main`)

| Area | Implemented & Verified Status |
| :--- | :--- |
| **UI-1: Obsidian Home Hub & Project Creator** | Adaptive tablet left navigation rail (`All Projects`, `Drawing & Animation`, `Video Studio`), search bar, live hardware tier pill, mode-tinted project cards, and visual New Project Wizard (aspect ratios `16:9 / 9:16 / 1:1 / 4:3 / Custom`, FPS, transparency swatch, safe tier warnings). |
| **Hardware Preflight & Diagnostics** | Startup off-thread `HardwareScanner` (`GpuAndCodecProbe`, `Vulkan` check, `MediaCodec` H.264/HEVC/4K caps, `ThermalAndStallMonitor`, `ProbeGuard` crash counter + cooldown, `EngineThreads` bounded pools) + interactive Home Settings diagnostics sheet with Re-scan. |
| **Rust Native Core (`libframeforge.so`)** | Compiled via `cargo-ndk` (`arm64-v8a` & `x86_64`) with `catch_unwind` + `tainted` panic shield verified on live hardware (`NativeEngine`). |
| **Stylus Precision & Palm Protection** | Coalesced high-rate stylus input with `StylusPalmFilter` (multi-pointer & hover proximity filtering) + selectable finger/stylus modes and hardware eraser detection. |
| **GPU Media3 Video Preview** | Lazy `ExoPlayerVideoRenderer` behind `IVideoRenderer`, aspect-fitted GPU `TextureView` surface (`Media3VideoSurfaceLayer`), two-stage scrub settle (`CLOSEST_SYNC` → `EXACT` with generation cancellation), and buffered last-frame retention (zero black flashes). |
| **Hardware Media3 Export (`VIDEO` + `DRAW`)** | **`VIDEO`**: `Media3 Transformer` multi-split/trim/speed (`SonicAudioProcessor` pitch-preserved), mixed audio + silent clip handling, static RGBA Drawing Sticker `BitmapOverlay`.<br>**`DRAW` + Underlay**: Exact `Background → Fitted Underlay → Animated 2D Cels` GL shader + `CelTimelineBitmapOverlay` (`0.23%` stage parity diff at 24fps, `12fps → 60fps` integer-multiple pacing, `9:16` white pillar parity, bounded LRU cache, immutable snapshot cleanup in `finally`). |
| **Persistence & Compatibility** | Atomic `.ffproj` JSON save/load (`ProjectStorage`) with backward-compatible v1/v2 loading and force-stop reload verification. |

---

## Architecture & Repository Layout

```text
2d-animation-tab-test/
├── .github/workflows/build-apk.yml    # CI: JDK 21, cargo-ndk (arm64-v8a/x86_64), Gradle 9.3.1 tests & APK
├── docs/
│   ├── MASTER_ARCHITECTURE_AND_PORTING_PROCESS.md
│   ├── MULTI_TRACK_SCHEMA_DESIGN.md   # Schema v3 & CompositionPlayer / UI-2..UI-3 architecture spec
│   └── UI_UX_REFORM_BLUEPRINT.md      # 4-screen tablet UI/UX redesign blueprint
├── rust-core/                         # Rust SIMD color/vector/spline workspace (frameforge-core, frameforge-jni)
├── scripts/
│   ├── check_upstream_updates.sh      # Sync watcher for AbsentMotion, klipp, videomator
│   └── frameforge_render_daemon.py    # Companion workstation render bridge helper
└── app/src/main/java/com/example/frameforge/
    ├── media/         # IVideoRenderer, ExoPlayerVideoRenderer, Media3ExportEngine,
    │                  # BackgroundPadGlEffect, CelTimelineBitmapOverlay, ExportRouter
    ├── preflight/     # HardwareScanner, HardwareProfile, GpuAndCodecProbe, ProbeGuard, EngineThreads
    ├── nativecore/    # NativeEngine JNI bridge -> libframeforge.so
    ├── engine/        # DrawingEngine, StylusPalmFilter, RotoscopingEngine, Mp4Encoder (fallback)
    ├── export/        # ProjectStorage (.ffproj serializer/loader), GIF/MP4 utilities
    ├── model/         # AnimationProject (v2), A2VideoClip, VideoRotoscopingTrack, DrawingCel
    ├── ui/
    │   ├── theme/     # StudioTheme obsidian palette & tokens
    │   ├── home/      # HomeNavHost, HomeDashboardScreen, HomeDashboardComponents, NewProjectWizardDialog
    │   └── a2/        # Legacy combined editor shell (frozen for clean UI-2 / UI-3 replacement)
    ├── viewmodel/     # StudioViewModel
    ├── cinema/        # Color grading models & unified timeline model drafts
    └── pdf/           # PdfDocumentTrack & reference renderer
```

---

## Tracked Open-Source Upstreams

FrameForge tracks three open-source editors outside this repo's build tree (see [`UPSTREAM_REFERENCES.md`](UPSTREAM_REFERENCES.md) and [`NOTICE`](NOTICE)) and checks upstream fixes via `./scripts/check_upstream_updates.sh`:

| Upstream | License | Focus Ported Into FrameForge |
| :--- | :--- | :--- |
| **[AbsentMotion](https://github.com/Comett1225/AbsentMotion)** | `Apache-2.0` | Startup GPU/Vulkan/Thermal hardware scanner (`preflight/`), tablet `DeskWorkspace` UX patterns, vector/shape library, keyframe curves (`CycleLoop`/`BoneDynamics`), and GitHub community effect-pack importer |
| **[klipp](https://github.com/Flabbjaxaren/klipp)** | `GPL-3.0-only` | Official Maven `androidx.media3` single-clock architecture, heap/decoder guards, panic-safe Rust JNI (`catch_unwind`), multi-track `V1..Vn`/`A1..An` NLE workflows, magnetic timeline, swipe-down `KnifeBack` razor, trim loupe, stereo dBFS meters, LUT color tools |
| **[videomator](https://git.naxod.com/luca/videomator)** | `AGPL-3.0-only` | Pure-Kotlin audio authoring helpers (`MicRecorder` WAV voiceover, `WaveformPeaks` decimation, 50× zoom waveform trimming, SOLA audio time-stretch) — plugged strictly into Media3's single clock |

> **Architectural Rule**: FrameForge uses standard Maven `androidx.media3` (`ExoPlayer` / `CompositionPlayer` / `Transformer`) as its single master A/V clock and media pipeline — never vendoring forked `:media3-*` forks or running competing playback audio clocks.

---

## Roadmap & Future Improvements

Currently, `HomeDashboardScreen` & `NewProjectWizardDialog` use the reformed **UI-1** Obsidian UX, while opening a project still routes into the legacy `A2StudioScreen` shell. Work proceeds in tested, backend-first milestones:

- [x] **Baseline #1 & Checkpoint 1.5** — Package rename (`com.rengoku.frameforge`), `AGPL-3.0` + `NOTICE`, stylus hover/palm rejection, atomic `.ffproj` save/load, Home + `DRAW`/`VIDEO` mode fork.
- [x] **Phase 3A** — Hardware Scanner, Diagnostics sheet, `ProbeGuard`, `EngineThreads`, and `arm64-v8a` Rust panic recovery.
- [x] **Phase 3B-1, 3B-2A & 3B-2B** — `IVideoRenderer`, `ExoPlayer` GPU preview, `Media3 Transformer` exports for both `VIDEO` + static sticker and `DRAW` + video underlay + animated per-frame cels.
- [ ] **Multi-Track Preview Spike (`Media3 CompositionPlayer`)** — Benchmark `androidx.media3.transformer.CompositionPlayer` vs synchronized dual-`ExoPlayer` surfaces (`2` video tracks, `30s` drift test, decoder limit fallback).
- [ ] **Milestone UI-2A — Pro Video Editor Workspace (`ui/videoeditor/`)**:
  - `schemaVersion = 3` (`videoTracks` migration from v1/v2 + persistent storage under `filesDir/frameforge_media/`).
  - Unobstructed Pro NLE UI: left quality/snap/razor/zoom rail, center monitor + transport, stackable `V1..Vn` filmstrip tracks, pinch-zoom timeline ruler, magnetic snap, and **persisted draggable/resizable/rotatable Drawing Stickers** matching export 1:1 (verified at 1080p).
- [ ] **Milestone UI-3 — Minimalist 2D Painting & Cel Studio (`ui/painting/`)**:
  - Full-screen (`>= 80%`) unobstructed drawing canvas with auto-hiding translucent panels during stylus strokes, left vertical Size/Opacity/Color/Eyedropper/Symmetry rail, collapsible Layers & PDF reference drawer, and slim foldable `F1..Fn` flipbook cel bar.
- [ ] **Milestone UI-2B — Multi-Track Audio (`A1..An`) & Waveform Engine**:
  - Real SAF `audio/*` **Import Audio**, background PCM `WaveformPeaks`, `MicRecorder` voiceover WAV capture, clip gain/fade/trim/split, stereo L/R dBFS meters, and multi-stem AAC mixing on Media3's single clock.
- [ ] **Phase 3B-3 — Advanced Export Studio Format Matrix**:
  - Hardware-gated `HEVC`, `4K`, `60fps`, `GIF`, and `PNG Sequence (Transparent Alpha)` presets.
- [ ] **Pro Motion, Shaders & Effect Ports (from Tracked Upstreams)**:
  - Interactive Bezier Velocity & Value Graph Editor + Dope Sheet (`AbsentMotion`).
  - Expandable Vector Shape Catalog, Freehand Pen, Text & Auto-Captions, `KnifeBack` swipe razor, and `Modifier.magnifier` trim loupe (`AbsentMotion` / `klipp`).
  - AGSL `RuntimeShader` / GLES FX pipeline, **AbsentMotion GitHub Effect-Pack Importer** (with attribution/safety badges), and Pro Color Wheels / LUT grading.
  - Workstation GPU Offload Daemon calibration (`scripts/frameforge_render_daemon.py`).

---

## Building & Testing Locally

### Prerequisites
- **JDK 21** (Eclipse Temurin 21, matching `.github/workflows/build-apk.yml`)
- **Android SDK** (`compileSdk = 36`, Build-Tools `36.0.0`, NDK `26.1.10909125` if rebuilding Rust `.so` locally)
- **Gradle `9.3.1`** (`gradle` in PATH or `~/.gradle/local-dist/gradle-9.3.1/bin/gradle`)
- **Rust toolchain + `cargo-ndk`** (`aarch64-linux-android`, `x86_64-linux-android` targets for `rust-core/`)

### Commands
```bash
# 1. Clone & configure local signing / env
git clone https://github.com/RengokuSensei/2d-animation-tab-test.git
cd 2d-animation-tab-test
cp .env.example .env

# 2. (Optional if modifying rust-core/) Rebuild JNI libs into app/src/main/jniLibs/
(cd rust-core && cargo ndk --platform 24 -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release -p frameforge-jni)

# 3. Run all JVM unit tests & assemble debug APK
gradle testDebugUnitTest assembleDebug

# 4. Run on-device hardware Media3 export verification suite (with Android tablet attached)
gradle assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell "am instrument -w -e class com.example.Media3ExportDeviceTest com.rengoku.frameforge.test/androidx.test.runner.AndroidJUnitRunner"
```

*(Note: `app/src/main/jniLibs/` binaries are gitignored and built automatically during GitHub Actions CI or locally via `cargo-ndk`.)*

---

## License

Licensed under the **GNU Affero General Public License v3.0 (AGPL-3.0)** — see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).
