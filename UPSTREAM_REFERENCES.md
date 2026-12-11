# Upstream Reference Repositories & Sync Policy

> **Mandatory Workflow Rule**: Whenever working on FrameForge (`2d-animation-tab-test`), **check upstream updates first** using `./scripts/check_upstream_updates.sh`, review new stability/bugfix/feature commits since the pinned SHAs below, port relevant improvements cleanly into our layered subsystems, and then update the pinned SHAs in [`UPSTREAM_REFERENCES.json`](UPSTREAM_REFERENCES.json) and this document.

## Tracked Upstream Repositories

Local clones are stored outside this repo's git tree at:
`/mnt/adi/mega project/07_reference_footage_organized/android_editor_references/`

| Repo | Upstream URL | Branch | Audited Baseline SHA | Date | License | Indexed Scope & Primary Contribution to FrameForge |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **AbsentMotion** | `https://github.com/Comett1225/AbsentMotion.git` | `main` | `f6b9442729ba930431b34eaa83c4abdfbd293025` | 2026-12-07 | `Apache-2.0` | **Explicitly indexes `shared/`** (`390` Kotlin files including `189` UI files in `shared/kotlin/app/absentmotion/ui/`, plus `73` files in `shared/cpp/`) alongside `android/src/main/kotlin` (`47` files). Startup GPU/Vulkan/MediaCodec/Thermal hardware scanner, Portrait/adaptive editor dock & clip inspector ergonomics, Alight-style keyframes/curves/`CycleLoop`, `FontLibrary`, vector/shape tools *(permanently excludes `VideoDownloader` / `VideoFetcher`)* |
| **klipp** | `https://github.com/Flabbjaxaren/klipp.git` | `dev-0.23` (`v0.23.0-alpha.15`) | `06c1b1c9b89de84f9bb673c6eae5ca75503b99f4` | 2026-12-09 | `GPL-3.0-only` | **Single A/V Clock** via official Maven `androidx.media3` (`ExoPlayer` + `DefaultAudioSink`/`AudioProcessor` + `Transformer` GPU export), `UiLook` immersive fullscreen (`WindowInsetsControllerCompat` + `displayCutout` `safeArea`) & UI scaling (`Appearance.kt`, `Settings.kt`), `EdgeTransition`, `OverlaySettings` forwarding fix, `-14/-16 LUFS` + `AudioFxCatalog`, `H.264/HEVC/AV1` export, panic-safe Rust JNI, `ApplicationExitInfo` crash tombstones, loopback-only `McpBridge` concepts *(never vendor forked `third_party/media3-*`)* |
| **videomator** | `https://git.naxod.com/luca/videomator.git` | `master` | `408634e86918057dd2ec13f4b1c03d6368c3a919` | 2026-11-29 | `AGPL-3.0-only` | Pure-Kotlin voice/audio authoring utilities plugged into our Media3 single clock: `MicRecorder` WAV capture, `WaveformPeaks` + 50× pinch-zoom waveform trimmer UI, SOLA time-stretch/pitch-shift helper, and pure-Kotlin `domain/` unit tests *(NEVER run `videomator`'s `AudioTrack` loop as a competing second playback clock against `ExoPlayer`)* |

## License & Attribution Rules (`AGPL-3.0`)

- **FrameForge (`2d-animation-tab-test`) is licensed under `AGPL-3.0`** (see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE)), enabling lawful open-source adaptation and §13 combination across `AbsentMotion` (`Apache-2.0`), `klipp` (`GPL-3.0-only`, §13), and `videomator` (`AGPL-3.0-only`, §13).
- **Accurate Attribution**: Credit `AbsentMotion` (`Apache-2.0`), `klipp` (`GPL-3.0-only`), and `videomator` (`AGPL-3.0-only`) directly and transparently in [`NOTICE`](NOTICE) and file headers whenever patterns or code are adapted.
- **Single Master A/V Clock + Official Maven Media3**: Use standard Maven `androidx.media3:*` (`ExoPlayer` + `Transformer` + `Effect`) as the **one** A/V clock and media pipeline — do **NOT** vendor forked `:media3-*` source modules from `klipp` and do **NOT** bolt `videomator`'s separate `AudioTrack` master clock alongside `ExoPlayer`.
- **Permanent Exclusions**: Never integrate AbsentMotion's `VideoDownloader` / `VideoFetcher` (`am_dl.py`) and never bundle third-party unlicensed sound, font, or effect packs inside the APK. Any optional CC0 sound packs or AI weights must be downloaded on demand by user action with explicit license/credit badges.

## Sync Commands

```bash
# Check upstream commits since our last audited baseline SHAs:
./scripts/check_upstream_updates.sh

# Fast-forward local reference clones after reviewing diffs:
./scripts/check_upstream_updates.sh --pull
```

## Cloned Android Drawing & Painting References (`android_drawing_references/`)

Stored at `/mnt/adi/mega project/07_reference_footage_organized/android_drawing_references/` for UI-3 (`ui/painting/`), canvas engine caching, flood-fill, color disc, and Bezier vector tooling (paired with local Linux **Glaxnimate `0.6.0`** and **Kdenlive `26.08.3`** benchmarks):

| Repo | Upstream URL | License | Primary Techniques Used in FrameForge |
| :--- | :--- | :--- | :--- |
| **cahier** | `https://github.com/android/cahier.git` | `Apache-2.0` | Jetpack `androidx.ink` (`InProgressStrokes` + `CanvasStrokeRenderer`), low-latency wet-stroke separation, adaptive tablet Compose chrome |
| **BangniDraw** | `https://github.com/L-K-M/BangniDraw.git` | `Unlicense` | `SandwichCache` (`Below -> Active ⊕ Stroke -> Above`), `LayerEditPolicy`, `StrokeBuffer` (`BufferMode.Max`), `StylusToolPolicy`, `RotationSnap` |
| **ImageToolbox (draw/color)** | `https://github.com/T8Rin/ImageToolbox.git` | `Apache-2.0` | `DrawRenderCache`, vector scanline `FloodFill.performFloodFill() -> Path?`, HSV/Harmony/Mixing color tools |
| **SimurghPhotoEditor** | `https://github.com/Mohammad3125/SimurghPhotoEditor.git` | `MIT` | `FloodFillScanline`, `PenToolColorPainter`, `LassoColorPainter` (normal + inverse cutout fill), `ColorDropper` |
| **Fossify Paint** | `https://github.com/FossifyOrg/Paint.git` | `GPL-3.0` | Clipper2 `FillRegion` polygon boolean operations, SVG path builder, eyedropper & touch canvas patterns |
| **ToonCraft** | `https://github.com/bearcraft-studios/tooncraft.git` | `MIT OR Apache-2.0` | Flipbook tablet Compose UX, `PipetteLoupeOverlay`, `PathGizmoOverlay`, `PageFlipWheelOverlay`, `LayersPanel` diff-keyed thumbnails, `EdgeSwipes` |
| **Compose-Drawing-App** | `https://github.com/SmartToolFactory/Compose-Drawing-App.git` | `MIT` | Clean Compose stroke/eraser path list & Undo/Redo restoration patterns |

See the complete UI-3 & Days 4-6 architecture blueprint in [`docs/UI3_AND_FORWARD_ARCHITECTURE_STUDY.md`](docs/UI3_AND_FORWARD_ARCHITECTURE_STUDY.md) and stabilization guide in [`docs/MASTER_ARCHITECTURE_AND_PORTING_PROCESS.md`](docs/MASTER_ARCHITECTURE_AND_PORTING_PROCESS.md).
