# FrameForge Real-Tablet Verification Checklist (`4345952c`)

> **Target Device**: Physical Android Tablet (`adb` serial `4345952c`)  
> **App Package**: `com.rengoku.frameforge` (`MainActivity`)  
> **Baseline Commits Verified Prior**: UI-1 (`02aad41`), UI-2A (`cdf1c65`), UI-2B (`96ac075`), Phase A (`a2ffd1b`), UI-3 (`99ac963`)

---

## 0. Setup, Baseline #1 & Home Hub `.ffproj` Open Check

1. Connect tablet `4345952c` via USB/wireless ADB (`adb devices` shows `4345952c device`).
2. Install the latest verified debug build:
   ```bash
   adb -s 4345952c install -r -t app/build/outputs/apk/debug/app-debug.apk
   ```
3. Run cold launch check and record startup timing:
   ```bash
   adb -s 4345952c logcat -c
   adb -s 4345952c shell am start -W -S -n com.rengoku.frameforge/com.example.MainActivity
   ```
4. **Real Baseline #1 / Home Hub `.ffproj` Open Check**:
   - In Home Hub, verify saved projects load cleanly in the grid (`All Projects`, `Drawing & Animation`, `Video Studio` filters + real-time search).
   - Tap an **existing pre-UI-3 `.ffproj` drawing project** and verify:
     - All layers (`Rough Sketch`, `Line Art`, `Colors`, custom layers), frame count, background preset, and historical strokes open intact in `PaintingStudioScreen`.
     - Layer thumbnails (`LayerThumbnailCache`) and Flipbook cel thumbnails (`CelFrameThumbnailCache`) render clearly with zero missing strokes or crashes.

---

## 1. 7-Item UI-3 Painting & Stylus Hardware Checklist

- [ ] **1. Pen-to-Ink Latency (`120Hz/144Hz` Stylus)**
  - Scribble rapid loops and diagonal hatches with the hardware stylus.
  - Confirm wet ink tracks the nib smoothly via `LayerSandwichCache` (`Below -> Active ⊕ BufferMode.Max LiveStroke -> Above`), `HUD` rails smoothly fade (`0.14f` alpha) while pen is down, and rebound cleanly on lift.

- [ ] **2. Palm Rest Rejection (`StylusPalmFilter`)**
  - Set Palm Rejection to `Smart Auto` (`Canvas` drawer tab). Rest your bare palm firmly on the lower screen while drawing with the stylus.
  - Confirm zero stray palm dots, zero unintended single-finger strokes, and zero accidental 2-finger pinch-zoom jumps.

- [ ] **3. 2-Finger Undo / 3-Finger Redo**
  - Draw 3 strokes. Perform a crisp 2-finger quick tap (`< 260 ms`) -> confirm the last stroke undoes cleanly (`Undo Stroke` toast + cel thumbnail updates).
  - Perform a crisp 3-finger quick tap -> confirm redo restores the stroke cleanly.
  - Verify stylus eraser-tail (`TOOL_TYPE_ERASER`) or barrel button (`PenButtonAction`) temporarily switches without losing the selected brush.

- [ ] **4. Close-Gap Scanline Flood Fill (`ScanlineFillEngine`)**
  - On `Line Art` layer, sketch a closed loop leaving a deliberate `2–4 px` hairline gap.
  - Switch active layer to `Colors` below `Line Art`, select `Fill`, open `Gap` tuning (`Close Gap = 3px`, `Sample All Visible Layers = ON`), and tap inside the loop.
  - Confirm color fills strictly inside the outline without leaking outside and with zero white gap halo.

- [ ] **5. Eraser Layer Isolation & Alpha Lock (`SRC_ATOP`)**
  - Fill or paint blue on Layer 1 (`Colors`), paint a red stroke on Layer 2 (`Line Art`), toggle **Alpha Lock** ON on Layer 2, paint green across Layer 2 (confirm green stays clipped strictly to Layer 2's red silhouette), then erase through the center of Layer 2.
  - Confirm erasing Layer 2 reveals Layer 1's blue cleanly — **never** punching a black/transparent hole through lower layers or paper.

- [ ] **6. 30-Second Continuous Drawing Frame Pacing & `RotationSnap`**
  - Reset frame stats: `adb -s 4345952c shell dumpsys gfxinfo com.rengoku.frameforge reset`
  - Draw continuously for 30 seconds across `5+` layers, perform 2-finger pinch/pan/rotate (confirm subtle `CLOCK_TICK` haptic snap into `0°`/`90°` without boundary twitching), then inspect:
    `adb -s 4345952c shell dumpsys gfxinfo com.rengoku.frameforge framestats`
  - Confirm zero `OutOfMemoryError`, zero UI thread stalls, and smooth frame pacing.

- [ ] **7. Cold Launch Budget (`< 900 ms`)**
  - Verify `TotalTime` from Step 0 (`am start -W -S`) is **`< 900 ms`** on hardware `4345952c` and confirm zero errors in `logcat`:
    `adb -s 4345952c logcat -d -s AndroidRuntime:E FATAL:E`

---

## 2. 10-Minute Video Editor Smoke Test (UI-2A + UI-2B)

- [ ] **Multi-Track Video & Persistent Stickers (`V1..Vn`)**
  - Create or open a `Video` project, import 2+ MP4 clips onto `V1`/`V2`, add a Drawing Sticker (`Sticker` drawer tab), drag/scale/rotate it directly on `VideoPreviewStage`, scrub playhead, and verify `MultiTrackPreviewController` stays synced with zero frozen/missing track bugs (and obeys `maxConcurrentVideoDecoders` warning if exceeded).
- [ ] **Timeline Edits & Snap**
  - Test razor split (`Knife`), pill trim handles, drag with magnetic snap ON, `+ Add Video Track`, lock/visibility toggles, and Undo/Redo.
- [ ] **Multi-Track Audio, Mic Voiceover & Metering (`A1..An`)**
  - Import an MP3/M4A/WAV audio file onto `A1` (`Audio` drawer tab), inspect rendered `WaveformPeaks`, record a 5-second voiceover via `MicRecorder` onto `A2`, adjust Mute/Solo, Track Volume/Pan, clip Gain, and Fade-In/Out sliders, and verify live `StereoLevelMeterBar` (`-60..0 dBFS`) reflects Mute/Solo accurately.
- [ ] **1080p Hardware Export & Device Test Verification**
  - Export `1080p` MP4 via `Export`, inspect exported video + audio sync in player / `ffprobe`, and optionally run the full device instrumentation suite on `4345952c`:
    ```bash
    gradle connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.Media3ExportDeviceTest
    ```
