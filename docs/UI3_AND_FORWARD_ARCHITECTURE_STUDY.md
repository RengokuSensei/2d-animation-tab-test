# FrameForge Architectural Audit, Open-Source Reference Study & Conflict-Free Roadmap (UI-3 -> Days 4-6)

> **Date**: `2026-12-10`  
> **Baseline Commit**: `96ac075` (`main`, UI-1 + UI-2A + UI-2B complete: `69/69` JVM unit tests, `5/5` `Media3ExportDeviceTest` on `medium_tablet` AVD, `COLD` launch `2679 ms`, zero crashes)  
> **Codebase Size**: `52,072` lines across `app/src/main` (`.kt` + `.rs`)  
> **Project License**: `AGPL-3.0-only` (all new code written natively in Android Kotlin / Jetpack Compose / `androidx.media3`)

---

## 1. Current Project Health & Code Conflict Hotspots

Before building **Milestone UI-3 (Minimalist 2D Painting & Cel Studio)** and **Days 4-6 (Motion Graph, Vector Pen & Shapes, AGSL Shaders & Export Matrix)**, a direct inspection of FrameForge's active source tree identified **6 concrete structural risks** that would otherwise trigger merge conflicts, OOM spikes, or rewrites:

### Risk 1: Monolithic `StudioViewModel.kt` (`3,342` lines)
- **Observed Coupling**: A single `AndroidViewModel` owns Home project I/O, PDF rendering, Excalidraw modal, stroke drawing + 30-step project cloning, IK bone solving, VFX/velocity/color grading dialogs, UI-2A NLE tracks/stickers, UI-2B audio tracks/`MicRecorder`, and MP4/GIF exports.
- **Danger**: Adding UI-3 layers/fills/symmetry/eyedropper + Day 4-6 curve/vector/shader actions directly inside `StudioViewModel.kt` guarantees recomposition churn (`_project.value = ...` invalidates unrelated UI screens) and merge fragility.
- **Fix (Incremental Delegation, Zero API Break)**: Keep `StudioViewModel` public `StateFlow`s and methods stable so `VideoEditorScreen`, `HomeNavHost`, and all `69` tests keep compiling untouched, while extracting focused controllers under `painting/` and `videoeditor/` (`PaintingController`, `ColorDiscState`, `LayerSandwichCache`) that `StudioViewModel` delegates to.

### Risk 2: Whole-Project `pushHistory()` Cloning (`30` snapshots in RAM)
- **Observed Pattern** (`StudioViewModel.kt:454`): Every completed stroke calls `undoStack.push(_project.value)`, retaining up to 30 full copies of `AnimationProject` (all frames × all layers × all `StrokePoint`s).
- **Danger**: As Paint projects grow (many frames + high-density stylus batches + fill regions), cloning full project snapshots inflates GC pauses and causes lag spikes on pen lift.
- **Fix**: Keep lightweight undo/redo compatibility while scoping per-stroke/per-fill edits cleanly to `(frameIndex, layerId)` deltas (`celStrokesSnapshot`) instead of duplicating multi-track video/audio/bone trees during drawing.

### Risk 3: `DrawingEngine.compositeFrame` Bitmap Thrash & Eraser Layer Leak
- **Observed Bug 1** (`DrawingEngine.kt:448-460`): When `layer.opacity < 0.999f || mode != null`, `compositeFrame` allocates `Bitmap.createBitmap(width, height, ARGB_8888)` (`~8 MB` per layer at 1080p!) inside the render loop and recycles it immediately. When `opacity >= 0.999f && mode == NORMAL`, strokes draw directly onto the shared background canvas — so `ToolType.ERASER` (`PorterDuff.Mode.CLEAR` at `DrawingEngine.kt:79`) on an upper layer **punches black holes through lower layers, Video Underlays, and Paper**.
- **Observed Bug 2** (`StudioCanvas.kt:699-741`): Live canvas rendering redraws **every stroke of every visible layer** on every 120Hz/144Hz pointer move, and does **not** isolate layers for `layer.opacity`, `layer.blendMode`, or `layer.isAlphaLocked`.
- **Fix (`BangniDraw` `SandwichCache` + `BufferMode.Max`)**: Cache `(BelowLayersBitmap, ActiveLayerBitmap, AboveLayersBitmap)` + per-layer `saveLayer`/`SRC_ATOP` isolation. During live pen drawing, only recomposite `Below -> (Active ⊕ LiveStroke) -> Above` (constant `3` blits regardless of layer count!) and isolate `ERASER` / `SOFT_ERASER` strictly within the active layer's alpha channel.

### Risk 4: Unconnected `ToolType.FILL` (`DrawingEngine.floodFill` Has Zero Callers)
- **Observed Gap** (`DrawingEngine.kt:660-710`): `DrawingModels.kt` declares `ToolType.FILL ("ColorDrop")`, and `DrawingEngine.floodFill` uses a 4-neighbor BFS allocating `w * h` `IntArray` + `BooleanArray` (`~10 MB` at 1080p), yet **nothing invokes it**, it has **no Close-Gap bridging**, and fills have **no persistent representation** inside `DrawingStroke` / `DrawingCel`.
- **Fix**: Replace naive pixel-by-pixel BFS with a **Scanline Flood Fill + configurable Close-Gap morphological closure (`0..6 px`)** (`Simurgh` + `ImageToolbox` pattern), returning compact serialized scanline/contour runs stored as a vector fill item in `DrawingStroke` (`isClosedFill = true` / contour points) so fills survive `.ffproj` save/load, undo/redo, onion skinning, and `1080p`/`4K` export cleanly.

### Risk 5: Palette, Color Disc & Brush Data Reuse Across `UI-1` / `UI-2` / `UI-3`
- **Danger**: Building a color wheel only inside `ui/painting/` forces rewriting color pickers again on Day 5 (Shape/Text color in `VideoEditorScreen`) and Home custom background (`NewProjectWizardDialog`).
- **Fix**: Put a single shared Compose `StudioColorDiscPanel` (HSV ring + brightness/saturation box + harmony swatches + alpha slider + hex field) under `ui/components/` before UI-3 layout work begins.

### Risk 6: Schema Compatibility With Day 4 (Keyframes/Curves) & Day 5 (Vector Pen / Shapes)
- **Rule**: Keep `schemaVersion = 3` cleanly additive using optional JSON defaults! Never break `videoTracks` / `audioTracks` (UI-2A/UI-2B) or legacy v1/v2 `cels`/`layers` migration.
- Reserve clean optional defaults in `DrawingModels` / `NleModels` for Day 5 Bézier vector paths (`VectorNode`: `anchorX/Y`, `inX/Y`, `outX/Y`, `nodeType = SMOOTH | SYMMETRIC | CUSP`) so Glaxnimate-style vector pen strokes serialize cleanly alongside raster strokes.

---

## 2. Studied Open-Source Reference Repositories & Desktop Benchmarks

All Android reference clones are stored outside FrameForge's git tree under `/mnt/adi/mega project/07_reference_footage_organized/` alongside our existing video editor upstreams (`AbsentMotion`, `klipp`, `videomator`).

### A. Newly Cloned & Inspected Android Drawing / Painting Repos (`android_drawing_references/`)

| Repo & Local Path | License | Stack | Verified Remarkable Techniques to Port |
| :--- | :--- | :--- | :--- |
| **[android/cahier](https://github.com/android/cahier.git)**<br>`android_drawing_references/cahier` | `Apache-2.0` | Kotlin, Compose, Material 3, **`androidx.ink`** | Official Google sample for tablet stylus apps. Demonstrates low-latency wet-stroke separation (`InProgressStrokes` over dry `CanvasStrokeRenderer` in `DrawingSurface.kt`), hover/drag focus ergonomics, and clean adaptive tablet toolbars. |
| **[L-K-M/BangniDraw](https://github.com/L-K-M/BangniDraw.git)**<br>`android_drawing_references/bangnidraw` | `Unlicense` | Kotlin, OpenGL ES 3.0, Pure-JVM `engine-core` | Gold-standard mobile paint architecture: **`SandwichCache`** (`Below -> Active ⊕ Stroke -> Above`), **`LayerEditPolicy`** cache invalidation table, **`StrokeBuffer`** (`BufferMode.Max` so semi-transparent dabs never build up opacity within one stroke & `ACTION_CANCEL` never soils the layer), **`StylusToolPolicy`** (eraser end + stylus barrel button override for temporary Eraser/Eyedropper), **`BrushPresets`** (curve mapping for pressure/velocity/tilt), and **`RotationSnap`** (angle hysteresis preventing paper twitch around 0°/90° + subtle haptic tick). |
| **[T8Rin/ImageToolbox](https://github.com/T8Rin/ImageToolbox.git)** (sparse: `feature/draw`, `color-tools`, `pick-color`, `core/ui`)<br>`android_drawing_references/imagetoolbox-draw` | `Apache-2.0` | Kotlin, Jetpack Compose | **`DrawRenderCache`** incremental stroke caching, **`FloodFill.performFloodFill(...) -> Path?`** converting scanline runs into a crisp reusable vector `Path` (scales cleanly to export resolution!), and rich Compose Color Harmonies / Shading / Eyedropper sheets. |
| **[Mohammad3125/SimurghPhotoEditor](https://github.com/Mohammad3125/SimurghPhotoEditor.git)**<br>`android_drawing_references/simurgh-photo-editor` | `MIT` | Kotlin | Clean **`FloodFillScanline`**, **`PenToolColorPainter`** + **`LassoColorPainter`** (both normal fill and inverse "cutout/mask" fill via `PorterDuff.Mode.DST_OUT`), and **`ColorDropper`** sampling. |
| **[FossifyOrg/Paint](https://github.com/FossifyOrg/Paint.git)**<br>`android_drawing_references/fossify-paint` | `GPL-3.0` | Kotlin, Clipper2 | **`FillRegion`** boolean path operations (Union/Difference/Intersection on vector contours) + clean `Svg` path parser/exporter and touch `EyeDropper`. |
| **[bearcraft-studios/tooncraft](https://github.com/bearcraft-studios/tooncraft.git)**<br>`android_drawing_references/tooncraft` | `MIT OR Apache-2.0` | Kotlin/Compose UI (`ui/`) + Rust `wgpu` engine | Best-in-class 2D animation tablet UI ergonomics matching Concept Board #4: compact left tool rail, floating top brush sliders (`SliderPreview`), collapsible `LayersPanel` with thumbnail diff cache (`version -> ImageBitmap`), **`PipetteLoupeOverlay`**, **`PathGizmoOverlay`** for Bezier handles, **`PageFlipWheelOverlay`** 3-finger frame flip, and **`EdgeSwipes`** safe margin handling. Also shows `.abr` / `.brush` / `.kpp` import parsing concepts. |
| **[SmartToolFactory/Compose-Drawing-App](https://github.com/SmartToolFactory/Compose-Drawing-App.git)**<br>`android_drawing_references/compose-drawing-app` | `MIT` | Kotlin, Jetpack Compose | Minimal reference for stacking immutable stroke `Path` + `Paint` metadata with Compose `MotionEvent` draw queues and clean Undo/Redo path restoration. |

### B. Editor Upstreams + Installed Desktop Benchmarks

| Reference | License | Key Ideas Applied to UI-3 -> Days 4-6 |
| :--- | :--- | :--- |
| **[AbsentMotion](https://github.com/Comett1225/AbsentMotion.git)** (`android_editor_references/AbsentMotion`) | `Apache-2.0` | **`SmartRegion`** (`SmartBrush.kt`: color-tolerance boundary flood -> smoothed contour paths), **`CustomBrush`** (`.zip` packaged JSON + `tip.png` + `texture.png` brush interchange), **`ShapeCatalog`** SVG primitives, **`SpeedCurvePanel`** (interactive Bezier easing graph), `CycleLoop`, `BoneDynamics`, and AGSL effect pack importer. |
| **Glaxnimate** `0.6.0` (installed: `org.kde.glaxnimate`) | `GPL-3.0-or-later` | Canonical 2D vector animation data model: Bezier vertices (`in/out` tangents, **Cusp / Smooth / Symmetric** corner constraints), hierarchical Groups -> Shapes -> `Fill` + `Stroke` + `TrimPath` modifiers, Alpha Matte / Blend Mode layer compositing, and clean SVG / Lottie structural interchange (`share/glaxnimate/glaxnimate/`). |
| **Kdenlive** `26.08.3` (installed: `org.kde.kdenlive`) & **`klipp`** | `GPL-3.0-only` | Track discipline (`V1..Vn` + `A1..An`, M/S/Lock, magnetic snap), `KnifeBack` swipe-down cut, `Modifier.magnifier` trim loupe, `MeterBallistics` (`-60..0 dBFS`, implemented in UI-2B), and LUT color wheels. |

---

## 3. Staged, Conflict-Free Implementation Plan Going Forward

### Phase A: Pre-UI-3 Guardrail & Engine Foundation (1 Focused Pass — Zero UI Breakage)
Before creating the new `ui/painting/` screens, land 4 clean internal upgrades that eliminate every risk above:
1. **`ui/components/StudioColorDisc.kt` (Shared Component)**: Build one Pro obsidian HSV Wheel + Square + Harmony Swatches + Hex input component reusable across `NewProjectWizardDialog`, `PaintingStudioScreen`, and `VideoEditorScreen`.
2. **`painting/LayerSandwichCache.kt` + `DrawingEngine` Isolation**:
   - Upgrade `DrawingEngine.compositeFrame(...)` to isolate EVERY visible layer cleanly (`canvas.saveLayer(...)` when needed instead of allocating `Bitmap.createBitmap` per layer/frame) and honor `isAlphaLocked` (`PorterDuff.Mode.SRC_ATOP`), `layer.opacity`, and `layer.blendMode`, so `Eraser` never leaks below the active layer.
   - Build `LayerSandwichCache` (`BangniDraw` pattern: `BelowBitmap`, `ActiveBitmap`, `AboveBitmap` + per-stroke `StrokeBuffer` with `BufferMode.Max` anti-buildup) for silky smooth 120Hz tablet drawing performance.
3. **`DrawingEngine.scanlineFloodFill(...)` + Close-Gap Fill Serialization**:
   - Port fast scanline flood fill (`Simurgh` / `ImageToolbox` pattern) with morphological **Close-Gap dilation (`0..6 px`)** on `EngineThreads.renderDispatcher`, storing compact closed contour/scanline runs in `DrawingStroke` (e.g., `isClosedFill: Boolean = false`, deserialized safely with default `false` in `ProjectStorage.kt`) so fills scale crisply to `1080p`/`4K` export and persist in `.ffproj`.
4. **`StylusPalmFilter` + Input Upgrades**:
   - Add `BangniDraw`'s **`StylusToolPolicy`** (stylus eraser end + barrel button override for temporary Eraser / Eyedropper) and **`RotationSnap`** (`0°/90°` hysteresis snap during 2-finger rotate, respecting `isCanvasLocked`).
   - Add **`PaintingController`** delegated from `StudioViewModel` with cel-scoped undo/redo deltas (`CelHistoryEntry`) for high-frequency brush work while preserving existing `StudioViewModel` APIs.

### Phase B: **Milestone UI-3 — Minimalist 2D Painting & Cel Studio (`ui/painting/`)**
- **Routing (`HomeNavHost.kt`)**: Switch `HomeScreenRoute.STUDIO_DRAW` cleanly to `PaintingStudioScreen` (keeping legacy `A2StudioScreen.kt` intact in the tree temporarily as an instant 1-line rollback fallback until all UI-3 device & JVM tests pass!).
- **Concept Board #4 Obsidian Layout (`>= 80%` Unobstructed Canvas)**:
  1. **Floating Top Minimal Bar**: Home, Project Title · FPS badge, compact primary tool switcher (`Brush` | `Eraser` | `Fill (Close-Gap)` | `Lasso` | `Smudge` | `Onion Skin` | `Shapes/Guide` | `Eyedropper`), Undo/Redo, Layers drawer toggle, PDF Ref toggle, Save, Coral **Export** (`ExportRouter` -> `Media3ExportEngine.exportDrawProjectWithUnderlay` when underlay exists or `Mp4Encoder`).
  2. **Left Edge Translucent Brush Pill** (`systemGestureExclusion()` protected): Vertical Size slider (`px`), vertical Opacity slider (`%`), Active Color Disc button (`StudioColorDisc`), quick Eyedropper / Symmetry Mirror toggles, plus `AbsentMotion`/`BangniDraw` Brush Preset picker popover (`Pencil`, `Studio Ink`, `Brush`, `Watercolor`, `Airbrush`, `Charcoal`, `Hard/Soft Eraser` with live stroke preview!).
  3. **Right Collapsible Layers & Reference Drawer**: Layer stack (`Rough`, `Line Art`, `Color`, `Underlay`) with live raster thumbnails (`version`-keyed like `ToonCraft`), Blend Mode selector, Opacity slider, Alpha Lock (`SRC_ATOP`), Lock, Eye Visibility, Onion Pin, Merge Down/Clear, and real `PdfEngine` reference drawer (`nextPage`/`prevPage`/`Underlay ↔ Overlay`).
  4. **Bottom Slim Foldable Flipbook Cel Bar** (with `navigationBarsPadding()`): Play/Loop, Onion Skin `-2..+2` quick pill, `+ Cel`, `Duplicate`, `Hold Duration`, horizontal `F1..Fn` rendered cel thumbnails with live playhead highlight, plus **2-finger tap Undo / 3-finger tap Redo / tap+hold Eyedropper loupe (`PipetteLoupeOverlay`)** and auto-hiding panels while actively drawing under `StylusPalmFilter`!

### Phase C: **Days 4-6 Integration Schedule (Cleanly Layered, Zero Rewrites)**
- **Day 4 — Pro Motion Inspector & Keyframe Engine (`AbsentMotion`)**:
  - Port interactive Cubic Bezier Velocity & Value Graph Editor + Dope Sheet + Diamond Keyframes (`Scale / Pos / Rotation / Opacity`), `CycleLoop`, and `BoneDynamics` into `VideoEditorScreen` (`INSPECT` / `Inspector` top toggle) + `NleTransform` tracks (`NleKeyframedTransform`), rendering smoothly in both `VideoPreviewStage` and `Media3ExportEngine`.
- **Day 5 — Precision Vector Pen, SVG Shape Catalog, Text & Touch NLE Polish (`Glaxnimate` + `AbsentMotion` + `klipp`)**:
  - Add Glaxnimate-style **Cubic Bezier Pen & Node Editor** (`ToonCraft` `PathGizmoOverlay` + `Cusp/Smooth/Symmetric` tangents) + `AbsentMotion` **`ShapeCatalog`** + Styled **Text / Captions** usable BOTH on `DrawingLayer` vector layers (in UI-3) AND as crisp animated `NleVisualClip` items (in UI-2!).
  - Add `klipp` **`KnifeBack`** swipe-down timeline cut with cancel + **`Modifier.magnifier`** trim loupe in `VideoTimelinePanel.kt`.
- **Day 6 — Export Studio Matrix (`3B-3`), AGSL `RuntimeShader` FX & Community Packs**:
  - Build shared `ExportStudioDialog` supporting **HEVC / H.264 / 4K / 60fps / GIF / PNG Sequence w/ Alpha** (`HardwareProfile`-gated), Android `RuntimeShader` AGSL FX pipeline (`API 33+` with `GlEffect` / `ColorMatrix` fallback), LUT color wheels (`klipp`), and HTTPS + SHA-256 + license-badged GitHub `AbsentMotion` Community Effect-Pack importer.

---

## 4. Verification Contract Per Milestone
Every stage above must clear **all 4 gates** before committing:
1. `gradle testDebugUnitTest` (JVM Robolectric unit tests expanding `69 -> 85+` across `SandwichCache`, `ScanlineFloodFill` Close-Gap, `StylusToolPolicy`, `RotationSnap`, `CubicBezier`, `Phase 3B-3` presets).
2. `gradle assembleDebug` clean build (`0` errors, verified APK).
3. `Media3ExportDeviceTest` on `medium_tablet` AVD (and physical tablet `4345952c` when reconnected), verifying rendered pixels + H.264/AAC tracks via `MediaMetadataRetriever` / `MediaExtractor`.
4. Cold launch check (`am start -W -S -n com.rengoku.frameforge/com.example.MainActivity`), `0` crashes in `logcat`, and clean AVD shutdown.
