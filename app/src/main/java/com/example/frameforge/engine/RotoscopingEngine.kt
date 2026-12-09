package com.example.frameforge.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import com.example.frameforge.media.IVideoRenderer
import com.example.frameforge.media.VideoFrameSample
import com.example.frameforge.media.VideoPrepareState
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.VideoRotoscopingTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.min

/**
 * Video Rotoscoping & PiP Stage Renderer.
 * Implements [IVideoRenderer] using [VideoFrameCache] as synchronous export / legacy fallback.
 */
object RotoscopingEngine : IVideoRenderer {

    private val _prepareState = MutableStateFlow(VideoPrepareState.IDLE)
    override val prepareState: StateFlow<VideoPrepareState> = _prepareState.asStateFlow()

    override val frameRevision: StateFlow<Long>
        get() = VideoFrameCache.decodeRevision

    private val _activeVideoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    override val activeVideoSize: StateFlow<Pair<Int, Int>?> = _activeVideoSize.asStateFlow()

    override fun resolveActiveClip(
        frameIndex: Int,
        totalFrames: Int,
        track: VideoRotoscopingTrack
    ): A2VideoClip? {
        if (!track.isEnabled || !track.pipTransform.isVisible || track.clips.isEmpty()) return null
        val safeTotal = totalFrames.coerceAtLeast(1)
        val playPct = if (safeTotal > 1) {
            (frameIndex.toFloat() / (safeTotal - 1)) * 100f
        } else 0f
        val realClips = track.clips.filter { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        if (realClips.isEmpty()) return null
        return realClips.find { playPct in it.startPct..it.endPct }
            ?: realClips.find { it.id == track.selectedClipId }
            ?: realClips.firstOrNull()
    }

    override fun computeSourceTimeUs(
        clip: A2VideoClip,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int
    ): Long = VideoFrameCache.computeSourceTimeUs(clip, frameIndex, totalFrames, fps)

    override fun getFrame(
        context: Context?,
        clip: A2VideoClip,
        sourceTimeUs: Long,
        syncForExport: Boolean
    ): VideoFrameSample {
        val clipUri = clip.videoUri ?: return VideoFrameSample(
            bitmap = null,
            sourceTimeUs = sourceTimeUs,
            state = VideoPrepareState.IDLE,
            isStaleLastValidFrame = false
        )
        val bmp = if (context != null) {
            if (syncForExport) {
                VideoFrameCache.getFrameSyncForExport(context, clipUri, sourceTimeUs, exactSeek = true)
            } else {
                VideoFrameCache.peekOrRequestAsync(context, clipUri, sourceTimeUs, exactSeek = false)
            }
        } else null
        if (bmp != null && !bmp.isRecycled) {
            _activeVideoSize.value = bmp.width to bmp.height
            _prepareState.value = VideoPrepareState.READY
        } else if (context != null) {
            _prepareState.value = VideoPrepareState.BUFFERING
        }
        return VideoFrameSample(
            bitmap = bmp,
            sourceTimeUs = sourceTimeUs,
            state = _prepareState.value,
            isStaleLastValidFrame = false
        )
    }

    private val referenceCache = LruCache<Int, Bitmap>(16)

    private val pipBgPaint = Paint().apply {
        color = Color.argb(210, 15, 23, 42)
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private val hudTextPaint = Paint().apply {
        color = Color.argb(235, 248, 250, 252)
        isAntiAlias = true
        typeface = android.graphics.Typeface.MONOSPACE
    }

    /**
     * Renders the Video Stage PiP or Full Canvas Underlay for imported real video clips.
     * When [syncForExport] is false (UI preview), relies strictly on non-blocking cache lookups
     * and background async decoding so Compose draw passes never hitch or ANR.
     */
    override fun renderVideoStagePiP(
        canvas: Canvas,
        docWidth: Int,
        docHeight: Int,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int,
        track: VideoRotoscopingTrack,
        context: Context?,
        syncForExport: Boolean
    ) {
        val safeTotal = totalFrames.coerceAtLeast(1)
        val activeClip = resolveActiveClip(frameIndex, safeTotal, track) ?: return

        val isUnderlay = track.pipTransform.isUnderlayMode || track.isUnderlay
        val dstRect = if (isUnderlay) {
            RectF(0f, 0f, docWidth.toFloat(), docHeight.toFloat())
        } else {
            val w = track.pipTransform.width.coerceIn(120f, docWidth.toFloat())
            val h = track.pipTransform.height.coerceIn(80f, docHeight.toFloat())
            RectF(
                track.pipTransform.x.coerceIn(0f, (docWidth - w).coerceAtLeast(0f)),
                track.pipTransform.y.coerceIn(0f, (docHeight - h).coerceAtLeast(0f)),
                track.pipTransform.x.coerceIn(0f, (docWidth - w).coerceAtLeast(0f)) + w,
                track.pipTransform.y.coerceIn(0f, (docHeight - h).coerceAtLeast(0f)) + h
            )
        }

        val sourceTimeUs = computeSourceTimeUs(
            clip = activeClip,
            frameIndex = frameIndex,
            totalFrames = safeTotal,
            fps = fps
        )

        val videoBmp = getFrame(
            context = context,
            clip = activeClip,
            sourceTimeUs = sourceTimeUs,
            syncForExport = syncForExport
        ).bitmap

        canvas.save()
        if (!isUnderlay) {
            val clipPath = Path().apply {
                addRoundRect(dstRect, 14f, 14f, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
        } else {
            canvas.clipRect(dstRect)
        }

        if (videoBmp != null && !videoBmp.isRecycled) {
            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (track.opacity * 255).toInt().coerceIn(10, 255)
            }
            // Preserve source aspect ratio centered inside dstRect (letterboxed cleanly)
            if (isUnderlay) {
                canvas.drawColor(Color.argb((track.opacity * 255).toInt().coerceIn(0, 255), 0, 0, 0))
            } else {
                canvas.drawRect(dstRect, pipBgPaint)
            }
            val scale = min(dstRect.width() / videoBmp.width.coerceAtLeast(1), dstRect.height() / videoBmp.height.coerceAtLeast(1))
            val drawW = videoBmp.width * scale
            val drawH = videoBmp.height * scale
            val left = dstRect.centerX() - drawW / 2f
            val top = dstRect.centerY() - drawH / 2f
            val fittedRect = RectF(left, top, left + drawW, top + drawH)
            val srcRect = Rect(0, 0, videoBmp.width, videoBmp.height)
            canvas.drawBitmap(videoBmp, srcRect, fittedRect, bitmapPaint)
        } else if (!isUnderlay) {
            canvas.drawRect(dstRect, pipBgPaint)
            hudTextPaint.textSize = 14f
            canvas.drawText(
                "Loading ${activeClip.title}...",
                dstRect.left + 14f,
                dstRect.centerY(),
                hudTextPaint
            )
        }

        if (!isUnderlay) {
            hudTextPaint.textSize = 13f
            val badgeText = "${activeClip.title} [${activeClip.speed}x]"
            canvas.drawText(badgeText, dstRect.left + 12f, dstRect.top + 22f, hudTextPaint)
        }

        canvas.restore()

        if (!isUnderlay) {
            val borderPaint = Paint().apply {
                color = activeClip.colorHex.toInt()
                strokeWidth = 2.5f
                style = Paint.Style.STROKE
                isAntiAlias = true
            }
            canvas.drawRoundRect(dstRect, 14f, 14f, borderPaint)
        }
    }

    /**
     * Kept for backward compatibility; real video frames are rendered exclusively via [renderVideoStagePiP].
     * Never paints fake silhouette artwork over user strokes when no real video is imported.
     */
    @Suppress("UNUSED_PARAMETER")
    fun renderRotoscopingFrame(
        canvas: Canvas,
        docWidth: Int,
        docHeight: Int,
        frameIndex: Int,
        track: VideoRotoscopingTrack
    ) {
        // Deliberately no-op so user drawings are never obscured by procedural placeholder silhouettes.
    }

    override fun clearCache() {
        referenceCache.evictAll()
        VideoFrameCache.clear()
        _prepareState.value = VideoPrepareState.IDLE
        _activeVideoSize.value = null
    }
}
