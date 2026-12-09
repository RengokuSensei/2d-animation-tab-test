package com.example.frameforge.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.frameforge.cinema.ColorGradingState
import com.example.frameforge.log.AppLogger
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.preflight.HardwareProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class VideoClipExportSpec(
    val clipId: String,
    val uri: String,
    val clipStartMs: Long,
    val clipEndMs: Long,
    val speed: Float,
    val expectedOutputMs: Long
)

data class DrawExportStats(
    val success: Boolean,
    val outputFps: Int,
    val maxCacheEntries: Int,
    val peakCacheSize: Int,
    val celRendersExecuted: Int,
    val cacheHitsObserved: Int,
    val snapshotReleasedInFinally: Boolean
)

/**
 * Hardware Media3 [Transformer] exporter for Phase 3B-2A (VIDEO projects + static Drawing Sticker).
 * - Uses official Maven `androidx.media3:media3-transformer` & `media3-effect`.
 * - Preserves audio streams cleanly (even across mixed audio + silent clip sequences via
 *   `experimentalSetForceAudioTrack(true)`) and preserves pitch under speed edits.
 * - Exports full-frame aspect-fitted video respecting source rotation metadata, with the static
 *   Drawing Sticker composited on top via [OverlayEffect] + [BitmapOverlay].
 */
@OptIn(UnstableApi::class)
object Media3ExportEngine {

    suspend fun exportVideoProject(
        context: Context,
        project: AnimationProject,
        outputFile: File,
        hardwareProfile: HardwareProfile?,
        stickerBitmap: Bitmap? = null,
        stickerOpacity: Float = 1.0f,
        stickerFlipH: Boolean = false,
        stickerFlipV: Boolean = false,
        onProgress: ((Float) -> Unit)? = null
    ): Boolean {
        val realClips = project.videoTrack.clips
            .filter { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        if (realClips.isEmpty()) return false

        val timelineDurationMs = ((project.totalFrames.coerceAtLeast(1) * 1_000L) / project.fps.coerceAtLeast(1))
            .coerceAtLeast(100L)
        val specs = computeVideoClipSpecs(realClips, timelineDurationMs)
        if (specs.isEmpty()) return false

        val exportFps = resolveVideoProjectOutputFps(
            projectFps = project.fps,
            exportFpsCeiling = hardwareProfile?.exportFpsCeiling ?: 60
        )
        val (outW, outH) = resolveOutputDimensions(
            docWidth = project.canvasWidth,
            docHeight = project.canvasHeight,
            maxSafeWidth = hardwareProfile?.maxSafeWidth ?: 3840,
            maxSafeHeight = hardwareProfile?.maxSafeHeight ?: 2160
        )

        var preparedOverlayBmp: Bitmap? = null
        try {
            val activeSticker = stickerBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            if (activeSticker != null) {
                preparedOverlayBmp = prepareStaticStickerOverlayBitmap(
                    sticker = activeSticker,
                    outWidth = outW,
                    outHeight = outH,
                    opacity = stickerOpacity,
                    flipH = stickerFlipH,
                    flipV = stickerFlipV
                )
            }

            if (outputFile.exists()) {
                outputFile.delete()
            }
            outputFile.parentFile?.mkdirs()

            val editedItems = specs.map { spec ->
                buildEditedMediaItem(
                    spec = spec,
                    outWidth = outW,
                    outHeight = outH,
                    exportFps = exportFps
                )
            }

            val sequence = EditedMediaItemSequence.Builder(
                setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO, androidx.media3.common.C.TRACK_TYPE_VIDEO)
            )
                .addItems(editedItems)
                .build()

            val compositionVideoEffects = mutableListOf<Effect>()
            preparedOverlayBmp?.let { bmp ->
                val overlays = listOf<TextureOverlay>(BitmapOverlay.createStaticBitmapOverlay(bmp))
                compositionVideoEffects += OverlayEffect(overlays)
            }

            val compositionBuilder = Composition.Builder(listOf(sequence))
            if (compositionVideoEffects.isNotEmpty()) {
                compositionBuilder.setEffects(Effects(emptyList(), compositionVideoEffects))
            }
            val composition = compositionBuilder.build()

            return runTransformerOnMainLooper(
                context = context.applicationContext,
                composition = composition,
                outputFile = outputFile,
                onProgress = onProgress
            )
        } finally {
            preparedOverlayBmp?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    private fun buildEditedMediaItem(
        spec: VideoClipExportSpec,
        outWidth: Int,
        outHeight: Int,
        exportFps: Int
    ): EditedMediaItem {
        val mediaItemBuilder = MediaItem.Builder()
            .setUri(toPlayableUri(spec.uri))

        if (spec.clipEndMs > spec.clipStartMs) {
            mediaItemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(spec.clipStartMs)
                    .setEndPositionMs(spec.clipEndMs)
                    .build()
            )
        }

        val videoEffects = mutableListOf<Effect>(
            Presentation.createForWidthAndHeight(
                outWidth,
                outHeight,
                Presentation.LAYOUT_SCALE_TO_FIT
            ),
            FrameDropEffect.createDefaultFrameDropEffect(exportFps.toFloat())
        )

        val itemBuilder = EditedMediaItem.Builder(mediaItemBuilder.build())
            .setFrameRate(exportFps)
            .setEffects(Effects(emptyList(), videoEffects))

        if (abs(spec.speed - 1.0f) > 0.01f) {
            val speedProvider = constantSpeedProvider(spec.speed)
            itemBuilder.setSpeed(SpeedParameters(speedProvider, /* shouldMaintainPitch = */ true))
        }

        return itemBuilder.build()
    }

    private suspend fun runTransformerOnMainLooper(
        context: Context,
        composition: Composition,
        outputFile: File,
        onProgress: ((Float) -> Unit)?
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        val completion = CompletableDeferred<Boolean>()
        val progressHolder = ProgressHolder()

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setLooper(Looper.getMainLooper())
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    AppLogger.video(
                        "MEDIA3_EXPORT_OK",
                        "durationMs=${exportResult.approximateDurationMs} sizeBytes=${exportResult.fileSizeBytes}"
                    )
                    if (!completion.isCompleted) completion.complete(true)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    AppLogger.e("MEDIA3_EXPORT", "Transformer export error: ${exportException.errorCodeName}", exportException)
                    if (!completion.isCompleted) completion.complete(false)
                }
            })
            .build()

        val progressJob = launch {
            while (isActive && !completion.isCompleted) {
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress?.invoke((progressHolder.progress / 100f).coerceIn(0f, 1f))
                }
                delay(150L)
            }
        }

        try {
            transformer.start(composition, outputFile.absolutePath)
            val ok = completion.await()
            if (ok) onProgress?.invoke(1.0f)
            ok && outputFile.exists() && outputFile.length() > 0L
        } catch (t: Throwable) {
            AppLogger.e("MEDIA3_EXPORT", "Transformer aborted unexpectedly", t)
            runCatching { transformer.cancel() }
            false
        } finally {
            progressJob.cancel()
            runCatching { transformer.removeAllListeners() }
        }
    }

    private fun constantSpeedProvider(speed: Float): SpeedProvider {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        return object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float = clamped
            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = androidx.media3.common.C.TIME_UNSET
        }
    }

    private fun toPlayableUri(pathOrUri: String): Uri {
        return when {
            pathOrUri.startsWith("/") -> Uri.fromFile(File(pathOrUri))
            else -> Uri.parse(pathOrUri)
        }
    }

    /**
     * Computes contiguous clipped source ranges per [A2VideoClip] respecting trim (`sourceStartMs`),
     * adjacent split margins (`<= 2.5%` gap normalized), speed multiplier, and source length bounds.
     */
    fun computeVideoClipSpecs(
        clips: List<A2VideoClip>,
        timelineDurationMs: Long
    ): List<VideoClipExportSpec> {
        val realClips = clips
            .filter { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
            .sortedBy { it.startPct }
        if (realClips.isEmpty()) return emptyList()

        val safeTimelineMs = timelineDurationMs.coerceAtLeast(100L)
        return realClips.mapIndexed { index, clip ->
            val rawSpan = (clip.endPct - clip.startPct).coerceAtLeast(0.5f)
            // Reclaim tiny <=2.5% NLE visual split gaps so split clips sum back cleanly to 100%
            val splitGapAllowance = if (index < realClips.lastIndex) {
                val gap = (realClips[index + 1].startPct - clip.endPct).coerceAtLeast(0f)
                if (gap <= 2.5f) gap else 0f
            } else {
                val tail = (100f - clip.endPct).coerceAtLeast(0f)
                if (tail <= 1.5f) tail else 0f
            }
            val headAllowance = if (index == 0 && clip.startPct in 0f..1.5f) clip.startPct else 0f
            val effectivePct = (headAllowance + rawSpan + splitGapAllowance).coerceIn(0.5f, 100f)

            val safeSpeed = clip.speed.coerceIn(0.25f, 4.0f)
            val startMs = clip.sourceStartMs.coerceAtLeast(0L)
            val slotOutputMs = ((effectivePct / 100f) * safeTimelineMs).roundToLong().coerceAtLeast(100L)
            val desiredSourceSpanMs = (slotOutputMs * safeSpeed).roundToLong().coerceAtLeast(50L)

            val availSourceSpanMs = if (clip.sourceDurationMs > startMs + 50L) {
                clip.sourceDurationMs - startMs
            } else {
                desiredSourceSpanMs
            }

            val actualSourceSpanMs = minOf(desiredSourceSpanMs, availSourceSpanMs).coerceAtLeast(50L)
            val endMs = startMs + actualSourceSpanMs
            val expectedOutputMs = (actualSourceSpanMs / safeSpeed).roundToLong().coerceAtLeast(50L)

            VideoClipExportSpec(
                clipId = clip.id,
                uri = clip.videoUri!!,
                clipStartMs = startMs,
                clipEndMs = endMs,
                speed = safeSpeed,
                expectedOutputMs = expectedOutputMs
            )
        }
    }

    /** VIDEO projects honor the wizard's `project.fps` clamped to device encoder capabilities. */
    fun resolveVideoProjectOutputFps(projectFps: Int, exportFpsCeiling: Int): Int {
        val safeCeiling = exportFpsCeiling.coerceIn(1, 120)
        return projectFps.coerceIn(1, safeCeiling)
    }

    /**
     * DRAW projects lock strictly to exact `project.fps` (never clamped up to 30fps) or explicit
     * integer multiples (e.g. `2x`, `5x` for 12fps->60fps) to eliminate cel timing judder.
     */
    fun resolveDrawProjectOutputFps(projectFps: Int, integerMultiple: Int = 1): Int {
        val safeBase = projectFps.coerceIn(1, 120)
        val safeMult = integerMultiple.coerceAtLeast(1)
        return (safeBase * safeMult).coerceIn(1, 120)
    }

    /**
     * Phase 3B-2B: Exports a DRAW project with real video underlay + animated per-frame 2D cels.
     * - Exact composite stack: Resolved Background Color -> Fitted Video Underlay -> Animated 2D Cels.
     * - Fills empty 9:16 pillars and uncovered timeline tail segments with resolved background color.
     * - Captures an immutable deep-copy snapshot and disposes all cached bitmaps in `finally`.
     */
    suspend fun exportDrawProjectWithUnderlay(
        context: Context,
        project: AnimationProject,
        outputFile: File,
        hardwareProfile: HardwareProfile?,
        colorGradingState: ColorGradingState = ColorGradingState(),
        includeUnderlayAudio: Boolean = true,
        outputFpsMultiple: Int = 1,
        onProgress: ((Float) -> Unit)? = null
    ): DrawExportStats {
        val realClips = project.videoTrack.clips
            .filter { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        if (realClips.isEmpty()) {
            return DrawExportStats(false, project.fps, 0, 0, 0, 0, true)
        }

        val timelineDurationMs = ((project.totalFrames.coerceAtLeast(1) * 1_000L) / project.fps.coerceAtLeast(1))
            .coerceAtLeast(100L)
        val specs = computeVideoClipSpecs(realClips, timelineDurationMs)
        if (specs.isEmpty()) {
            return DrawExportStats(false, project.fps, 0, 0, 0, 0, true)
        }

        val exportFps = resolveDrawProjectOutputFps(project.fps, outputFpsMultiple)
        val (outW, outH) = resolveOutputDimensions(
            docWidth = project.canvasWidth,
            docHeight = project.canvasHeight,
            maxSafeWidth = hardwareProfile?.maxSafeWidth ?: 3840,
            maxSafeHeight = hardwareProfile?.maxSafeHeight ?: 2160
        )
        val bgColorInt = project.resolvedBackgroundColorInt(Color.BLACK)

        val snapshot = ImmutableCelExportSnapshot.capture(
            project = project,
            outWidth = outW,
            outHeight = outH,
            colorGradingState = colorGradingState
        )
        val celOverlay = CelTimelineBitmapOverlay(
            snapshot = snapshot,
            outputFps = exportFps,
            previewCacheBudgetMb = hardwareProfile?.previewCacheBudgetMb ?: 128
        )
        var bgSwatchFile: File? = null

        try {
            if (outputFile.exists()) {
                outputFile.delete()
            }
            outputFile.parentFile?.mkdirs()

            val editedItems = mutableListOf<EditedMediaItem>()
            val streamBoundaries = mutableListOf<Int>()
            var coveredMs = 0L
            val totalTargetOutputFrames = ((project.totalFrames.coerceAtLeast(1).toLong() * exportFps.toLong()) +
                (project.fps.coerceAtLeast(1) / 2L)) / project.fps.coerceAtLeast(1).toLong()
            val safeTotalFramesInt = totalTargetOutputFrames.toInt().coerceAtLeast(1)
            var emittedFramesPlanned = 0

            // Leading background gap if first clip starts later on timeline
            val firstStartPct = realClips.minOf { it.startPct }.coerceIn(0f, 100f)
            val leadGapMs = ((firstStartPct / 100f) * timelineDurationMs).roundToLong()
            if (leadGapMs >= 80L) {
                val swatch = bgSwatchFile ?: writeSolidBgSwatchPng(context, bgColorInt).also { bgSwatchFile = it }
                val leadFrames = (((leadGapMs * exportFps) + 500L) / 1_000L).toInt().coerceIn(1, safeTotalFramesInt)
                editedItems += buildBackgroundFillItem(swatch, leadGapMs, exportFps)
                coveredMs += leadGapMs
                emittedFramesPlanned = (emittedFramesPlanned + leadFrames).coerceAtMost(safeTotalFramesInt)
                streamBoundaries += emittedFramesPlanned
            }

            for ((idx, spec) in specs.withIndex()) {
                val remainingBudgetMs = (timelineDurationMs - coveredMs).coerceAtLeast(0L)
                if (remainingBudgetMs < 50L) break

                val clampedOutMs = spec.expectedOutputMs.coerceAtMost(remainingBudgetMs)
                val clampedSrcEndMs = spec.clipStartMs + (clampedOutMs * spec.speed).roundToLong().coerceAtLeast(50L)
                val itemSpec = spec.copy(
                    clipEndMs = minOf(spec.clipEndMs, clampedSrcEndMs),
                    expectedOutputMs = clampedOutMs
                )
                val isLastClipCoversTimelineEnd = idx == specs.lastIndex && (timelineDurationMs - (coveredMs + clampedOutMs)) < 80L
                val plannedFrames = if (isLastClipCoversTimelineEnd) {
                    (safeTotalFramesInt - emittedFramesPlanned).coerceAtLeast(1)
                } else {
                    (((clampedOutMs * exportFps) + 500L) / 1_000L).toInt()
                        .coerceIn(1, (safeTotalFramesInt - emittedFramesPlanned).coerceAtLeast(1))
                }
                editedItems += buildDrawUnderlayMediaItem(
                    spec = itemSpec,
                    exportFps = exportFps,
                    includeAudio = includeUnderlayAudio
                )
                coveredMs += clampedOutMs
                emittedFramesPlanned = (emittedFramesPlanned + plannedFrames).coerceAtMost(safeTotalFramesInt)
                streamBoundaries += emittedFramesPlanned
            }

            // Trailing background gap if underlay ends before DRAW totalFrames / project.fps
            val tailGapMs = (timelineDurationMs - coveredMs).coerceAtLeast(0L)
            if (tailGapMs >= 80L) {
                val swatch = bgSwatchFile ?: writeSolidBgSwatchPng(context, bgColorInt).also { bgSwatchFile = it }
                editedItems += buildBackgroundFillItem(swatch, tailGapMs, exportFps)
                streamBoundaries += safeTotalFramesInt
            } else if (streamBoundaries.isNotEmpty()) {
                streamBoundaries[streamBoundaries.lastIndex] = safeTotalFramesInt
            }

            val tracks = if (includeUnderlayAudio) {
                setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO, androidx.media3.common.C.TRACK_TYPE_VIDEO)
            } else {
                setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)
            }
            val sequence = EditedMediaItemSequence.Builder(tracks)
                .addItems(editedItems)
                .build()

            val compositionVideoEffects = listOf<Effect>(
                BackgroundPadGlEffect(
                    outWidth = outW,
                    outHeight = outH,
                    backgroundColorArgb = bgColorInt,
                    targetFps = exportFps,
                    targetFrameCount = safeTotalFramesInt,
                    streamEndFrames = streamBoundaries.toIntArray()
                ),
                OverlayEffect(listOf<TextureOverlay>(celOverlay))
            )

            val composition = Composition.Builder(listOf(sequence))
                .setEffects(Effects(emptyList(), compositionVideoEffects))
                .build()

            val ok = runTransformerOnMainLooper(
                context = context.applicationContext,
                composition = composition,
                outputFile = outputFile,
                onProgress = onProgress
            )
            return DrawExportStats(
                success = ok,
                outputFps = exportFps,
                maxCacheEntries = celOverlay.maxCacheEntries,
                peakCacheSize = celOverlay.peakCacheSizeObserved,
                celRendersExecuted = celOverlay.rendersExecuted,
                cacheHitsObserved = celOverlay.cacheHitsObserved,
                snapshotReleasedInFinally = true
            )
        } finally {
            celOverlay.disposeAllBitmaps()
            bgSwatchFile?.let { file ->
                runCatching { file.delete() }
            }
        }
    }

    private fun buildDrawUnderlayMediaItem(
        spec: VideoClipExportSpec,
        exportFps: Int,
        includeAudio: Boolean
    ): EditedMediaItem {
        val mediaItemBuilder = MediaItem.Builder().setUri(toPlayableUri(spec.uri))
        if (spec.clipEndMs > spec.clipStartMs) {
            mediaItemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(spec.clipStartMs)
                    .setEndPositionMs(spec.clipEndMs)
                    .build()
            )
        }
        // Keep per-item Effects empty so DefaultVideoFrameProcessor reuses Composition's
        // BackgroundPadAndPacerShaderProgram continuously across split/gap transitions.
        val itemBuilder = EditedMediaItem.Builder(mediaItemBuilder.build())
            .setFrameRate(exportFps)
            .setRemoveAudio(!includeAudio)
            .setEffects(Effects.EMPTY)

        if (abs(spec.speed - 1.0f) > 0.01f) {
            itemBuilder.setSpeed(SpeedParameters(constantSpeedProvider(spec.speed), /* shouldMaintainPitch = */ true))
        }
        return itemBuilder.build()
    }

    private fun buildBackgroundFillItem(
        swatchFile: File,
        durationMs: Long,
        exportFps: Int
    ): EditedMediaItem {
        val safeMs = durationMs.coerceAtLeast(80L)
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(swatchFile))
            .setImageDurationMs(safeMs)
            .build()
        return EditedMediaItem.Builder(mediaItem)
            .setDurationUs(safeMs * 1_000L)
            .setFrameRate(exportFps)
            .setRemoveAudio(true)
            .setEffects(Effects.EMPTY)
            .build()
    }

    private fun writeSolidBgSwatchPng(context: Context, colorArgb: Int): File {
        val dir = File(context.cacheDir, "frameforge_exports").apply { mkdirs() }
        val file = File(dir, "bg_swatch_${System.nanoTime()}.png")
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(colorArgb or (0xFF shl 24))
        try {
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        return file
    }

    /** Caps oversized canvas dimensions inside hardware limits without upscaling smaller projects. */
    fun resolveOutputDimensions(
        docWidth: Int,
        docHeight: Int,
        maxSafeWidth: Int,
        maxSafeHeight: Int
    ): Pair<Int, Int> {
        val safeW = docWidth.coerceAtLeast(2)
        val safeH = docHeight.coerceAtLeast(2)
        val (fitW, fitH) = if (safeW <= maxSafeWidth && safeH <= maxSafeHeight) {
            safeW to safeH
        } else {
            computeFittedSize(safeW, safeH, maxSafeWidth, maxSafeHeight)
        }
        val evenW = ((fitW / 2) * 2).coerceAtLeast(2)
        val evenH = ((fitH / 2) * 2).coerceAtLeast(2)
        return evenW to evenH
    }

    /** Computes aspect-fitted placement rect for a static sticker centered inside [outWidth]x[outHeight]. */
    fun computeStaticStickerPlacement(
        stickerWidth: Int,
        stickerHeight: Int,
        outWidth: Int,
        outHeight: Int
    ): RectF {
        val safeW = outWidth.coerceAtLeast(2)
        val safeH = outHeight.coerceAtLeast(2)
        val (fitW, fitH) = computeFittedSize(stickerWidth, stickerHeight, safeW, safeH)
        val left = (safeW - fitW) / 2f
        val top = (safeH - fitH) / 2f
        return RectF(left, top, left + fitW, top + fitH)
    }

    /** Composites a static RGBA Drawing Sticker onto an [outWidth]x[outHeight] transparent frame matching StudioCanvas. */
    fun prepareStaticStickerOverlayBitmap(
        sticker: Bitmap,
        outWidth: Int,
        outHeight: Int,
        opacity: Float = 1.0f,
        flipH: Boolean = false,
        flipV: Boolean = false
    ): Bitmap {
        val safeW = outWidth.coerceAtLeast(2)
        val safeH = outHeight.coerceAtLeast(2)
        val canvasBmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        canvasBmp.eraseColor(Color.TRANSPARENT)

        val canvas = Canvas(canvasBmp)
        val dstRect = computeStaticStickerPlacement(sticker.width, sticker.height, safeW, safeH)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (opacity.coerceIn(0f, 1f) * 255).roundToInt().coerceIn(0, 255)
        }

        canvas.save()
        if (flipH || flipV) {
            canvas.scale(
                if (flipH) -1f else 1f,
                if (flipV) -1f else 1f,
                safeW / 2f,
                safeH / 2f
            )
        }
        canvas.drawBitmap(sticker, null, dstRect, paint)
        canvas.restore()
        return canvasBmp
    }
}
