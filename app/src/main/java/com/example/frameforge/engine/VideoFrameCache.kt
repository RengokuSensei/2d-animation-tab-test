package com.example.frameforge.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import com.example.frameforge.log.AppLogger
import com.example.frameforge.model.A2VideoClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.math.roundToLong

object VideoFrameCache {

    private val lruCache = object : LruCache<String, Bitmap>(32) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
            // Avoid premature recycle() while UI Canvas may still reference the bitmap in the current draw pass
        }
    }

    private val decodeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FrameForge-VideoDecode").apply { isDaemon = true }
    }

    private val inFlightKeys = Collections.synchronizedSet(mutableSetOf<String>())
    private val _decodeRevision = MutableStateFlow(0L)
    val decodeRevision: StateFlow<Long> = _decodeRevision.asStateFlow()

    private var currentUriStr: String? = null
    private var retriever: MediaMetadataRetriever? = null

    /**
     * Maps a timeline [frameIndex] inside a clip's [startPct..endPct] window into the
     * source video's microsecond position, respecting [sourceStartMs], [sourceDurationMs],
     * and playback [speed].
     */
    fun computeSourceTimeUs(
        frameIndex: Int,
        totalFrames: Int,
        fps: Int,
        startPct: Float,
        endPct: Float,
        sourceStartMs: Long,
        sourceDurationMs: Long,
        speed: Float
    ): Long {
        val safeFps = fps.coerceIn(1, 120)
        val safeTotal = totalFrames.coerceAtLeast(1)
        val playPct = if (safeTotal > 1) {
            (frameIndex.toFloat() / (safeTotal - 1)) * 100f
        } else {
            0f
        }
        val spanPct = (endPct - startPct).coerceAtLeast(0.1f)
        val clipLocalRatio = ((playPct - startPct) / spanPct).coerceIn(0f, 1f)
        val safeSpeed = speed.coerceIn(0.1f, 8f)

        val clipStartUs = sourceStartMs.coerceAtLeast(0L) * 1000L
        if (sourceDurationMs > 0L) {
            val totalTimelineUs = ((safeTotal.toLong() * 1_000_000L) / safeFps) * (spanPct / 100f)
            val elapsedUs = (totalTimelineUs * clipLocalRatio * safeSpeed).roundToLong()
            val maxSourceUs = (sourceDurationMs * 1000L - 1000L).coerceAtLeast(0L)
            return (clipStartUs + elapsedUs).coerceIn(0L, maxSourceUs)
        }

        val frameTimelineUs = (((frameIndex.coerceAtLeast(0).toDouble() * 1_000_000.0) / safeFps) * safeSpeed).roundToLong()
        return (clipStartUs + frameTimelineUs).coerceAtLeast(0L)
    }

    fun computeSourceTimeUs(clip: A2VideoClip, frameIndex: Int, totalFrames: Int, fps: Int): Long {
        return computeSourceTimeUs(
            frameIndex = frameIndex,
            totalFrames = totalFrames,
            fps = fps,
            startPct = clip.startPct,
            endPct = clip.endPct,
            sourceStartMs = clip.sourceStartMs,
            sourceDurationMs = clip.sourceDurationMs,
            speed = clip.speed
        )
    }

    /**
     * Non-blocking lookup safe for Compose UI draw passes. Returns cached Bitmap if available;
     * otherwise schedules background extraction and increments [decodeRevision] on completion.
     */
    fun peekOrRequestAsync(
        context: Context,
        videoUriStr: String,
        sourceTimeUs: Long,
        exactSeek: Boolean = false
    ): Bitmap? {
        val bucketUs = (sourceTimeUs / 33_333L) * 33_333L
        val key = "$videoUriStr#$bucketUs#${if (exactSeek) 1 else 0}"
        lruCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        if (inFlightKeys.add(key)) {
            val appCtx = context.applicationContext
            decodeExecutor.execute {
                try {
                    val bmp = extractFrameInternal(appCtx, videoUriStr, sourceTimeUs, exactSeek)
                    if (bmp != null && !bmp.isRecycled) {
                        lruCache.put(key, bmp)
                        _decodeRevision.value = _decodeRevision.value + 1L
                    }
                } finally {
                    inFlightKeys.remove(key)
                }
            }
        }
        return null
    }

    /** Synchronous frame fetch strictly for background export threads (`Dispatchers.IO`). */
    fun getFrameSyncForExport(
        context: Context,
        videoUriStr: String,
        sourceTimeUs: Long,
        exactSeek: Boolean = true
    ): Bitmap? {
        val bucketUs = (sourceTimeUs / 33_333L) * 33_333L
        val key = "$videoUriStr#$bucketUs#${if (exactSeek) 1 else 0}"
        lruCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        val bmp = extractFrameInternal(context.applicationContext, videoUriStr, sourceTimeUs, exactSeek)
        if (bmp != null && !bmp.isRecycled) {
            lruCache.put(key, bmp)
        }
        return bmp
    }

    /** Backward-compatible synchronous helper for background callers. */
    fun getFrame(context: Context, videoUriStr: String, frameIndex: Int, fps: Int): Bitmap? {
        val safeFps = fps.coerceIn(1, 60)
        val timeUs = (frameIndex.toLong().coerceAtLeast(0L) * 1_000_000L) / safeFps
        return getFrameSyncForExport(context, videoUriStr, timeUs, exactSeek = false)
    }

    @Synchronized
    private fun extractFrameInternal(
        context: Context,
        videoUriStr: String,
        timeUs: Long,
        exactSeek: Boolean
    ): Bitmap? {
        return try {
            if (currentUriStr != videoUriStr || retriever == null) {
                retriever?.release()
                retriever = MediaMetadataRetriever().apply {
                    when {
                        videoUriStr.startsWith("/") -> setDataSource(videoUriStr)
                        videoUriStr.startsWith("file://") -> setDataSource(videoUriStr.removePrefix("file://"))
                        else -> setDataSource(context, Uri.parse(videoUriStr))
                    }
                }
                currentUriStr = videoUriStr
            }

            val option = if (exactSeek) {
                MediaMetadataRetriever.OPTION_CLOSEST
            } else {
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            }
            retriever?.getFrameAtTime(timeUs.coerceAtLeast(0L), option)
        } catch (e: Exception) {
            AppLogger.e("VIDEO_DECODER", "Error extracting video frame at ${timeUs}us", e)
            null
        }
    }

    @Synchronized
    fun clear() {
        try {
            retriever?.release()
            retriever = null
            currentUriStr = null
            inFlightKeys.clear()
            lruCache.evictAll()
        } catch (_: Exception) {}
    }
}
