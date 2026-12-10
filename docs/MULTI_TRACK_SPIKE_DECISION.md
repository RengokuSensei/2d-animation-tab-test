# Pre-UI-2A Multi-Track Preview Spike Decision (`Media3 1.11.1`)

> **Date**: `2026-12-10`  
> **Runtime Tested**: Android 15 (`API 35`, `x86_64`, `Pixel Tablet AVD`, `Google SwiftShader`, `maxConcurrentDecoders = 2`)  
> **Note**: Physical Brave Ark tablet (`4345952c`) was unavailable during initial run; re-benchmark on `4345952c` once connected to verify hardware decoder timings.

---

## 1. Benchmark Results (2 Video Tracks, Hard Cuts, 30s Playback, Speed Effect)

| Metric | `CompositionPlayer` (`MultipleInputVideoGraph`) | Synchronized Dual-`ExoPlayer` Surfaces | Target / Budget |
| :--- | :--- | :--- | :--- |
| **Cold Init -> `STATE_READY`** | `4010 ms` | **`336 ms`** | `< 900 ms` |
| **Frames Rendered (30s)** | `272` (`~9 fps` effective) | **`1408`** (`~23.5 fps` per track) | Smooth `>= 24 fps` |
| **Max Drift (uncorrected 30s)** | `6241 ms` | `1053 ms` | `< 50 ms` (with master-clock resync) |
| **Seek Trigger Latency** | `3 ms` | `1 ms` | `< 30 ms` |
| **`Effects.createExperimentalSpeedChangingEffect`** | `ok = true` (when created fresh & placed first) | Native `PlaybackParameters(speed)` | Zero exceptions |
| **Lifecycle / Release Stability** | Hit `ExoTimeoutException` (`Player release timed out`) on `SequencePlayerHolder.release()` during `setComposition()` swap / teardown | Clean async `release()` with zero errors | Zero deadlocks / hangs |

Also extended `Media3ExportDeviceTest` with **`verifyPhase3B2B1080pStageParityOnDevice`**:
- `1920x1080` `DRAW` + `9:16` black video underlay + animated cel export **PASSED** with **`0.0498%`** pixel diff vs stage composite (threshold `< 5%`).

---

## 2. Decision: Synchronized Single-Master-Clock `ExoPlayer` Preview + `Transformer` Export

1. **Live Preview (`UI-2A`)**: Adopt **Single-Master-Clock Synchronized `ExoPlayer` Track Slots** instead of `CompositionPlayer` for multi-track video preview:
   - Track `V1` (or primary timeline clock) owns the master playback clock + audio output.
   - Upper active video tracks (`V2..Vk`) bind muted `ExoPlayer` GPU `TextureView` slots up to `HardwareProfile.maxConcurrentVideoDecoders` (queried from `MediaCodecInfo.CodecCapabilities.getMaxSupportedInstances()` and clamped by RAM).
   - Tracks beyond the decoder cap, or any slot hitting a `MediaCodec` / `PlaybackException`, **gracefully freeze on their last decoded frame / cached thumbnail** with a non-blocking status warning rather than crashing or stalling playback.
   - Interactive `DRAWING_STICKER` overlays render as transformable GPU layers on the Compose stage matching `Media3ExportEngine` 1:1.
2. **Offline Export (`Media3ExportEngine`)**: Continue using **`Media3 Transformer` + `Composition`** (`MultipleInputVideoGraph` / `OverlayEffect` / `BackgroundPadGlEffect`) where offline GPU compositing already achieves `0.0498%` 1080p stage parity.
