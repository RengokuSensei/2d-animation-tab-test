# FrameForge Master Architecture, Stabilization & Layered Porting Process

> **Last Audited**: `2026-12-09`
> **Target Repo**: [`2d-animation-tab-test/`](file:///mnt/adi/mega%20project/2d-animation-tab-test/) (`https://github.com/RengokuSensei/2d-animation-tab-test.git`, branch `main` @ `8bbfd07`)
> **Project License**: `AGPL-3.0-only` (see [`../LICENSE`](../LICENSE) & [`../NOTICE`](../NOTICE))
> **Upstream Sync Manifest**: [`UPSTREAM_REFERENCES.md`](../UPSTREAM_REFERENCES.md) / [`UPSTREAM_REFERENCES.json`](../UPSTREAM_REFERENCES.json)
> **Upstream Update Checker**: [`scripts/check_upstream_updates.sh`](../scripts/check_upstream_updates.sh)

---

## 1. Non-Negotiable Architecture Rules

1. **Stabilize First, Refactor Later**: Do **not** split `2d-animation-tab-test` into 8 Gradle modules or pile on heavy features (OpenDRT, Whisper, DeepFilterNet) until existing crashes, HUD collisions, broken exports, dead stubs, and persistence loss are fixed inside the working `:app` module.
2. **One Master A/V Clock + Official Maven `androidx.media3`**:
   - **Never** vendor forked `third_party/media3-*` source modules from `klipp`. Use official Maven `androidx.media3:*` (`ExoPlayer` + `Transformer` + `Effect`) so codec/stability updates arrive via clean version bumps.
   - **Never** run `videomator`'s `AudioTrack` loop alongside `ExoPlayer` (`Dual-Clock` drift trap). Media3 owns the single playback/export master clock; `videomator` utilities (`MicRecorder`, `WaveformPeaks`, pinch-zoom trimmer UI, SOLA helpers) plug into that single timeline.
3. **Layered Upstream Ownership (`AGPL-3.0` + `Apache-2.0` Attribution)**:
   - **`AbsentMotion` (`Apache-2.0`)**: Startup hardware probe (`GpuCheck`, `VulkanProbe`, `DeviceCapabilities`, `ThermalMonitor`, `StallWatch`), GitHub community effect-pack importer (unbundled, AGSL/GLES backed), diamond keyframes, `CycleLoop`, `BoneDynamics`.
   - **`klipp` (`GPL-3.0-only`)**: `Media3` pipeline hardening (heap-aware `LoadControl`, `DecodeCalibration`), panic-safe Rust JNI (`catch_unwind` + `tainted` latch), `CrashReport` + `ApplicationExitInfo` tombstones, touch NLE gestures (`KnifeBack`, zoom loupe, 2/3-finger undo/redo), magnetic toggle, and optional later color/AI packs.
   - **`videomator` (`AGPL-3.0-only`)**: Audio authoring tools (`MicRecorder` WAV capture + live RMS, `WaveformPeaks` + 50× pinch-zoom waveform trimmer UI, pure-Kotlin `domain/` test pattern). Legacy `MediaPlayer` + software `YuvTransform` video path is omitted in favor of `klipp`/Media3 GPU.

---

## 2. Observed Tablet Forensics (`Brave Ark`, Android 16 / API 36, `1840x2880`)

Tested `app-debug.apk` directly on device `4345952c` (`Brave Ark`, 12 GB RAM, `arm64-v8a`):

1. **Corrupted MP4 Export Timing (Smoking Gun `ffprobe`)**: Exporting 24 frames at `12 fps` generated `/storage/emulated/0/Movies/FrameForge/frameforge_1796792447596.mp4` (`84,014` bytes) with **`duration = 29,401.9s` (>8.1 hours)**, `avg_frame_rate = 1080000/1323085519` (`~0.0008 fps`), `bit_rate = 21`, and **zero audio tracks**. `Mp4Encoder` uses Surface `lockHardwareCanvas()` without `eglPresentationTimeANDROID`, causing hardware encoder timestamps to embed raw monotonic device uptime.
2. **Startup Frame Drops**: `Choreographer: Skipped 30 frames!` observed right on cold launch (`+1s27ms`), paired with main-thread `fos.fd.sync()` in `AppLogger` and unpooled bitmap allocations in `DrawingEngine` / `RotoscopingEngine`.
3. **HUD & Portrait Tablet Collisions (`A2StudioScreen.kt`)**:
   - Top-left radial brush wheel sits directly over `Studio Sequence 01`, `P1/3`, and half of `PDF`.
   - Top-right Share/Export button clips past `1840px` screen width (`[1730,98][1840,274]`), making it invisible off-edge.
   - `A2TimelineDock` overlaps Android's bottom gesture bar (`y=2810..2880`), causing taps on `Play/Pause` and `NLE Studio` to trigger Android `RecentsView` home gestures.
   - Switching to `Nodes`, `Grade`, or `Velocity` hides the top workspace switcher tabs completely, trapping navigation; `Master Composite` clips off the right edge of `Nodes`; `Velocity` preset chips clip right and bottom hint text collides with the orange handle; `3D Stage`'s `Done · Draw` button wraps awkwardly and renders `Empty Cel · F1` even with ink drawn.
4. **Placeholder / Unbacked Feature-Sprawl Rot**:
   - `V1 Video PiP` renders fake purple procedural cards for hardcoded `cosmic_nebula_broll.mp4` and `sun_core_cross_section.mp4`.
   - `A1`/`A2` tracks and `Rec Voice` toggle visually (`Recording...`) with no `RECORD_AUDIO` permission or real WAV capture.
   - `PDF & Reference Deck` displays hardcoded `"Page 12 / 48"` (`Orbital Kinematics`, `Wave Harmonics`) instead of `PdfEngine` bitmaps.
   - `ProjectStorage` drops timeline tracks, rigs, transforms, grading, and nodes, and `A2StudioScreen` exposes no Save / Project Gallery flow (`files/frameforge_projects` remains empty).
   - `NativeEngine` (`libframeforge.so`, `907 KB` bundled in APK) has **zero callers** anywhere in `app/src`.

---

## 3. Lean Phased Execution Plan

### Phase 1: Tablet Forensics (**Done**) & Local Toolchain Setup (**Done**)
- Configured local JDK 21 (`/home/aditya/.jdk/jdk-21.0.13.1+2`), Android SDK Platform `36`, Build-Tools `36.0.0`, NDK `27.3.13750724`, `cargo-ndk`, and Gradle `9.3.1` in `/mnt/adi/mega project/2d-animation-tab-test` (`scripts/build_and_install_tablet.sh`) plus JDK 21 in `.github/workflows/build-apk.yml`.
- Updated repo to `AGPL-3.0-only` (`LICENSE` + `NOTICE` + `README.md`) and `applicationId = "com.rengoku.frameforge"`.

### Phase 2 (Baseline #1 `e5d4ca4`): Core Stabilization (**Done & Tablet-Verified**)
- Offloaded video frame decode (`VideoFrameCache` `LruCache` + async `decodeRevision`), removed fake stubs, normalized `Mp4Encoder` PTS (`59h -> 2.00s` exact via `ffprobe`), added `StylusPalmFilter` (hover proximity + multi-pointer index selection), defaulted `isUnderlayMode = true`, cleared empty PDF cards, and verified Save -> Force-Stop -> Gallery Load on `4345952c`.

### Checkpoint 1.5: Branding, Home Dashboard, Creation Wizard & Mode Fork (**Done & Tablet-Verified**)
- Added adaptive FrameForge emblem + `androidx.core:core-splashscreen` `AnimatedVectorDrawable` (`420ms` non-blocking splash, `595ms`–`683ms` cold launch on `4345952c`).
- Built `ui/home/` (`HomeNavHost`, `HomeDashboardScreen`, `NewProjectWizardDialog`) as the launch entry screen supporting Mode (`DRAW` vs `VIDEO`), Ratio (`16:9`/`9:16`/`1:1`/`4:3`/`Custom`), FPS (`12/24/30/60`), Frames/Length, and Background (`Studio Paper`/`White`/`Black`/`Transparent`/`Custom`), backed by `schemaVersion = 2` unified `.ffproj` (`legacy -> DRAW` tested).
- Forked `VIDEO` workspace (ink wheel / stylus drawing hidden, NLE expanded by default, initial single-frame RGBA PNG Drawing Sticker import).

### Phase 3A (Next): Hardware Scanner, Crash Forensics & Multi-Thread Foundation
- Build standalone `preflight/` package (zero bloat in `StudioViewModel.kt` or `A2Overlays.kt`) porting `AbsentMotion` probes (`GpuCheck`, `VulkanProbe`, `MediaCodecList` encoder caps), `ThermalMonitor`, `StallWatch`, and `ApplicationExitInfo` crash tombstones.
- Run probes asynchronously off main thread with hard timeout, cache by `(Build.FINGERPRINT, versionCode)`, and add manual **Re-scan** button in a Hardware Diagnostics sheet.
- Upgrade `rust-core` with `klipp`-style `std::panic::catch_unwind` + `tainted` latch with a **real JNI smoke test** (including simulated panic recovery on `4345952c`) and configure bounded `EngineThreads` worker pools.

### Phase 3B: Official Maven `Media3` Engine, 2D Cel Compositing & Advanced Export
- Explicitly design and implement how transparent 2D cel strokes composite over `Media3` video tracks during playback and export (`OverlayEffect` / `BitmapOverlay` synced to frame PTS or frame-indexed `GlEffect` overlay texture).
- Replace `VideoFrameCache`/`RotoscopingEngine`/`Mp4Encoder` once behind a clean `MediaEngine` boundary using official Maven `androidx.media3` (`ExoPlayer` single master A/V clock + `Perf` heap caps + `DecodeCalibration` + `Transformer` GPU export).
- Build **Advanced Export Studio**: `H.264 AVC` / `H.265 HEVC` (hardware-gated), `720p`–`4K`, `12/24/30/60 fps`, Quality/Mbps controls, custom `In..Out` range, `A1+A2` audio muxing, PNG sequence w/ Alpha, Animated GIF, SVG, and Foreground Service progress/cancel.

### Phase 4A: Full Dedicated `VIDEO` Workspace, `klipp` Touch NLE & Drawing Stickers
- Upgrade `VIDEO` workspace with `klipp` touch ergonomics (swipe-down knife cut w/ cancel, 50× zoom loupe, smooth shuttle scrub, 2/3-finger undo/redo, toggleable magnetic timeline, per-clip `Underlay ↔ Overlay` Z-order strip, `OpenDRT`-inspired LUT color grade).
- Full **Drawing Sticker Import**: (1) Single frame -> 32-bit RGBA PNG sticker clip on Track S1, then (2) Animated sequence -> **transparent PNG-sequence or Animated WebP sticker bundle** (`.ffsticker` with FPS metadata — avoiding opaque YUV420 MP4 alpha hacks) with zero live project-to-project coupling.

### Phase 4B: `AbsentMotion` Effect Packs, AGSL Shaders & Motion Keyframes
- Port GitHub Effect-Pack Importer (HTTPS + SHA-256 + visible pack license, zero bundled unlicensed packs) running on Android `RuntimeShader` (AGSL API 33+) + Media3 `GlEffect`, alongside multi-layer diamond keyframes, cubic-bezier curves, `CycleLoop`, layer parenting, and `BoneDynamics`.

### Phase 5: `videomator` Voice Studio & Package Refactoring
- Port `MicRecorder` (`RECORD_AUDIO` WAV + live RMS), `WaveformPeaks` + 50× pinch-zoom trimmer, gain/fades/auto-ducking, and SOLA pitch-preserving voice stretch into `Media3`'s `AudioProcessor` on the single master clock; finalize clean multi-package boundaries synced via `./scripts/check_upstream_updates.sh`.

### Phase 6 (Optional): On-Demand Native AI Suite
- Load modular native/ONNX weights strictly on demand (`whisper.cpp` auto-captions, `rnnoise`/`deepfilter` voice denoise, `yunet` face tracking, `absent_bg` cutout, `rife_warp` optical flow) without bloating initial APK size or launch latency.
