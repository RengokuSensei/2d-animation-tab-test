# FrameForge Video Editor — Cross-App Audit, UI/UX Redesign & Parity Plan

> **Audit Date**: `2026-12-11`
> **Tested Device**: `4345952c` (`Brave Ark`, Android 16 / API 36, Portrait `1840×2880` & Landscape `2880×1840`)
> **Base Commit**: `4ac008e` (`2d-animation-tab-test`, `main`)
> **Apps Audited Live on Tablet & Source**:
> 1. **AbsentMotion `5.5.4`** (`app.absentmotion`, `Apache-2.0`, `70 MB` APK, `main @ f6b94427`)
> 2. **Klipp `0.23.0-alpha.15`** (`se.gendut.klipp`, `GPL-3.0-only`, `107 MB` APK, `dev-0.23 @ 06c1b1c9`)
> 3. **Videomator `0.7.0`** (`org.videomator`, `AGPL-3.0-only`, `1.8 MB` APK, `master @ 408634e8`)

---

## 1. Why These Options Weren't Integrated Into FrameForge Yet

1. **Strict Gated Phasing (`Day 1 -> Day 4`)**: Work paused right after **Truth Pass (`4ac008e`)** before **Day 5** (Vector/Shapes/Pen/Text/Transitions/Effects) and **Day 6** (Full Export Studio, AGSL Shaders, On-Demand AI) had begun.
2. **Untapped Code Locations Across Clones**:
   - In `AbsentMotion`, only `android/src/main/kotlin/` (`47` files) had been indexed initially — its core editor UI (`189` Compose UI files in `shared/kotlin/app/absentmotion/ui/`), `390` shared Kotlin files (`tools`, `ai`, `library`), and `73` C++/GL/FFamp files live in `AbsentMotion/shared/`.
   - In `klipp`, the local mirror sat at `v0.22.2` (`main`), whereas `dev-0.23` (`0.23.0-alpha.15`, `06c1b1c9`) added edge `+` transitions (`EdgeTransition.kt`), `-14 / -16 LUFS` loudness limiting, `OverlaySettings` Java default-method forwarding (`329107d3`), CC0 `SimpleSounds` packs + TTS, `Whisper` auto-captions, `AV1 / HLG / 10-bit` export, `UiLook` fullscreen bar hiding (`Appearance.kt`), and `McpBridge.kt`.
3. **APK Weight & Licensing**:
   - `Videomator` stays **`1.8 MB`** because it ships **zero bundled `.so` native engines or AI weights** and uses Android's built-in `MediaCodec`/`MediaExtractor`/`MediaMuxer`/`AudioRecord` + slim Compose UI.
   - `FrameForge`'s debug build (`~24 MB`) includes unminified debug DEX + `Media3` + `material-icons-extended` + dual-ABI `libframeforge.so` (`arm64-v8a` + `x86_64`) + `isMinifyEnabled = false` on release. Keeping heavy AI models & CC0 sound packs **on-demand downloaded** (never bundled into base APK) and enabling R8/resource shrinking + `arm64-v8a` ABI splits in **Phase 5F** targets a realistic **`~10–16 MB`** release APK (never expecting Videomator's native-free 1.8 MB footprint).
   - `FrameForge` is already public **`AGPL-3.0`** (`LICENSE`, `NOTICE`). `AbsentMotion` (`Apache-2.0`), `videomator` (`AGPL-3.0-only`), and `klipp` (`GPL-3.0-only`, §13) are credited accurately in `NOTICE` and file headers without claiming clean-room reimplementation of code already studied. Never vendor `klipp`'s forked `third_party/media3-*` modules, and **permanently exclude** AbsentMotion's `VideoDownloader` / `VideoFetcher` (`am_dl.py`) and any unlicensed asset packs.

---

## 2. Live Tablet Audit (`4345952c`) + Repository Capability Matrix

### A. AbsentMotion `5.5.4` (Live Portrait Inspection + `shared/` Code)
- **Portrait Ergonomics**:
  - Top bar (`Back | Project Title | Project Settings | Export`), upper Stage Monitor, single-row centered transport with centered ruler, ultra-dense track stack, and floating `+` FAB at bottom right.
  - **Why 30+ tracks stayed smooth**: Composites active layers at the playhead onto a single GL scene/FBO with a bounded decoder pool AND collapses/flattens tracks via **Group / Merge** (`Empty Group`, `Merge.kt`), since most tracks across a 30-track edit are staggered across time or lightweight shapes/text/audio rather than 30 simultaneous hardware video decoders.
- **Rich `+ Add Layer` & `Object / Asset`**:
  - `Shape`, `Media`, `Audio`, `Object / Asset` (`Camera`, `Light`, `Null`, `Empty Group`, `Asset/Project`, `Import SVG`, `3D Model`, `Text to Speech`), plus `Freehand Brush`, `Pen Tool`, `Text`, `Captions` *(permanently excluding `Video Downloader`)*.
- **Clip Selection Context Dock**:
  - Quick row (`Speed | Trim Start | Split | Trim End | Volume`) + swipeable grid (`Fill & Color`, `Frame & Shadow`, `Opacity`, `Transform`, `Presets`, `Effects`, `2.5D/3D`, `Blending`).
- **Fonts & Motions**:
  - `FontLibrary.kt`: system fonts, Google Fonts catalog, custom `.ttf`/`.otf` import.
  - `Motions.kt`: `fade`, `slide-left/right/up/down`, `push-left/right/up/down`, `wipe-left/right/up/down`, `clock-wipe`, directional zoom blur.

### B. Klipp `0.23.0-alpha.15` (Live Portrait Inspection + `dev-0.23` Code)
- **Portrait Ergonomics (`Shell.kt`, `App.kt`)**:
  - Top bar (`Projects | Edit / Inspector | Export`), Stage Monitor + slim vertical Stereo `Audio level` meter, compact transport & timeline tools, roomy `V`/`A` timeline, and thumb-reachable bottom dock.
- **Immersive Fullscreen & UI Scaling (`Appearance.kt`, `Settings.kt`, `Theme.kt`)**:
  - `UiLook.applyBars`: `WindowCompat.getInsetsController` + `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` + `hide(Type.systemBars())` hides status/battery & nav bars edge-to-edge while preserving `displayCutout` top clearance via `safeArea()`, plus `100% / 90% / 80%` UI scaling via `LocalDensity` & `LocalConfiguration`.
- **Sound Library, Audio Console, Edge `+` Transitions & Export**:
  - On-demand downloadable CC0 `SimpleSounds` packs + `Text-to-Speech`, Audio Mixer (`A1..An + Mix`, EQ, Compressor, Hard Limiter, Pitch, Delay, `-14 / -16 LUFS` w/ `-1 dBTP`, Ducking), between-clip `+` `EdgeTransition`, `Whisper` on-demand captions, `H.264 / HEVC / AV1` (`8/10-bit`, `HLG`), and opt-in `McpBridge`.

---

## 3. UI/UX Redesign Architecture (Portrait + Landscape Parity)

Concept Board: [frameforge_redesign_concept.jpg](assets/frameforge_redesign_concept.jpg)

1. **Responsive Mode-Aware Shell (`VideoEditorScreen.kt`)**:
   - **Portrait Mode (`maxWidth < maxHeight`) — Klipp + AbsentMotion Hybrid**:
     - **Top Bar**: `Back` | Project title + specs | `Edit / Inspector` mode pill | `Undo / Redo` | `Save` | `Settings` gear | Coral `Export`.
     - **Upper Stage**: Live composited preview (`VideoPreviewStage`) + slim right-side vertical `StereoLevelMeterBar` & quick Voiceover Mic button.
     - **Middle Transport & Tool Strip**: Compact Play/Pause/Step/Loop/Timecode + Select/Razor/Snap/Grid/Box/Fit/Split/Dup/Keyframe/Delete/Ripple controls (backed **only** by real existing handlers — zero dead stubs).
     - **Multi-Track Canvas**: `VideoTimelinePanel` (`V1..Vn`, `A1..An` with `+ V-Track` / `+ Audio`).
     - **Bottom Adaptive Dock**: Thumb-reachable tab dock (`Media | Audio | Sticker | Inspect`) + compact clip-selection quick action bar when a clip is selected.
   - **Landscape Mode (`maxWidth >= maxHeight`)**:
     - Preserves FrameForge's 4-zone pro layout (Left Rail + Stereo Meter | Preview Stage + Transport + Multi-Track Timeline | Right Context Drawer + Rail).

---

## 4. Phased Implementation Plan (Zero Regressions, Modular Packages)

Every phase adds **dedicated modules + dedicated unit/device tests** (`FrameForgeUnitTest.kt` remains frozen; `StudioViewModel.kt` changes stay minimal):

### Phase 5A — Adaptive Portrait/Landscape Shell & Real-Only Studio Settings (`1 commit`)
- **Baseline & Reinstall**: Reinstall `com.rengoku.frameforge` debug APK (`4ac008e`) on tablet `4345952c` and confirm clean Portrait (`1840×2880`) + Landscape launch.
- **Responsive Shell**: Build Portrait + Landscape adaptive layout in `VideoEditorScreen.kt`, `VideoEditorSidePanels.kt`, and `VideoEditorModels.kt` wiring **only** real existing handlers (0 dead stubs).
- **Real-Only Studio Settings (`ui/settings/StudioSettingsSheet.kt`, `ui/settings/StudioAppearance.kt`)**:
  - **Immersive Fullscreen** (hides status/battery & navigation bars edge-to-edge via `WindowInsetsControllerCompat` + `displayCutout` safe padding), **UI Scale** (`100% / 90% / 80%`), **Keep Screen On** (`FLAG_KEEP_SCREEN_ON`), **Hardware Diagnostics / Re-scan** (`HardwareDiagnosticsDialog`), and **Crash Tombstones & Runtime Logs** (`ThermalAndStallMonitor` + `A2LogsModal`).
  - **Zero placebo toggles** (no `FFamp`, `Auto/OpenGL backend`, or `50K/100K 3D polygon detail`).
  - **No R8 / ABI splitting in Phase 5A**.

### Phase 5B — Dual 30-Track Stress Test, Active-Window Pool, Group/Merge & Between-Clip `+` Transitions
- Run a **two-part 30-track stress test** on `4345952c` first: (a) 30 staggered tracks (1–3 active at playhead) and (b) stacked simultaneous video clips — measure FPS & `MediaCodec` errors.
- Implement active-window decoder pool, frozen-thumbnail fallback, **Group / Merge** flatten, `klipp`'s `OverlaySettings` Java default-method forwarding fix (`329107d3`), and between-clip **`+` transitions** (`Cross Dissolve`, `Slide`, `Push`, `Wipe`, `Clock Wipe`, `Zoom Blur`, `Constant Power`) live + in `Media3ExportEngine`.

### Phase 5C — Text / Lower Thirds + `FontLibrary`, Shapes, Pen Tool & Freehand Brush
- Text & Lower Thirds presets + `FontLibrary` (system fonts + custom `.ttf`/`.otf` SAF import).
- Parametric Shapes (`ShapeCatalog`), Bezier Pen Tool, and Freehand Brush directly onto video tracks.

### Phase 5D — Audio Console, DSP Rack, LUFS Normalization, Ducking & On-Demand Sound Library
- Audio mode mixer faders (`A1..An + Master`), Mute/Solo, `3-Band Parametric EQ`, `Dynamics Compressor`, `Hard Limiter`, `Delay`, `Pitch Shift`.
- `-14 / -16 LUFS` loudness pass w/ `-1 dBTP` true-peak limiter + Auto-Ducking.
- On-demand CC0 Sound Library (`filesDir/sound_packs/`, zero APK bloat) + Android `TextToSpeech` to timeline WAV.

### Phase 5E — Full Export Studio, AGSL Effects & 2.5D Multiplane Camera/Layers
- **Export Studio**: Hardware-gated via `HardwareProfile` (`H.264 / HEVC / AV1`, `8/10-bit / HLG`, quality presets, custom Mbps, AAC/PCM).
- **AGSL `RuntimeShader` Effects** (`CinematicShaderPipeline` live + `Media3ExportEngine`).
- **2.5D Multiplane Camera & Layers**: Wire `cinema/Multiplane3DModels.kt` & `LightSourceGizmo` (`Z-depth`, `rotX/rotY/rotZ`, perspective parallax) separately from true 3D `.obj`/`.glb` meshes.

### Phase 5F (Optional / Final) — True 3D Renderer, On-Demand AI, Loopback Dev Bridge & Release R8
- True `.obj`/`.glb` 3D renderer + lighting (GLES3 / Filament).
- On-demand downloadable Whisper captions & cutout packs (zero APK bloat).
- Opt-in **loopback-only (`127.0.0.1` via `adb forward`)** Developer Agent Bridge (off by default in Developer Settings).
- Verified release `isMinifyEnabled = true` + `isShrinkResources = true` + `arm64-v8a` ABI split (`~10–16 MB` realistic target).
