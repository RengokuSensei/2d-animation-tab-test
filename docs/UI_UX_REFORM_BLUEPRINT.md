# FrameForge UI/UX & Studio Architecture Reform Blueprint

> **Created**: `2026-12-09`
> **Target Repository**: `2d-animation-tab-test` (`com.rengoku.frameforge`, `AGPL-3.0-only`)
> **Baseline Commit**: `44b8f32` (Phase 3B-1 GPU ExoPlayer Preview + Phase 3B-2A Media3 Transformer VIDEO Export verified on `4345952c`, 59/59 tests, CI green)
> **Upstreams Synthesized**:
> - **AbsentMotion** (`Apache-2.0`): Landscape tablet `DeskWorkspace` shell, `DeskLibraryRail`, `DeskMulti`, `Timeline` + `AudioTimeline`, `ShapeCatalog`, AGSL shaders, GitHub effect-pack importer, keyframes/easing curves.
> - **klipp** (`GPL-3.0-only`): `TrackDef` multi-track `V1..Vn` + `A1..An`, `KnifeBack` cancelable swipe-down cut, `Modifier.magnifier` trim loupe, `MeterBallistics` stereo LR dBFS bar, `systemGestureExclusion()`, magnetic snap, LUT color page.
> - **videomator** (`AGPL-3.0-only`): `WaveformPeaks` PCM peak bucketing, `MicRecorder` WAV voiceover, 50x pinch-zoom audio trim, gain/fades.

---

## 1. Visual Design System (`ui/theme/StudioTheme.kt`)

Replace inconsistent ad-hoc hex colors and cramped neon borders with a single pro obsidian palette optimized for Android OLED/LCD tablets under stylus use:
- **Canvas Void**: `#0D0F14` (outer chrome), `#131722` (panels & drawers), `#1A202E` (interactive buttons/fields), `#242B3D` (1dp structural hairline dividers).
- **Accents**:
  - **Primary / Active / Keyframe Coral**: `#E87148` (playhead, active rail tab, trim pill handles, Draw studio badge).
  - **Video / Timeline Track Blue-Violet**: `#6C7BFF` (Video mode badge, V-track accents, selected tool state).
  - **Audio / Waveform Spectrum**: Cyan `#38BDF8` (BGM / Stem tracks), Emerald `#34D399` (Voiceover tracks), Meter zones Green `#5BC27A` -> Yellow `#E2C15B` -> Red `#EF6461`.
- **Safe Margins & Touch Targets**: Minimum `44.dp` touch target on rail & transport controls, `navigationBarsPadding()` + bottom clearance above the Android gesture bar, `systemGestureExclusion()` on horizontal scrub/trim edge zones.

---

## 2. Three-Surface Studio Architecture (Incremental Milestones)

### Milestone UI-1: Reformed Home Hub, Search, Sidebar & Project Creator
- **Package**: `ui/theme/StudioTheme.kt`, `ui/home/HomeDashboardScreen.kt`, `ui/home/NewProjectWizardDialog.kt`.
- **Concept Board**: `ui_concept_home_wizard_1796806020478.jpg`.
- **Upgrades**:
  - Adaptive **Left Studio Navigation Rail** on tablet landscape (`>= 760dp` width) with mode filters (`All Projects`, `Drawing & Animation`, `Video Studio`), live **Quick Tools** strip (`Hardware Diagnostics`, `Batch Export` teaser, `New Paint`, `New Video`), and pinned **Hardware Readiness Pill** (`gpuTier · displayRefreshHz · max export fps · HEVC`) + Settings gear; responsive top header + filter pills on compact width.
  - Real-time **Search Projects** bar (`by name, mode, ratio`), mode-tinted dual Hero Create Cards (`+ New 2D Animation` vs `+ New Video Edit`), and upgraded Project Cards showing canvas thumbnail, mode/fps badge (`DRAW · 24fps` / `VIDEO · N Clips`), ratio + pixel resolution, duration (`mm:ss`), and delete control.
  - **Reformed Project Creation Modal**: visual wireframe aspect ratio tiles (`16:9`, `9:16`, `1:1`, `4:3`, `Custom`), FPS chips (`12/24/30/60`), duration/frame presets with live seconds preview, checkerboard transparency swatch, live `HardwareProfile` risk warning (never blocks user choice), and one-tap **Create Workspace >**.

### Milestone UI-2: Dedicated Pro Video & Motion Editor (`ui/videoeditor/`)
- **Concept Boards**: `ui_concept_video_editor_1796806017909.jpg` & `ui_concept_pro_inspector_1796806023057.jpg`.
- **Routing**: `HomeNavHost` routes `STUDIO_VIDEO` / `ProjectType.VIDEO` into `VideoEditorScreen` directly — stopping further feature growth inside legacy `A2StudioScreen.kt` (1,133 lines) / `A2TimelineDock.kt` (799 lines).
- **4-Zone Tablet Workspace**:
  1. **Top Studio Header**: Home button, Project title + `W × H · fps`, Mode pills (`Edit | Motion | Color | Audio | Deliver`), Undo/Redo, Settings, coral **Export** button -> `Media3ExportEngine` (`3B-2A`).
  2. **Left Viewport Rail + Stereo Audio Meter**:
     - Top tools: Grid / Safe margins, Magnetic Snap toggle, Pointer/Select, Razor cut (`KnifeBack`), Transform Box, Layers list toggle.
     - Bottom utils: Preview quality selector (`Full | Proxy | Fast Blur`), Timeline zoom (`- | 100% | +`), Undo/Redo.
     - Vertical **Stereo L/R dBFS Meter** (`klipp` `MeterBallistics`).
  3. **Center Stage Monitor + Transport + Unlimited Multi-Track Timeline**:
     - Unobstructed video preview with pinch-zoom/pan and direct on-stage transform bounding box for Drawing Stickers, Text, and Vector Shapes.
     - Crisp Transport bar: `00:02:18` timecode, `|◀`, step back, `▶ Play/Pause`, step forward, `▶|`, Split, Diamond Keyframe toggle, Record Mic, Loop, Audio Mute/Monitor slider.
     - **Unlimited Stackable Timeline (`V1..Vn` + `A1..An`)**:
       - Upgrades `AnimationModels` cleanly (backward-compatible `.ffproj` migration): supports multiple video/overlay tracks (`MediaClip`, `DrawingSticker`, `VectorShape`, `TextOverlay`) + multiple audio tracks (`Voiceover WAV`, `Imported MP3/AAC/WAV Music/SFX`) with `+ Add Video Track` / `+ Add Audio Track`.
       - Track headers on left with Eye visibility, Mute speaker, Lock toggle, and track type accent.
       - Clip bars show cached video frame filmstrips (`VideoThumbnailStrip`) and `WaveformPeaks` audio envelopes (`#38BDF8` / `#34D399`), pill trim handles, smooth horizontal pan + pinch zoom, and timecode ruler (`DeskRuler`).
  4. **Right Collapsible Drawer + Far-Right 10-Item Vertical Rail**:
     - Far-right rail: `Media`, `Audio` (**real SAF `audio/*` Import Audio + `MicRecorder` voiceover**), `Shape` (expandable geometric/custom vector library), `Text`, `Captions`, `Sticker` (Drawing Stickers), `FX / LUT` (AGSL/Color presets), `Freehand`, `Pen`, `Grade` / `Inspector` (Transform + Diamond Keyframes + Cubic Bezier Velocity Graph + Audio Gain/Fade/Speed-Pitch Lock).

### Milestone UI-3: Reformed 2D Painting & Cel Animation Studio (`ui/painting/`)
- **Concept Board**: `ui_concept_painting_studio_1796806017434.jpg`.
- **Ergonomics**: Procreate Dreams + ToonSquid + Glaxnimate clarity (`80%+` unobstructed canvas on Brave Ark tablet with `StylusPalmFilter` hover/multi-pointer protection).
- **Layout**:
  - **Minimal Top Floating Bar**: Home, Project Title · FPS, primary tools (`Brush | Eraser | Close-Gap Bucket Fill | Lasso | Vector Pen | Onion Skin | Color Wheel`), Undo/Redo, Layers toggle, **Export**.
  - **Left Edge Translucent Vertical Brush Pill**: Vertical Size slider (`px`), vertical Opacity slider (`%`), Active Color Disc (tap to open Copic/Wheel popover), quick Eyedropper button, Symmetry Mirror toggle.
  - **Right Collapsible Layers & Reference Drawer**: Layer stack (`Line Art`, `Flat Fill`, `Multiply Shadow`, `Video/PDF Underlay`) with thumbnails, blend mode pill, opacity slider, Lock, Alpha Lock, Eye toggle, and real `PdfEngine` reference viewer toggle.
  - **Bottom Slim Foldable Flipbook & Timeline Bar** (padded safely above Android gesture bar): Play/Loop, Onion Skin `-2/+2` quick range pill, `+ Cel` / `Hold / Duplicate`, horizontal `F1..Fn` rendered cel thumbnails with live blue playhead bar, plus an optional backing Dialogue/Video reference waveform row.

### Milestone Engine-3B2B & Multi-Track Sync
- **Phase 3B-2B**: Complete `DRAW` + Video Underlay animated per-frame cel compositing in `Media3ExportEngine` (`Background -> Underlay -> Cels`, `maxOf(6, ceil(outputFps / project.fps) + 2)` cache, deep-copy snapshot released in `finally`, `4345952c` device test + `ffprobe` + 9:16 pillar white test).
- **Phase 3B-3**: Full Export Studio Format Matrix (`H.264`, `HEVC`, `4K`, `60fps`, `GIF`, `PNG Sequence w/ Alpha`) wired cleanly into both Painting and Video workspaces.
- **Multi-Track Media3 Playback & Export**: Upgrade `ExoPlayerVideoRenderer` & `Media3ExportEngine` to mix multiple audio stems (`AudioTrackItem` WAV/MP3/AAC + gain/trim/fade) alongside layered `V1..Vn` + stickers + vector/text overlays on the single `Media3` clock.
