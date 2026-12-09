# FrameForge Multi-Track Schema & Studio Workspace Design Note (Pre-UI-2)

> **Status**: Phase 3B-2B complete & CI green (`255faef`, run `48279585451`, `61/61` unit tests, `2/2` device hardware exports on `4345952c`).  
> **Scope**: Architecture & migration spec **only** (zero UI-2 / UI-3 code written until approved).

---

## 1. Exact State of Project Tracks & Assets Today

| Subsystem | Current Implementation (`main @ 255faef`) | Persistence & Playback/Export Reality |
| :--- | :--- | :--- |
| **Video Track** | `AnimationProject.videoTrack: VideoRotoscopingTrack` ([AnimationModels.kt](file:///mnt/adi/mega%20project/2d-animation-tab-test/app/src/main/java/com/example/frameforge/model/AnimationModels.kt#L174-L200)) holds **1** track with `clips: List<A2VideoClip>`, `pipTransform: VideoPipTransform`, `isUnderlay`, `opacity`. | Persisted in [ProjectStorage.kt](file:///mnt/adi/mega%20project/2d-animation-tab-test/app/src/main/java/com/example/frameforge/export/ProjectStorage.kt#L499-L801). Single-track split/trim/speed works in `ExoPlayerVideoRenderer` & `Media3ExportEngine`. No `V2..Vn` track list exists yet. |
| **Audio Track** | `AnimationProject.audioTrack: AudioTrack` ([AnimationModels.kt](file:///mnt/adi/mega%20project/2d-animation-tab-test/app/src/main/java/com/example/frameforge/model/AnimationModels.kt#L116-L136)) stores only `isEnabled`, `title`, `durationSeconds`, `volume`, `isMuted`, `waveformPeaks`. | **No `audioUri`, no `clips` list, no trim/fade/offset fields.** `StudioViewModel.importAudioTrack(uri)` ([StudioViewModel.kt](file:///mnt/adi/mega%20project/2d-animation-tab-test/app/src/main/java/com/example/frameforge/viewmodel/StudioViewModel.kt#L1949-L1973)) copies to `cacheDir` and creates an in-memory `cinema.TimelineClip` (`durationFrames = 72`, `trackId = "track_a1_narration"`) without storing the URI or writing to `ProjectStorage`. |
| **Multi-Track UI State** | `UnifiedTimelineState` / `StudioTrack` ([UnifiedTimelineModels.kt](file:///mnt/adi/mega%20project/2d-animation-tab-test/app/src/main/java/com/example/frameforge/cinema/UnifiedTimelineModels.kt#L15-L64)) defines dummy `V3..V1` + `A1..A2` rows. | **Unserialized placeholder data only**; not wired to `ProjectStorage`, `ExoPlayerVideoRenderer`, or `Media3ExportEngine`. |
| **Drawing Sticker** | `A2StudioScreen.kt` loads Frame 1 of a saved Drawing project into in-memory `stagedPhotoBitmap` and passes it to `Media3ExportEngine.prepareStaticStickerOverlayBitmap`. | **In-memory only**: not saved in `.ffproj`, no stage drag/resize/rotate gestures yet, no timeline range, no multi-frame animated cel sticker playback/export yet. |
| **Studio Routing** | `HomeNavHost.kt` already forks `HomeScreenRoute.STUDIO_DRAW` and `HomeScreenRoute.STUDIO_VIDEO` by `projectType`. | Currently both routes still enter legacy `A2StudioScreen.kt` until `ui/videoeditor/` (UI-2) and `ui/painting/` (UI-3) are introduced. |

---

## 2. Schema Migration Required (`schemaVersion = 2` -> `3`)

To support unlimited stackable `V1..Vn` + `A1..An` without breaking existing `.ffproj` v1/v2 projects (keeping `testLegacyFfprojWithoutProjectTypeDefaultsToDraw` passing unmodified):

1. **Additive JSON fields in `AnimationProject` (`schemaVersion = 3`)**:
   - `videoTracks: List<NleVideoTrack>` (`id`, `name`, `zOrder`, `isVisible`, `isLocked`, `blendMode`, `opacity`, `clips: List<NleVisualClip>`).
     - `NleVisualClip` unifies `VIDEO` (`sourceUri` in persistent app storage, `sourceStartMs`, `sourceDurationMs`, `timelineStartMs`, `durationMs`, `speed`), `DRAWING_STICKER` (`sourceProjectId`, `animated: Boolean`, `frameRate`), `SHAPE`, and `TEXT`, each with normalized transform (`xPct`, `yPct`, `scaleX`, `scaleY`, `rotationDeg`, `opacity`, `flipH`, `flipV`) and optional keyframe curves.
   - `audioTracks: List<NleAudioTrack>` (`id`, `name`, `isMuted`, `isSolo`, `volume`, `pan`, `clips: List<NleAudioClip>`).
     - `NleAudioClip` stores persistent `audioUri` (copied into `filesDir/frameforge_media/<projectId>/`, never ephemeral `cacheDir`), `timelineStartMs`, `sourceStartMs`, `durationMs`, `sourceDurationMs`, `speed`, `gain`, `fadeInMs`, `fadeOutMs`, and precomputed decimated `waveformPeaks: List<Float>`.
2. **Backward-compatible `ProjectStorage.loadProject()`**:
   - When `videoTracks` JSON array is absent (v1/v2 `.ffproj`), synthesize `videoTracks = listOf(...)` directly from `project.videoTrack` (preserving clips, `pipTransform.isUnderlayMode`, and `opacity`).
   - Keep `videoTrack` populated from `videoTracks.firstOrNull()` during transition so `DRAW` underlay mode and Phase 3B-2B export keep working untouched.

---

## 3. Media3 Engine Strategy (Playback Clock, Compositing & 4K Memory Budget)

1. **Single Master Clock Rule (No Dual-Clock Audio/Video Drift)**:
   - `ExoPlayer` stays the sole playback clock (`ExoPlayerVideoRenderer`). Never attach an independent `AudioTrack` mixer thread during live playback.
   - Multi-audio preview (`A1..An` in UI-2B): play audio through Media3 (`Composition` / `MergingMediaSource` with per-item clipping/silence padding + `SonicAudioProcessor` gain/speed, or tightly slaved silent-sync players only where dynamic mute/solo requires without independent clock drift; never mix raw PCM against ExoPlayer's `MediaClock`).
2. **Layered Video Compositing (`V1..Vn`)**:
   - **Export (`Media3ExportEngine`)**: Pass parallel `EditedMediaItemSequence` tracks (video tracks + audio tracks) into Media3 `Composition` with compositor/overlay ordering and `BackgroundPadGlEffect` (`SimpleBackgroundPadShaderProgram` / `BackgroundPadAndPacerShaderProgram`) enforcing canvas resolution & aspect fit.
   - **Preview**: Base/active decoded video frames render onto GPU surface via `ExoPlayer`, while interactive `DRAWING_STICKER`, `SHAPE`, and `TEXT` overlays manipulate transform state smoothly on the Compose GPU overlay with normalized stage coordinates.
3. **4K & 4GB-Class Tablet Heap Budget (`previewCacheBudgetMb` from `HardwareProfile`)**:
   - Never decode full-resolution `Bitmap`s for timeline thumbnails or audio waveforms on the UI thread; constrain thumbnail strips (`<= 96px` height) via LRU cache (`<= 16 MB`) and downsample `WaveformPeaks` to fixed buckets (`<= 256` floats per clip on disk).
   - Deep-copy export snapshots + `CelTimelineBitmapOverlay` stay bounded (`maxOf(6, ceil(outputFps / project.fps) + 2)` capped inside `previewCacheBudgetMb`) and always dispose native/bitmap allocations in `finally`.

---

## 4. Incremental Delivery Plan (Zero Dead UI Rule)

1. **Milestone UI-2A — Pro Video Workspace (`ui/videoeditor/`) + Persisted Interactive Stickers**:
   - **Scope**: Schema `v3` `videoTracks` + `ProjectStorage` migration -> route `HomeScreenRoute.STUDIO_VIDEO` into new `VideoEditorScreen` -> 4-zone tablet shell (top bar, left tool/zoom rail, unobstructed center stage with **draggable/resizable/rotatable persisted Drawing Sticker** + trim/split/speed timeline filmstrip `V1..Vn` + pinch-zoom ruler + magnetic snap) -> `Media3ExportEngine` composites multi-clip video + transformed Drawing Stickers cleanly.
   - **Guardrail**: Audio tracks (`A1..An`), `Import Audio`, `MicRecorder`, `WaveformPeaks`, and L/R meters are **explicitly deferred to UI-2B** (zero unbacked audio widgets in UI-2A). Also freeze legacy `A2StudioScreen.kt`.
2. **Milestone UI-2B — Multi-Track Audio (`A1..An`) + Real Media3 Mixing**:
   - **Scope**: Add `audioTracks` schema + SAF `audio/*` persistent import into `filesDir/frameforge_media/` + background PCM `WaveformPeaks` extractor + `MicRecorder` voiceover WAV capture + per-clip gain/fade/trim/split -> single-clock Media3 multi-audio preview & `Media3ExportEngine` AAC stereo muxing + stereo dBFS meters.
3. **Milestone UI-3 — Minimalist 2D Painting & Cel Studio (`ui/painting/`)**:
   - **Scope**: Route `HomeScreenRoute.STUDIO_DRAW` into a distraction-free canvas-first UI (`>= 80%` unobstructed drawing surface on tablet landscape, auto-hiding translucent left brush/opacity pill & compact top bar while active `StylusPalmFilter` ink strokes occur, collapsible Layers & PDF reference drawer, slim bottom foldable cel flipbook strip), preserving every verified Phase 3B-2B DRAW+Underlay capability.
4. **Phase 3B-3 — Advanced Export Matrix (`H.264`, `HEVC`, `4K`, `60fps`, `GIF`, `PNG Sequence`)**:
   - Can land right after UI-2A (or alongside UI-2B) cleanly inside `media/` gated by `HardwareProfile`, serving both `VideoEditorScreen` and `PaintingStudioScreen`.

---

## 5. Media3 `1.11.1` `CompositionPlayer` Bytecode Verification & Spike Plan

Inspected `androidx.media3.transformer.CompositionPlayer` directly via `javap` inside `media3-transformer-1.11.1-runtime.jar`:

- **Present & Full Multi-Sequence Capable**: `CompositionPlayer extends SimpleBasePlayer` holds `playerHolders: List<CompositionPlayer$SequencePlayerHolder>`, `PlaybackVideoGraphWrapper` (compositing multiple video sequences), and `PlaybackAudioGraphWrapper` (mixing multi-track audio onto one single master clock), plus `setScrubbingModeEnabled(boolean)` and `CompositionPlayer$Builder.setAudioMixerFactory(...)`.
- **Verified Speed-Effect Constraint**: `CompositionPlayer.setComposition(...)` validates `TransformerUtil.containsSpeedChangingEffects(..., allowFirst = true)` and throws an `IllegalArgumentException` unless speed-changing effects created from `Effects#createExperimentalSpeedChangingEffect()` sit first within an `EditedMediaItem` (to test explicitly during the pre-UI-2A spike vs `EditedMediaItem.Builder.setSpeed(...)`).
- **Pre-UI-2A Spike Protocol (Before Committing UI-2A Code)**:
  1. Benchmark two different-colored video tracks with hard cuts, 30s playback, A/V sync drift, and cold launch (`< 900 ms`) using `CompositionPlayer` first, with synchronized dual-`ExoPlayer` surfaces as fallback.
  2. Cap simultaneous active hardware video decoders from `MediaCodecInfo.VideoCapabilities` / `getMaxSupportedInstances()`, catching codec errors gracefully (freeze track on last good frame + status warning, never crash).
  3. Commit **only** the 1-page spike decision doc before starting `ui/videoeditor/` (`UI-2A`), plus extend the 3B-2B preview-vs-export parity test to **1080p** (skip 4K parity).

---

## 6. Note on `~30 ms` AAC Audio Overhang in `ffprobe` (`devtest_2b_3_split_speed_draw.mp4`)

In Phase 3B-2B verification (`devtest_2b_3_split_speed_draw.mp4`), video ended at `2.000000 s` (`48` frames @ `24 fps`) while the `aac` audio stream reported `2.030295 s` (`89` AAC frames @ `44.1 kHz`). At `44.1 kHz` with `1024`-sample AAC frames (`23.22 ms/frame`), rounding `~87`–`88` samples plus standard MediaCodec AAC encoder priming/padding (`~1024–2112` samples) accounts cleanly for the `~30 ms` audio container tail. No truncation bug exists in `Media3ExportEngine`.

