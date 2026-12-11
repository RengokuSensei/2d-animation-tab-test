# FrameForge Video Editor — Cross-App Audit, UI/UX Redesign & Parity Plan

> **Audit Date**: `2026-12-11`
> **Tested Device**: `4345952c` (`Brave Ark`, Android 16 / API 36, Portrait `1840×2880` & Landscape `2880×1840`)
> **Base Commit**: `4ac008e` (`2d-animation-tab-test`, `main`)
> **Apps Audited Live on Tablet & Source**:
> 1. **AbsentMotion `5.5.4`** (`app.absentmotion`, `Apache-2.0`, `70 MB` APK)
> 2. **Klipp `0.23.0-alpha.15`** (`se.gendut.klipp`, `GPL-3.0-only`, `107 MB` APK)
> 3. **Videomator `0.7.0`** (`org.videomator`, `AGPL-3.0-only`, `1.8 MB` APK)

---

## 1. Why These Options Weren't Integrated Into FrameForge Yet

1. **Strict Gated Phasing (`Day 1 -> Day 4`)**: Work paused right after **Truth Pass (`4ac008e`)** before **Day 5** (Vector/Shapes/Pen/Text/Transitions/Effects) and **Day 6** (Full Export Studio, AGSL Shaders, On-Demand AI) had begun.
2. **Untapped Code Locations Across Clones**:
   - In `AbsentMotion`, only `android/src/main/kotlin/` had been indexed initially — its core editor UI (`189` Compose files), tools (`20` files), fonts (`6` files), effects catalog, model (`CameraRig`, `Motions`, `SvgImport`), and C++/OpenGL/FFamp core (`shared/cpp/` including `pieces3d.cpp`, `camera.cpp`, `scene.cpp`, `particles.cpp`) live in `AbsentMotion/shared/`.
   - In `klipp`, the local mirror sat at `v0.22.2` (`main`), whereas your installed APK (`0.23.0-alpha.15`, `origin/dev-0.23`) added edge `+` transitions (`EdgeTransition.kt`), `-14 / -16 LUFS` loudness limiting, 5.1 continuous mix, `OverlaySettings` Java default-method forwarding (`329107d3`), CC0 `SimpleSounds` packs + TTS, `Whisper` auto-captions, `AV1 / HLG / 10-bit` export, `UiLook.immersive` fullscreen bar hiding (`Appearance.kt`), and `McpBridge.kt` ("let computer control Klipp").
3. **APK Weight & Licensing**:
   - `Videomator` stays **`1.8 MB`** because it ships **zero bundled `.so` native engines or AI weights** and uses Android's built-in `MediaCodec`/`MediaExtractor`/`MediaMuxer`/`AudioRecord` + slim Compose UI.
   - `FrameForge`'s debug build (`~24 MB`) includes `44 MB` uncompressed debug DEX + `Media3` + `androidx.compose.material:material-icons-extended` + dual-ABI `libframeforge.so` (`arm64-v8a` `947 KB` + `x86_64` `908 KB`) + `isMinifyEnabled = false` on release. Keeping heavy AI models & CC0 sound packs **on-demand downloadable** (never bundled into base APK) and enabling R8/resource shrinking + ABI splits keeps FrameForge fast and compact.
   - `FrameForge` is `AGPL-3.0-only`: `AbsentMotion` (`Apache-2.0`) and `Videomator` (`AGPL-3.0-only`) integrate cleanly with proper `NOTICE` attribution; `Klipp` (`GPL-3.0-only`) concepts/UI patterns should be cleanly reimplemented in Kotlin/Media3 (avoiding direct copy-paste of GPL-only code or vendoring forked `third_party/media3-*`).

---

## 2. Live Tablet Audit (`4345952c`) + Repository Capability Matrix

### A. AbsentMotion `5.5.4` (Live Portrait Inspection + `shared/` Code)
- **Portrait Ergonomics (`ref_absent_in_editor_p.png`, `ref_absent_clip_panel_p.png`)**:
  - Top bar (`Back | Project Title | Project Settings | Export`), upper Stage Monitor, single-row centered transport (`Undo | Redo | SkipBack | Play | SkipFwd | Copy/Paste | Preview Mode`) with centered ruler (`00:00:00`), ultra-dense track stack (`~35dp` rows with eye/lock/mini-thumb on left & reorder grip `≡` on right), and floating `+` FAB at bottom right.
  - **Why 30+ tracks stayed smooth (`logcat`: `c2.qti.vp9.decoder` + `FFamp` + `Group 5`)**: Instead of mounting dozens of independent `ExoPlayer` views, AbsentMotion composites active layers onto a **single GL FBO pass** using an active-window decoder pool AND allows **Track Grouping / Merge (`Empty Group`, `Merge.kt`)** so stacked clips collapse cleanly.
- **Rich `+ Add Layer` & `Object / Asset` (`ref_absent_add_p.png`, `ref_absent_object_p.png`)**:
  - Tabs: `Shape` (30+ parametric geometric & badge shapes), `Media`, `Audio`, **`Object / Asset`** (`Camera`, `Light`, `Null`, `Empty Group`, `Asset/Project`, `Import SVG`, `3D Model`, `Text to Speech`), `Template`, `Tools` (`Compress`, `Trim`, `Extract Audio`, `GIF`, `Merge`, `Video Downloader`, `Enhance Image`, `Convert Image`, `Alight Motion importer`, `Send between devices`).
  - Pinned vertical right strip inside `+` sheet: **`Freehand Brush`**, **`Pen Tool`**, **`Text`**, **`Captions`**.
- **Clip Selection Context Dock (`ref_absent_clip_panel_p.png`)**:
  - Quick row: `Speed | Trim Start | Split | Trim End | Volume`.
  - Swipeable 4×2 grid: `Fill & Color`, `Frame & Shadow`, `Opacity`, `Frame`, `Transform`, `Edit Group`, `Presets`, `Effects` (+ page 2 `3D`, `Blending`, `Camera / Animation`), plus preview `Animate` button & top `Link to parent`.
- **Fonts, Transitions & Advanced Settings**:
  - `FontLibrary.kt`: system fonts, Google Fonts catalog, custom `.ttf`/`.otf` SFNT import (`Typeface.Builder` check).
  - `Motions.kt`: `fade`, `slide-left/right/up/down`, `push-left/right/up/down`, `wipe-left/right/up/down`, `clock-wipe`, directional zoom blur.
  - `Settings -> Advanced`: `High-detail 3D models (50K -> 100K tris)`, `Graphics backend (Automatic / OpenGL)`, `Media engine (Standard / FFamp)`, `Playback Resampling (Low / High / Ultra)`.

### B. Klipp `0.23.0-alpha.15` (Live Portrait Inspection + `origin/dev-0.23` Code)
- **Portrait Ergonomics (`ref_klipp_home_p.png`)**:
  - Top bar (`Projects` | **`Edit | Color | Audio`** mode pill | `Export`), spacious Stage Monitor with slim right-side vertical Stereo `Audio level` meter, 2-row controls (Row 1: `Loop | Prev/Next Frame | Prev/Play/Next Edit | Timecode`; Row 2: `Move/Tool` dropdown + `Transcript | Snap | Link | Marker | Modes | Settings`), roomy `V3..V1` + `A1..A3` + `+V/+A` timeline, and thumb-reachable bottom bar (`Undo/Redo | Media | Sounds | Title | Captions | Record`).
- **Sound Library & Audio Console (`ref_klipp_sounds_p.png`, Audio Tab)**:
  - **Sound Library**: On-demand downloadable CC0 packs (`BigSoundBank` & `Kenney`: Whooshes & Transitions, Social & UI, Comedy, Accents & Hits, Impact, Interface, Sci-Fi, Digital, Music Jingles) + `Text-to-Speech` tab.
  - **Audio Mode**: Dedicated `Mixer` (`A1..A3 + Mix` faders, M/S, dB readouts), **`Effects`** (`AudioFxCatalog`: `Denoise`, `Speech Enhance`, `Parametric EQ`, `Compressor`, `Hard Limiter`, `Pitch Shifter`, `Delay`, `Chorus`), **`Loudness`** (`-14 / -16 LUFS` target w/ `-1 dBTP` true-peak limiter), and **`Ducking`**.
- **Titles, Captions & Edge `+` Transitions**:
  - **Title**: `Free text` & `Lower third` templates + multi-font look editor.
  - **Captions**: `Write`, `From speech` (on-demand downloadable `Whisper small.en 190 MB` — Fast/Balanced/Best + 100 languages), `Style`, SRT import/export.
  - **Between-Clip `+` Transition (`EdgeTransition.kt`)**: Small `+` cross rendered between two touching clips; tapping opens `Cross Dissolve` / `Constant Power` + directional transitions in a single undoable operation.
- **Settings, Export & Developer Bridge**:
  - **Fullscreen Immersive (`Appearance.kt` -> `UiLook.applyBars`)**: `WindowCompat.getInsetsController` + `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` + `hide(Type.systemBars())` hides status/battery & nav bars edge-to-edge + UI scale (`1.0 / 0.9 / 0.8`) + Accent Color.
  - **Export (`Export.kt` / `ExportUi.kt`)**: Codecs `H.264 / HEVC / AV1`, bit depth `8-bit / 10-bit`, `SDR / HLG Rec.2100 / HDR`, resolution (`720p..4K`), FPS (`project / 24..60`), custom Mbps, CBR/VBR, audio codec & bitrate.
  - **Developer Options (`McpBridge.kt`)**: User-toggled JSON-RPC companion bridge (`"Let computer control FrameForge"`).

---

## 3. UI/UX Redesign Architecture (Portrait + Landscape Parity)

Concept Board: Generated via Nano Banana (`image-generator`) -> [frameforge_redesign_concept_1796956756764.jpg](file:///home/aditya/.gemini/antigravity/brain/455b9b8b-33f6-433c-8692-bd073a597e50/frameforge_redesign_concept_1796956756764.jpg).

1. **Responsive Mode-Aware Shell (`VideoEditorScreen.kt`)**:
   - **Portrait Mode (`maxWidth < maxHeight`) — Klipp + AbsentMotion Hybrid**:
     - **Top Bar**: `Home` | `Edit | Color | Audio` mode switcher | `Undo / Redo` | `Settings` gear | Coral `Export`.
     - **Upper Stage (`~38-42%`)**: Live composited preview + right vertical Stereo L/R dBFS meter + floating `3D Orbit / Camera` & `Animate` pills.
     - **Middle Transport & Edit Strip**: Compact single transport row (`Loop | Prev/Next | Play | Split/Dup/Ripple | Timecode`) + slim tool row (`Select/Razor/Box` | `Snap` | `Add +V/+A` | `Merge` | `Zoom`).
     - **Multi-Track Canvas**: Compact `38.dp` track lanes (`V1..Vn`, `A1..An`) supporting 30+ tracks smoothly via active-window decoding + **between-clip `+` Transition badges** on touching edges + left compact Eye/Mute/Lock icons.
     - **Bottom Adaptive Dock**:
       - *Nothing Selected*: Klipp-style dock (`Media | Sounds | Text | Captions | Objects | Brush/Pen | FX | Tools`).
       - *Clip Selected*: AbsentMotion-style quick strip (`Speed | Trim In | Split | Trim Out | Volume/Gain`) + 4×2 grid (`Transform`, `Effects`, `3D Layer`, `Animation`, `Color/Blend`, `Border/Shadow`, `Fonts/Text`, `Presets`) opening the clean curve/param sheet on tap.
   - **Landscape Mode (`maxWidth >= maxHeight`)**:
     - Preserves our FrameForge 4-zone pro layout (Left Rail + Meter | Monitor + Multi-Track Timeline w/ `+` Transition badges & Group Merge | Right Context Drawer + `Edit | Color | Audio` sub-views).

---

## 4. Phased Implementation Plan (Zero Regressions, Modular Packages)

Every phase adds **dedicated modules + dedicated unit/device tests** (`FrameForgeUnitTest.kt` remains frozen; `StudioViewModel.kt` stays slim via controllers):

### Phase 5A — Shell Redesign, Fullscreen Settings & APK Slimming (`1 commit`)
- Responsive Portrait/Landscape Video Editor layout following `frameforge_redesign_concept.png`.
- **Settings Sheet (`ui/settings/StudioSettingsSheet.kt`)**: Fullscreen edge-to-edge battery/status-bar toggle (`WindowInsetsControllerCompat`), UI scale, Accent theme, Advanced (`Preview quality`, `Hardware decoder cap`, `Audio resampling`, `Crash Logs / ApplicationExitInfo`).
- **Gradle Release Optimization**: Enable ABI splits (`arm64-v8a` for tablet release), `isMinifyEnabled = true`, `isShrinkResources = true` (bringing release binary closer to Videomator/KMP efficiency without sacrificing Media3/Rust).

### Phase 5B — 30+ Track Scalability, Track Merge & Between-Clip `+` Transitions (`1 commit`)
- **Active-Window Decoder Pool + Track Grouping / Merge (`NleTimelineEngine.mergeClipsToGroup` / flatten)** inside `MultiTrackPreviewController` so adding 30+ tracks uses bounded hardware decoders (active-at-playhead + `VideoFilmstripCache` fallback) with smooth scrubbing.
- **Media3 Overlay Delegation Fix (from Klipp `329107d3`)**: Wrap/forward every `OverlaySettings` getter explicitly on custom `TimedStickerBitmapOverlay` / layer overlays so scale/rotation/opacity/blend never drop on Media3 Transformer.
- **Edge `+` Transition Flow (`motion/TransitionEngine.kt`)**: Detect touching clip boundaries (`clipA.timelineEndMs == clipB.timelineStartMs`), show clickable `+` pill on timeline, open Transition picker (`Cross Dissolve`, `Slide L/R/U/D`, `Push L/R/U/D`, `Wipe L/R/U/D`, `Clock Wipe`, `Zoom Blur`, Audio `Constant Power`), wire in both Compose/GL preview and `Media3ExportEngine`.

### Phase 5C — Objects, 3D Layer, Camera, Lights, Pen Tool, Brush & Multi-Fonts (`1-2 commits`)
- **`+ Object / Asset` Creation Panel**:
  - **Camera Layer** (wired to existing `cinema/VirtualCamera3D`: keyframable truck/pedestal/dolly/pan/tilt/roll/FOV).
  - **Light Layer** (wired to `cinema/LightSourceGizmo`: directional/point rim light & shadow overlay).
  - **3D Layer Transform** (wired to `MultiplaneLayer3D`: per-clip `posZ`, `rotX/Y/Z` pitch/yaw/roll + perspective projection matrix in preview & Media3 `MatrixTransformation`) + basic OBJ/primitive 3D model card renderer.
  - **Shapes (`ShapeCatalog`)**, **Pen Tool (Bezier SVG paths reusing Glaxnimate cusp/smooth/symmetric editor)**, and **Freehand Brush on Video Track** (draw directly onto timeline overlay PNG stickers!).
  - **Text, Lower Thirds & `FontLibrary`**: System font enumeration, built-in typographic presets, custom `.ttf`/`.otf` import via SAF, keyframable text styling (`Fill`, `Border`, `Shadow`).

### Phase 5D — Pro Audio Mixer, DSP Rack, LUFS Normalization, Ducking & Sound Library (`1 commit`)
- **Audio Mode Tab**: Vertical track faders (`A1..An + Master`), Mute/Solo, live stereo peak meter, `LUFS -14 / -16` loudness pass w/ `-1 dBTP` true-peak limiter, and `Auto-Ducking` (ducks BGM track under Voiceover segments).
- **Audio Effects Processor Chain**: Port real-time `Media3` `BaseAudioProcessor` filters (`3-Band Parametric EQ`, `Dynamics Compressor`, `Hard Limiter`, `Delay`, `Pitch Shift`).
- **On-Demand CC0 Sound Library + TTS (`audio/SoundLibraryManager.kt`)**: Manifest-driven CC0 SFX pack downloader (stored in `filesDir/sound_packs/`, zero APK bloat) + Android `TextToSpeech` synthesizer saved directly as timeline WAV clips.

### Phase 5E — Advanced Export Studio (`H.264 / HEVC / AV1`), AGSL Effects, AI & Dev Companion (`1-2 commits`)
- **Export Studio (`ui/videoeditor/VideoExportDialog.kt`)**: Full Klipp/AbsentMotion export sheet probing `MediaCodecList`: `H.264`, `HEVC`, `AV1`, `720p/1080p/1440p/4K`, `12..60fps`, `8-bit SDR / 10-bit / HLG`, Quality presets (`Compatible / Balanced / Best`) + custom Mbps slider, audio codec (`AAC / PCM`) + bitrate (`128..320 kbps`), size estimate, and `In..Out` trim export.
- **AGSL Shader Effect Browser (`RuntimeShader` API 33+ & GL fallback)**: Blur, Glow, Halation, Vignette, Chromatic Aberration, Glitch, Light Sweep, Film Grain (`CinematicShaderPipeline`), applied live & in `Media3ExportEngine`.
- **On-Demand AI Pack Downloader & Developer Bridge**: User-initiated downloads for local Speech-to-Captions (`Whisper`) & Background Cutout (zero base APK bloat), plus opt-in `FrameForgeCompanionBridge` JSON-RPC localhost server under Developer Settings.
