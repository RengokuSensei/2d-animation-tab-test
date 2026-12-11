package com.example.frameforge.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.SpeedParameters
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.frameforge.audio.GainFadeAudioProcessor
import com.example.frameforge.audio.WavHeader
import com.example.frameforge.cinema.ColorGradingState
import com.example.frameforge.log.AppLogger
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.motion.ClipOpacityRgbEffect
import com.example.frameforge.motion.ClipTransformGlEffect
import com.example.frameforge.motion.ForwardedOverlaySettings
import com.example.frameforge.motion.KeyframedStickerBitmapOverlay
import com.example.frameforge.motion.MotionKeyframeEngine
import com.example.frameforge.motion.TransitionEngine
import com.example.frameforge.motion.TransitionGlEffect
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
 * Timed GPU overlay wrapping a single pre-rendered RGBA sticker bitmap.
 * Uploads the GPU texture once and toggles [OverlaySettings.getAlphaScale] at
 * `[startUs, endUs]` without per-frame texture re-uploads.
 */
@OptIn(UnstableApi::class)
class TimedStickerBitmapOverlay(
    private val overlayBitmap: Bitmap,
    val startUs: Long,
    val endUs: Long
) : BitmapOverlay() {
    private val visibleSettings = StaticOverlaySettings.Builder().setAlphaScale(1f).build()
    private val hiddenSettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()

    override fun getBitmap(presentationTimeUs: Long): Bitmap = overlayBitmap

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        return if (presentationTimeUs in startUs..endUs) visibleSettings else hiddenSettings
    }
}

/**
 * Hardware Media3 [Transformer] exporter for VIDEO (`V1..Vn` + persisted transformed Drawing Stickers)
 * and DRAW+Underlay projects.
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
        val resolvedTracks = NleTimelineEngine
            .expandGroupedTracksForRendering(project.resolvedVideoTracks())
            .filter { it.isVisible }
            .sortedBy { it.zOrder }
        val nleVideoTracks = resolvedTracks.filter { t ->
            t.clips.any { it.kind == VisualClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
        }
        val legacyClips = project.videoTrack.clips.filter { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        val allAudioTracks = project.resolvedAudioTracks()
        val audibleAudioTracks = allAudioTracks.filter { t ->
            NleTimelineEngine.effectiveAudioTrackGain(t, allAudioTracks) > 0.0001f &&
                t.clips.any { it.audioUri.isNotBlank() }
        }
        val hasPersistedStickers = resolvedTracks.any { t ->
            t.clips.any {
                (it.kind == VisualClipKind.DRAWING_STICKER && !it.sourceUri.isNullOrBlank()) ||
                    (it.kind == VisualClipKind.TEXT && it.textStyle != null)
            }
        }
        if (nleVideoTracks.isEmpty() && legacyClips.isEmpty() && audibleAudioTracks.isEmpty() && !hasPersistedStickers) {
            return false
        }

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

        val allocatedBitmaps = mutableListOf<Bitmap>()
        var bgSwatchFile: File? = null
        var silenceUnitFile: File? = null
        try {
            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.mkdirs()

            val bgColorInt = project.resolvedBackgroundColorInt(Color.BLACK)
            val totalTimelineMs = project.resolvedTimelineDurationMs()

            // Collect persisted transformed Drawing Stickers across all visible tracks
            val stickerOverlays = mutableListOf<TextureOverlay>()
            val persistedStickers = resolvedTracks.flatMap { track ->
                track.clips
                    .filter {
                        (it.kind == VisualClipKind.DRAWING_STICKER && !it.sourceUri.isNullOrBlank()) ||
                            (it.kind == VisualClipKind.TEXT && it.textStyle != null)
                    }
                    .sortedBy { it.timelineStartMs }
                    .map { track to it }
            }

            if (persistedStickers.isNotEmpty()) {
                for ((track, clip) in persistedStickers) {
                    val rawBmp = if (clip.kind == VisualClipKind.TEXT && clip.textStyle != null) {
                        com.example.frameforge.text.TextRenderer.renderTextBitmap(
                            context = context,
                            textStyle = clip.textStyle,
                            maxWidthPx = outW.coerceIn(320, 1920)
                        )
                    } else {
                        decodeStickerBitmap(clip.sourceUri)
                    } ?: continue
                    if (clip.transformKeyframes.isEmpty()) {
                        val effectiveTransform = clip.transform.copy(
                            opacity = (clip.transform.opacity * track.opacity).coerceIn(0f, 1f)
                        )
                        val prepared = prepareTransformedStickerOverlayBitmap(
                            sticker = rawBmp,
                            outWidth = outW,
                            outHeight = outH,
                            transform = effectiveTransform
                        )
                        if (!rawBmp.isRecycled) rawBmp.recycle()
                        allocatedBitmaps += prepared
                        val startUs = clip.timelineStartMs.coerceAtLeast(0L) * 1_000L
                        val endUs = clip.timelineEndMs.coerceAtLeast(clip.timelineStartMs + 50L) * 1_000L
                        stickerOverlays += TimedStickerBitmapOverlay(prepared, startUs, endUs)
                    } else {
                        val tightBmp = prepareTightStickerTextureBitmap(rawBmp, outW, outH, clip.transform)
                        if (tightBmp !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
                        allocatedBitmaps += tightBmp
                        val (fitW, fitH) = computeFittedSize(tightBmp.width, tightBmp.height, outW, outH)
                        val baseScaleX = fitW.toFloat() / tightBmp.width.coerceAtLeast(1).toFloat()
                        val baseScaleY = fitH.toFloat() / tightBmp.height.coerceAtLeast(1).toFloat()
                        stickerOverlays += KeyframedStickerBitmapOverlay(
                            stickerBitmap = tightBmp,
                            clip = clip,
                            trackOpacity = track.opacity,
                            baseFitScaleX = baseScaleX,
                            baseFitScaleY = baseScaleY
                        )
                    }
                }
            } else {
                val activeSticker = stickerBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                if (activeSticker != null) {
                    val prepared = prepareStaticStickerOverlayBitmap(
                        sticker = activeSticker,
                        outWidth = outW,
                        outHeight = outH,
                        opacity = stickerOpacity,
                        flipH = stickerFlipH,
                        flipV = stickerFlipV
                    )
                    allocatedBitmaps += prepared
                    stickerOverlays += BitmapOverlay.createStaticBitmapOverlay(prepared)
                }
            }

            val sequences = mutableListOf<EditedMediaItemSequence>()
            val trackTransforms = mutableListOf<Pair<NleVideoTrack, NleVisualClip?>>()

            if (nleVideoTracks.isNotEmpty()) {
                nleVideoTracks.forEachIndexed { seqIdx, track ->
                    val items = mutableListOf<EditedMediaItem>()
                    var coveredMs = 0L
                    val sortedClips = track.clips
                        .filter { it.kind == VisualClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
                        .sortedBy { it.timelineStartMs }

                    for (clipIdx in sortedClips.indices) {
                        val clip = sortedClips[clipIdx]
                        val prevClip = sortedClips.getOrNull(clipIdx - 1)
                        val nextClip = sortedClips.getOrNull(clipIdx + 1)
                        val gapMs = (clip.timelineStartMs - coveredMs).coerceAtLeast(0L)
                        if (gapMs >= 60L) {
                            val swatch = bgSwatchFile ?: writeSolidBgSwatchPng(context, bgColorInt).also { bgSwatchFile = it }
                            items += buildBackgroundFillItem(swatch, gapMs, exportFps)
                            coveredMs += gapMs
                        }
                        val spec = nleClipToExportSpec(clip)
                        val baseItem = buildEditedMediaItem(
                            spec = spec,
                            outWidth = outW,
                            outHeight = outH,
                            exportFps = exportFps,
                            removeAudio = (seqIdx > 0)
                        )
                        val extraEffects = mutableListOf<Effect>()
                        val extraAudioProcs = mutableListOf<androidx.media3.common.audio.AudioProcessor>()

                        if (prevClip != null &&
                            abs(clip.timelineStartMs - prevClip.timelineEndMs) <= NleTimelineEngine.CUT_BOUNDARY_TOLERANCE_MS
                        ) {
                            val tr = clip.inTransition
                            if (tr != null && tr.durationMs > 0L) {
                                val halfDurMs = TransitionEngine.computeEffectiveHalfWindowMs(
                                    outgoingDurationMs = prevClip.durationMs,
                                    incomingDurationMs = clip.durationMs,
                                    requestedDurationMs = tr.durationMs
                                )
                                if (!tr.kind.isAudio) {
                                    extraEffects += TransitionGlEffect(
                                        kind = tr.kind,
                                        cutUs = clip.timelineStartMs * 1_000L,
                                        halfDurUs = halfDurMs * 1_000L,
                                        isOutgoing = false
                                    )
                                } else if (seqIdx == 0) {
                                    extraAudioProcs += GainFadeAudioProcessor(
                                        clipDurationMs = spec.expectedOutputMs,
                                        fadeInMs = halfDurMs
                                    )
                                }
                            }
                        }

                        if (nextClip != null &&
                            abs(nextClip.timelineStartMs - clip.timelineEndMs) <= NleTimelineEngine.CUT_BOUNDARY_TOLERANCE_MS
                        ) {
                            val nextTr = nextClip.inTransition
                            if (nextTr != null && nextTr.durationMs > 0L) {
                                val halfDurMs = TransitionEngine.computeEffectiveHalfWindowMs(
                                    outgoingDurationMs = clip.durationMs,
                                    incomingDurationMs = nextClip.durationMs,
                                    requestedDurationMs = nextTr.durationMs
                                )
                                if (!nextTr.kind.isAudio) {
                                    extraEffects += TransitionGlEffect(
                                        kind = nextTr.kind,
                                        cutUs = nextClip.timelineStartMs * 1_000L,
                                        halfDurUs = halfDurMs * 1_000L,
                                        isOutgoing = true
                                    )
                                } else if (seqIdx == 0) {
                                    extraAudioProcs += GainFadeAudioProcessor(
                                        clipDurationMs = spec.expectedOutputMs,
                                        fadeOutMs = halfDurMs
                                    )
                                }
                            }
                        }

                        if (seqIdx == 0) {
                            val needsTransform = clip.transformKeyframes.isNotEmpty() ||
                                !MotionKeyframeEngine.isTransformIdentity(clip.transform)
                            val needsAlpha = clip.transformKeyframes.isNotEmpty() ||
                                (clip.transform.opacity * track.opacity) < 0.999f
                            if (needsTransform) {
                                extraEffects += ClipTransformGlEffect(clip, outW, outH, flipOnly = false)
                            }
                            if (needsAlpha) {
                                extraEffects += ClipOpacityRgbEffect(clip, track.opacity)
                            }
                        } else if (clip.transform.flipH || clip.transform.flipV ||
                            clip.transformKeyframes.any { it.transform.flipH || it.transform.flipV }
                        ) {
                            extraEffects += ClipTransformGlEffect(clip, outW, outH, flipOnly = true)
                        }
                        items += if (extraEffects.isNotEmpty() || extraAudioProcs.isNotEmpty()) {
                            baseItem.buildUpon()
                                .setEffects(
                                    Effects(
                                        baseItem.effects.audioProcessors + extraAudioProcs,
                                        baseItem.effects.videoEffects + extraEffects
                                    )
                                )
                                .build()
                        } else {
                            baseItem
                        }
                        coveredMs += spec.expectedOutputMs
                    }
                    val tailGap = (totalTimelineMs - coveredMs).coerceAtLeast(0L)
                    if (tailGap >= 80L && nleVideoTracks.size > 1) {
                        val swatch = bgSwatchFile ?: writeSolidBgSwatchPng(context, bgColorInt).also { bgSwatchFile = it }
                        items += buildBackgroundFillItem(swatch, tailGap, exportFps)
                    }

                    val trackSet = if (seqIdx == 0) {
                        setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO, androidx.media3.common.C.TRACK_TYPE_VIDEO)
                    } else {
                        setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                    }
                    sequences += EditedMediaItemSequence.Builder(trackSet).addItems(items).build()
                    trackTransforms += track to sortedClips.firstOrNull()
                }
            } else if (legacyClips.isNotEmpty()) {
                val specs = computeVideoClipSpecs(legacyClips, totalTimelineMs)
                if (specs.isEmpty()) return false
                val editedItems = specs.map { spec ->
                    buildEditedMediaItem(
                        spec = spec,
                        outWidth = outW,
                        outHeight = outH,
                        exportFps = exportFps,
                        removeAudio = false
                    )
                }
                sequences += EditedMediaItemSequence.Builder(
                    setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO, androidx.media3.common.C.TRACK_TYPE_VIDEO)
                ).addItems(editedItems).build()
            } else {
                val swatch = bgSwatchFile ?: writeSolidBgSwatchPng(context, bgColorInt).also { bgSwatchFile = it }
                val fillItem = buildBackgroundFillItem(swatch, totalTimelineMs.coerceAtLeast(500L), exportFps)
                sequences += EditedMediaItemSequence.Builder(
                    setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                ).addItem(fillItem).build()
            }

            // Append multi-track audio stems (A1..An) with silence gap padding & Gain/Fade/Pan DSP
            audibleAudioTracks.forEach { audioTrack ->
                val trackVol = NleTimelineEngine.effectiveAudioTrackGain(audioTrack, allAudioTracks)
                val audioItems = mutableListOf<EditedMediaItem>()
                var coveredMs = 0L
                val sortedAudio = audioTrack.clips
                    .filter { it.audioUri.isNotBlank() }
                    .sortedBy { it.timelineStartMs }

                for (aIdx in sortedAudio.indices) {
                    val aClip = sortedAudio[aIdx]
                    val prevAudio = sortedAudio.getOrNull(aIdx - 1)
                    val nextAudio = sortedAudio.getOrNull(aIdx + 1)
                    val gapMs = (aClip.timelineStartMs - coveredMs).coerceAtLeast(0L)
                    if (gapMs >= 40L) {
                        val unitFile = silenceUnitFile ?: WavHeader.writeSilenceWav(
                            targetFile = File(context.cacheDir, "ff_silence_unit_${System.currentTimeMillis()}.wav"),
                            durationMs = 1_000L,
                            sampleRate = 44100,
                            channels = 2
                        ).also { silenceUnitFile = it }
                        appendSilenceGapItems(audioItems, unitFile, gapMs)
                        coveredMs += gapMs
                    }
                    val cutFadeInMs = if (prevAudio != null &&
                        abs(aClip.timelineStartMs - prevAudio.timelineEndMs) <= NleTimelineEngine.CUT_BOUNDARY_TOLERANCE_MS &&
                        aClip.inTransition != null &&
                        aClip.inTransition.durationMs > 0L
                    ) {
                        TransitionEngine.computeEffectiveHalfWindowMs(
                            outgoingDurationMs = prevAudio.durationMs,
                            incomingDurationMs = aClip.durationMs,
                            requestedDurationMs = aClip.inTransition.durationMs
                        )
                    } else 0L
                    val cutFadeOutMs = if (nextAudio != null &&
                        abs(nextAudio.timelineStartMs - aClip.timelineEndMs) <= NleTimelineEngine.CUT_BOUNDARY_TOLERANCE_MS &&
                        nextAudio.inTransition != null &&
                        nextAudio.inTransition.durationMs > 0L
                    ) {
                        TransitionEngine.computeEffectiveHalfWindowMs(
                            outgoingDurationMs = aClip.durationMs,
                            incomingDurationMs = nextAudio.durationMs,
                            requestedDurationMs = nextAudio.inTransition.durationMs
                        )
                    } else 0L
                    val effectiveClip = aClip.copy(
                        fadeInMs = maxOf(aClip.fadeInMs, cutFadeInMs),
                        fadeOutMs = maxOf(aClip.fadeOutMs, cutFadeOutMs)
                    )
                    val (item, expectedOutMs) = buildAudioEditedMediaItem(effectiveClip, trackVol, audioTrack.pan)
                    audioItems += item
                    coveredMs += expectedOutMs
                }

                if (audioItems.isNotEmpty()) {
                    sequences += EditedMediaItemSequence.Builder(
                        setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO)
                    ).addItems(audioItems).build()
                }
            }

            val compositionBuilder = Composition.Builder(sequences)
            if (trackTransforms.size > 1) {
                compositionBuilder.setVideoCompositorSettings(object : VideoCompositorSettings {
                    override fun getOutputSize(inputSizes: MutableList<androidx.media3.common.util.Size>): androidx.media3.common.util.Size {
                        return androidx.media3.common.util.Size(outW, outH)
                    }

                    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                        if (inputId == 0) return StaticOverlaySettings.Builder().build()
                        val entry = trackTransforms.getOrNull(inputId) ?: return StaticOverlaySettings.Builder().build()
                        val (track, _) = entry
                        val ptMs = presentationTimeUs / 1_000L
                        val activeClip = track.clips
                            .filter { it.kind == VisualClipKind.VIDEO }
                            .firstOrNull { ptMs in it.timelineStartMs until it.timelineEndMs }
                        val tr = activeClip?.let { MotionKeyframeEngine.evaluateTransformAt(it, ptMs) }
                            ?: NleTransform(opacity = track.opacity)
                        val alpha = if (activeClip == null) 0f else (tr.opacity * track.opacity).coerceIn(0f, 1f)
                        val rawSettings = StaticOverlaySettings.Builder()
                            .setAlphaScale(alpha)
                            .setScale(tr.scaleX.coerceIn(0.05f, 6f), tr.scaleY.coerceIn(0.05f, 6f))
                            .setRotationDegrees(-tr.rotationDeg)
                            .setBackgroundFrameAnchor(tr.xPct * 2f - 1f, 1f - tr.yPct * 2f)
                            .build()
                        return ForwardedOverlaySettings(rawSettings)
                    }
                })
            }
            if (stickerOverlays.isNotEmpty()) {
                compositionBuilder.setEffects(Effects(emptyList(), listOf(OverlayEffect(stickerOverlays))))
            }

            return runTransformerOnMainLooper(
                context = context.applicationContext,
                composition = compositionBuilder.build(),
                outputFile = outputFile,
                onProgress = onProgress
            )
        } finally {
            allocatedBitmaps.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            bgSwatchFile?.let { file -> runCatching { file.delete() } }
            silenceUnitFile?.let { file -> runCatching { file.delete() } }
        }
    }

    private fun appendSilenceGapItems(
        outItems: MutableList<EditedMediaItem>,
        silenceUnitFile: File,
        gapMs: Long
    ) {
        var rem = gapMs.coerceAtLeast(40L)
        val uri = Uri.fromFile(silenceUnitFile)
        while (rem > 0L) {
            val chunkMs = minOf(rem, 1_000L)
            val mBuilder = MediaItem.Builder().setUri(uri)
            if (chunkMs < 1_000L) {
                mBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0L)
                        .setEndPositionMs(chunkMs.coerceAtLeast(40L))
                        .build()
                )
            }
            val silentProc = GainFadeAudioProcessor(
                clipDurationMs = chunkMs,
                clipGain = 0f,
                trackVolume = 0f
            )
            outItems += EditedMediaItem.Builder(mBuilder.build())
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(silentProc), emptyList()))
                .build()
            rem -= chunkMs
        }
    }

    private fun buildAudioEditedMediaItem(
        clip: NleAudioClip,
        trackVolume: Float,
        trackPan: Float
    ): Pair<EditedMediaItem, Long> {
        val safeSpeed = clip.speed.coerceIn(0.25f, 4.0f)
        val startMs = clip.sourceStartMs.coerceAtLeast(0L)
        val desiredSrcSpanMs = (clip.durationMs.coerceAtLeast(100L) * safeSpeed).roundToLong().coerceAtLeast(50L)
        val availSrcSpanMs = if (clip.sourceDurationMs > startMs + 50L) {
            clip.sourceDurationMs - startMs
        } else {
            desiredSrcSpanMs
        }
        val actualSrcSpanMs = minOf(desiredSrcSpanMs, availSrcSpanMs).coerceAtLeast(50L)
        val expectedOutputMs = (actualSrcSpanMs / safeSpeed).roundToLong().coerceAtLeast(50L)
        val clipEndMs = startMs + actualSrcSpanMs

        val mBuilder = MediaItem.Builder()
            .setUri(toPlayableUri(clip.audioUri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(clipEndMs)
                    .build()
            )
        val proc = GainFadeAudioProcessor(
            clipDurationMs = expectedOutputMs,
            clipGain = clip.gain,
            trackVolume = trackVolume,
            fadeInMs = clip.fadeInMs,
            fadeOutMs = clip.fadeOutMs,
            pan = trackPan
        )
        val itemBuilder = EditedMediaItem.Builder(mBuilder.build())
            .setRemoveVideo(true)
            .setEffects(Effects(listOf(proc), emptyList()))
        if (abs(safeSpeed - 1.0f) > 0.01f) {
            itemBuilder.setSpeed(SpeedParameters(constantSpeedProvider(safeSpeed), /* shouldMaintainPitch = */ true))
        }
        return itemBuilder.build() to expectedOutputMs
    }

    internal fun nleClipToExportSpec(clip: NleVisualClip): VideoClipExportSpec {
        val safeSpeed = clip.speed.coerceIn(0.25f, 4.0f)
        val startMs = clip.sourceStartMs.coerceAtLeast(0L)
        val desiredSourceSpanMs = (clip.durationMs.coerceAtLeast(100L) * safeSpeed).roundToLong().coerceAtLeast(50L)
        val availSourceSpanMs = if (clip.sourceDurationMs > startMs + 50L) {
            clip.sourceDurationMs - startMs
        } else {
            desiredSourceSpanMs
        }
        val actualSourceSpanMs = minOf(desiredSourceSpanMs, availSourceSpanMs).coerceAtLeast(50L)
        val expectedOutputMs = (actualSourceSpanMs / safeSpeed).roundToLong().coerceAtLeast(50L)
        return VideoClipExportSpec(
            clipId = clip.id,
            uri = clip.sourceUri.orEmpty(),
            clipStartMs = startMs,
            clipEndMs = startMs + actualSourceSpanMs,
            speed = safeSpeed,
            expectedOutputMs = expectedOutputMs
        )
    }

    private fun decodeStickerBitmap(pathOrUri: String?): Bitmap? {
        if (pathOrUri.isNullOrBlank()) return null
        return runCatching {
            val file = File(pathOrUri)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        }.getOrNull()
    }

    private fun buildEditedMediaItem(
        spec: VideoClipExportSpec,
        outWidth: Int,
        outHeight: Int,
        exportFps: Int,
        removeAudio: Boolean = false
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
            .setRemoveAudio(removeAudio)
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

    private fun prepareTightStickerTextureBitmap(
        rawBitmap: Bitmap,
        outWidth: Int,
        outHeight: Int,
        transform: NleTransform
    ): Bitmap {
        val (fitW, fitH) = computeFittedSize(rawBitmap.width, rawBitmap.height, outWidth, outHeight)
        val dstW = minOf(rawBitmap.width, fitW).coerceAtLeast(2)
        val dstH = minOf(rawBitmap.height, fitH).coerceAtLeast(2)
        if (dstW == rawBitmap.width && dstH == rawBitmap.height && !transform.flipH && !transform.flipV &&
            rawBitmap.config == Bitmap.Config.ARGB_8888
        ) {
            return rawBitmap
        }
        val out = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val m = Matrix().apply {
            val sx = (dstW.toFloat() / rawBitmap.width.coerceAtLeast(1)) * if (transform.flipH) -1f else 1f
            val sy = (dstH.toFloat() / rawBitmap.height.coerceAtLeast(1)) * if (transform.flipV) -1f else 1f
            postScale(sx, sy, rawBitmap.width / 2f, rawBitmap.height / 2f)
            postTranslate((dstW - rawBitmap.width) / 2f, (dstH - rawBitmap.height) / 2f)
        }
        canvas.drawBitmap(rawBitmap, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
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
        return prepareTransformedStickerOverlayBitmap(
            sticker = sticker,
            outWidth = outWidth,
            outHeight = outHeight,
            transform = NleTransform(
                xPct = 0.5f,
                yPct = 0.5f,
                scaleX = 1.0f,
                scaleY = 1.0f,
                rotationDeg = 0f,
                opacity = opacity,
                flipH = flipH,
                flipV = flipV
            )
        )
    }

    /**
     * Computes exact sticker placement rectangle in unrotated local space centered at
     * `(xPct * outWidth, yPct * outHeight)` for 1:1 stage-preview vs Media3-export parity.
     */
    fun computeTransformedStickerBounds(
        stickerWidth: Int,
        stickerHeight: Int,
        outWidth: Int,
        outHeight: Int,
        transform: NleTransform
    ): RectF {
        val safeW = outWidth.coerceAtLeast(2)
        val safeH = outHeight.coerceAtLeast(2)
        val (baseW, baseH) = computeFittedSize(stickerWidth, stickerHeight, safeW, safeH)
        val drawW = baseW * transform.scaleX.coerceIn(0.1f, 5.0f)
        val drawH = baseH * transform.scaleY.coerceIn(0.1f, 5.0f)
        val cx = transform.xPct * safeW
        val cy = transform.yPct * safeH
        return RectF(cx - drawW / 2f, cy - drawH / 2f, cx + drawW / 2f, cy + drawH / 2f)
    }

    /**
     * Builds the exact 2D affine [Matrix] mapping `[0..stickerWidth] x [0..stickerHeight]` onto
     * `[0..outWidth] x [0..outHeight]` matching Compose `graphicsLayer` transforms 1:1.
     */
    fun computeStickerTransformMatrix(
        stickerWidth: Int,
        stickerHeight: Int,
        outWidth: Int,
        outHeight: Int,
        transform: NleTransform
    ): Matrix {
        val safeSrcW = stickerWidth.coerceAtLeast(1)
        val safeSrcH = stickerHeight.coerceAtLeast(1)
        val safeOutW = outWidth.coerceAtLeast(2)
        val safeOutH = outHeight.coerceAtLeast(2)
        val (baseW, baseH) = computeFittedSize(safeSrcW, safeSrcH, safeOutW, safeOutH)
        val cx = transform.xPct * safeOutW
        val cy = transform.yPct * safeOutH
        val sx = (baseW.toFloat() / safeSrcW.toFloat()) * transform.scaleX.coerceIn(0.1f, 5.0f) * (if (transform.flipH) -1f else 1f)
        val sy = (baseH.toFloat() / safeSrcH.toFloat()) * transform.scaleY.coerceIn(0.1f, 5.0f) * (if (transform.flipV) -1f else 1f)
        return Matrix().apply {
            postTranslate(-safeSrcW / 2f, -safeSrcH / 2f)
            postScale(sx, sy)
            postRotate(transform.rotationDeg)
            postTranslate(cx, cy)
        }
    }

    /**
     * Renders an arbitrary transformed Drawing Sticker (`xPct, yPct, scaleX, scaleY, rotationDeg,
     * opacity, flipH, flipV`) onto an `[outWidth]x[outHeight]` ARGB_8888 transparent canvas.
     */
    fun prepareTransformedStickerOverlayBitmap(
        sticker: Bitmap,
        outWidth: Int,
        outHeight: Int,
        transform: NleTransform
    ): Bitmap {
        val safeW = outWidth.coerceAtLeast(2)
        val safeH = outHeight.coerceAtLeast(2)
        val canvasBmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        canvasBmp.eraseColor(Color.TRANSPARENT)

        val canvas = Canvas(canvasBmp)
        val matrix = computeStickerTransformMatrix(
            stickerWidth = sticker.width,
            stickerHeight = sticker.height,
            outWidth = safeW,
            outHeight = safeH,
            transform = transform
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (transform.opacity.coerceIn(0f, 1f) * 255).roundToInt().coerceIn(0, 255)
        }
        canvas.drawBitmap(sticker, matrix, paint)
        return canvasBmp
    }
}
