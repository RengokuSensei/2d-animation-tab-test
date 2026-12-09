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

### Phase 1: Tablet Forensics (**Done**) & Local Toolchain Setup
- Configured local JDK 17, Android SDK Platform `36`, Build-Tools `36.0.0`, NDK, `cargo-ndk`, and Gradle wrapper in `/mnt/adi/mega project/2d-animation-tab-test` for fast local `adb install` verification.
- Updated repo to `AGPL-3.0-only` (`LICENSE` + `NOTICE` + `README.md`) so all 3 upstreams can be legally integrated.

### Phase 2: Fix Feature-Sprawl Rot & Ship Working Baseline APK #1 (Inside Current `:app`)
1. **Fix Canvas, Video Decode, Logging & Memory**:
   - Eliminate UI-thread `MediaMetadataRetriever` decode in `StudioCanvas` + bound `RotoscopingEngine.frameCache` (`LruCache`).
   - Cache committed strokes per active cel into pooled bitmaps (render active stroke only), fix integer scanline `floodFill`, and stream `exportGif`.
   - Offload `AppLogger` disk flushes off the main thread + capture API 30+ `ApplicationExitInfo` crash/ANR reports.
2. **Fix Layout, Navigation & Dead Stubs in `A2StudioScreen.kt` / `A2TopTrayBar.kt` / `A2TimelineDock.kt`**:
   - Add `navigationBarsPadding()` / safe insets so bottom timeline never triggers Android Recents gestures.
   - Move/anchor `A2RadialToolWheel` cleanly below the top bar so `Studio Sequence 01`, `PDF`, and `Ref` are never covered; make `A2TopTrayBar` horizontally scrollable with an explicit visible **Save/Gallery** and **Export** button.
   - Keep a consistent **Back to Draw / Workspace** header across `Nodes`, `Grade`, `Velocity`, and `3D Stage`; fix horizontal clipping on `Nodes`/`Velocity`/`3D Stage`.
   - Remove fake `cosmic_nebula_broll.mp4` / `sun_core_cross_section.mp4` procedural stubs cleanly when no real clips are imported; wire real `PdfEngine` rendering (removing hardcoded `"Orbital Kinematics"` text); wire zoom, canvas rotation, real `canUndo`/`canRedo`, and gate simulated `RenderFarmBridge` clearly until paired.
3. **Fix Persistence & Valid MP4 Export**:
   - Complete `ProjectStorage` serialization (`videoTrack`, `pdfTrack`, `audioTrack`, `boneRig`, `boneKeyframes`, transforms, grading, node graph) with atomic temp-file writes + Project Gallery drawer.
   - Fix immediate `Mp4Encoder` PTS (`EGLExt.eglPresentationTimeANDROID` / clean timestamps so a 24-frame @ 12fps clip exports as **`2.0s`**, verified with `ffprobe` on-device) before replacing it with official `Media3 Transformer` in Phase 4.

### Phase 3: `AbsentMotion` (`Apache-2.0`) Core Ports
- Port `GpuCheck` / `DeviceCapabilities` / `ThermalMonitor` / `StallWatch` / `Tier` startup hardware probe + Diagnostics sheet.
- Port GitHub Effect-Pack Importer (`Community`, `AddedEffects`, `EffectDefinition` with HTTPS allowlist, SHA-256 check, visible pack license/credit, zero bundled packs) running on Android `RuntimeShader` (AGSL API 33+) / GLES.
- Integrate Alight-style layered bar timeline, diamond keyframes, curve presets, `CycleLoop`, parenting, and `BoneDynamics` cleanly alongside 2D stylus ink & PDF underlays.

### Phase 4: Official Maven `Media3` (`Apache-2.0`) + `klipp` / `videomator` Audio & Reliability
- Migrate preview & export to **official Maven `androidx.media3`** (`ExoPlayer` single master clock + `Perf`-style heap-capped `LoadControl` + `Transformer` GPU export + `DecodeCalibration` matrix).
- Port `videomator` `MicRecorder` (`RECORD_AUDIO` permission + WAV capture + live RMS) and 50× pinch-zoom `WaveformPeaks` trimmer + SOLA processor feeding into our single Media3 timeline.
- Guard `rust-core` JNI with `klipp`-style `std::panic::catch_unwind` + `tainted` latch, and expose real Rust acceleration where helpful (e.g. fast stroke/compositor/grading kernels) with unit tests.

### Phase 5: Pro Touch NLE, Color Tools & Clean Package Extraction
- Add `klipp`-style touch NLE ergonomics (swipe-down knife cut with cancel, magnifier trim loupe, variable-speed scrub, 2/3-finger undo/redo, magnetic timeline option) and `OpenDRT`/LUT color science.
- Only *after* the single `:app` baseline and engines are stable, split clean internal packages (`core/preflight`, `engine/media`, `engine/audio`, `engine/effects`, `engine/ink`, `ui/editor`) for effortless future upstream patch tracking via `./scripts/check_upstream_updates.sh`.
