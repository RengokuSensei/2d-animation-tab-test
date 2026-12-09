package com.example.frameforge.media

import android.graphics.Bitmap
import android.graphics.Color
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import com.example.frameforge.cinema.ColorGradingState
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.ObjectTransformTrack
import kotlin.math.ceil

/**
 * Immutable deep-copied snapshot of cel/layer/grading state taken at export start so mid-export UI edits
 * never race with background Transformer frames. Released cleanly in `finally` / `release()`.
 */
class ImmutableCelExportSnapshot(
    val width: Int,
    val height: Int,
    val fps: Int,
    val totalFrames: Int,
    val backgroundColorArgb: Int,
    val layers: List<AnimationLayer>,
    val celsByFrame: Map<Int, List<DrawingCel>>,
    val colorGradingState: ColorGradingState,
    val objectTracks: List<ObjectTransformTrack>
) {
    fun celFrameIndexForPtsUs(presentationTimeUs: Long): Int {
        val safeFps = fps.coerceAtLeast(1)
        val safeTotal = totalFrames.coerceAtLeast(1)
        val idx = ((presentationTimeUs.coerceAtLeast(0L) * safeFps) + 500L) / 1_000_000L
        return idx.toInt().coerceIn(0, safeTotal - 1)
    }

    fun renderTransparentCelBitmap(frameIndex: Int): Bitmap {
        val frameCels = celsByFrame[frameIndex].orEmpty()
        return DrawingEngine.compositeFrame(
            width = width,
            height = height,
            frameIndex = frameIndex,
            layers = layers,
            cels = frameCels,
            backgroundColor = Color.TRANSPARENT,
            videoTrack = null, // Underlay is rendered underneath via Media3 pipeline
            pdfTrack = null,   // Rig & reference guides excluded
            totalFrames = totalFrames,
            colorGradingState = colorGradingState,
            context = null,
            objectTracks = objectTracks,
            fps = fps
        )
    }

    companion object {
        fun capture(
            project: AnimationProject,
            outWidth: Int,
            outHeight: Int,
            colorGradingState: ColorGradingState
        ): ImmutableCelExportSnapshot {
            val scaleX = outWidth.toFloat() / project.canvasWidth.coerceAtLeast(1).toFloat()
            val scaleY = outHeight.toFloat() / project.canvasHeight.coerceAtLeast(1).toFloat()
            val needsScale = kotlin.math.abs(scaleX - 1f) > 0.001f || kotlin.math.abs(scaleY - 1f) > 0.001f

            val copiedLayers = project.layers.map { it.copy() }
            val copiedCelsByFrame = project.cels
                .map { cel ->
                    val copiedStrokes = cel.strokes.map { stroke ->
                        val copiedPts = stroke.points.map { pt ->
                            if (needsScale) {
                                pt.copy(x = pt.x * scaleX, y = pt.y * scaleY)
                            } else {
                                pt.copy()
                            }
                        }
                        DrawingStroke(
                            id = stroke.id,
                            points = copiedPts,
                            colorArgb = stroke.colorArgb,
                            size = if (needsScale) stroke.size * minOf(scaleX, scaleY) else stroke.size,
                            opacity = stroke.opacity,
                            toolType = stroke.toolType
                        )
                    }
                    cel.copy(strokes = copiedStrokes)
                }
                .groupBy { it.frameIndex }

            val copiedTracks = project.objectTracks.map { track ->
                track.copy(keyframes = track.keyframes.map { it.copy() })
            }

            return ImmutableCelExportSnapshot(
                width = outWidth.coerceAtLeast(2),
                height = outHeight.coerceAtLeast(2),
                fps = project.fps.coerceAtLeast(1),
                totalFrames = project.totalFrames.coerceAtLeast(1),
                backgroundColorArgb = project.resolvedBackgroundColorInt(),
                layers = copiedLayers,
                celsByFrame = copiedCelsByFrame,
                colorGradingState = colorGradingState.copy(),
                objectTracks = copiedTracks
            )
        }
    }
}

/**
 * Frame-synced [BitmapOverlay] supplying per-frame transparent 2D cel bitmaps to Media3 [Transformer].
 * Cache size scales as `maxOf(6, ceil(outputFps / projectFps) + 2)` and safely retires evicted bitmaps
 * so held frames (e.g. 12fps cels in 60fps output) never thrash and memory stays strictly bounded.
 */
@OptIn(UnstableApi::class)
class CelTimelineBitmapOverlay(
    private var snapshot: ImmutableCelExportSnapshot?,
    outputFps: Int,
    previewCacheBudgetMb: Int = 128
) : BitmapOverlay() {

    val maxCacheEntries: Int = resolveCelCacheCapacity(
        projectFps = snapshot?.fps ?: 24,
        outputFps = outputFps,
        width = snapshot?.width ?: 1920,
        height = snapshot?.height ?: 1080,
        previewCacheBudgetMb = previewCacheBudgetMb
    )

    var peakCacheSizeObserved: Int = 0
        private set

    var rendersExecuted: Int = 0
        private set

    var cacheHitsObserved: Int = 0
        private set

    @Volatile
    var isReleased: Boolean = false
        private set

    private val retiredQueue = ArrayDeque<Bitmap>()
    private var fallbackEmptyBitmap: Bitmap? = null

    private val frameCache = object : LruCache<Int, Bitmap>(maxCacheEntries) {
        override fun entryRemoved(evicted: Boolean, key: Int?, oldValue: Bitmap?, newValue: Bitmap?) {
            if (oldValue != null && !oldValue.isRecycled && oldValue !== newValue) {
                retiredQueue.addLast(oldValue)
                // Keep 2 most recent retired frames briefly so BitmapOverlay.lastBitmap texture upload never touches recycled memory
                while (retiredQueue.size > 2) {
                    val stale = retiredQueue.removeFirst()
                    if (!stale.isRecycled) stale.recycle()
                }
            }
        }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val snap = snapshot
        if (isReleased || snap == null) {
            return fallbackEmptyBitmap ?: Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.TRANSPARENT)
                fallbackEmptyBitmap = it
            }
        }
        val celIndex = snap.celFrameIndexForPtsUs(presentationTimeUs)
        frameCache.get(celIndex)?.takeIf { !it.isRecycled }?.let { cached ->
            cacheHitsObserved++
            return cached
        }
        val rendered = snap.renderTransparentCelBitmap(celIndex)
        rendersExecuted++
        frameCache.put(celIndex, rendered)
        peakCacheSizeObserved = maxOf(peakCacheSizeObserved, frameCache.size())
        return rendered
    }

    override fun release() {
        try {
            super.release()
        } catch (_: Exception) {
        }
        disposeAllBitmaps()
    }

    fun disposeAllBitmaps() {
        isReleased = true
        frameCache.evictAll()
        while (retiredQueue.isNotEmpty()) {
            val bmp = retiredQueue.removeFirst()
            if (!bmp.isRecycled) bmp.recycle()
        }
        fallbackEmptyBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        fallbackEmptyBitmap = null
        snapshot = null
    }

    companion object {
        fun resolveCelCacheCapacity(
            projectFps: Int,
            outputFps: Int,
            width: Int = 1920,
            height: Int = 1080,
            previewCacheBudgetMb: Int = 128
        ): Int {
            val bitmapMb = (width.coerceAtLeast(2).toDouble() * height.coerceAtLeast(2).toDouble() * 4.0) /
                (1024.0 * 1024.0)
            val budgetCap = (previewCacheBudgetMb.coerceAtLeast(16) / bitmapMb).toInt().coerceIn(2, 16)
            val ratioPlusLookahead = ceil(outputFps.coerceAtLeast(1).toDouble() / projectFps.coerceAtLeast(1).toDouble())
                .toInt() + 2
            val desired = maxOf(6, ratioPlusLookahead)
            return desired.coerceAtMost(budgetCap).coerceAtLeast(2)
        }
    }
}
