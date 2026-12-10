package com.example.frameforge.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import com.example.frameforge.preflight.EngineThreads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Bounded LRU timeline filmstrip thumbnail cache (`<= 12 MB`, max `96px` height) decoding
 * strip frames strictly off the UI thread on [EngineThreads.decodeDispatcher].
 */
object VideoFilmstripCache {

    private const val MAX_CACHE_BYTES = 12 * 1024 * 1024
    private const val THUMB_MAX_HEIGHT = 96
    private val decodeScope = CoroutineScope(SupervisorJob() + EngineThreads.decodeDispatcher)

    private val lru = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount.coerceAtLeast(1024)
        }
    }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun peekOrRequest(sourcePath: String, timeUs: Long): Bitmap? {
        if (sourcePath.isBlank()) return null
        // Bucket timestamps to 250ms steps to maximize LRU hit rate during pinch-zoom
        val bucketMs = ((timeUs / 1_000L) / 250L) * 250L
        val key = "$sourcePath|$bucketMs"
        lru.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        if (inFlight.add(key)) {
            decodeScope.launch(EngineThreads.decodeDispatcher) {
                try {
                    val decoded = decodeSmallThumb(sourcePath, bucketMs * 1_000L)
                    if (decoded != null) {
                        lru.put(key, decoded)
                        _revision.value = _revision.value + 1L
                    }
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return null
    }

    private fun decodeSmallThumb(sourcePath: String, timeUs: Long): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(sourcePath)
            val raw = mmr.getFrameAtTime(timeUs.coerceAtLeast(0L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val scale = if (raw.height > THUMB_MAX_HEIGHT) {
                THUMB_MAX_HEIGHT.toFloat() / raw.height.toFloat()
            } else {
                1f
            }
            if (scale >= 0.99f) {
                raw
            } else {
                val w = (raw.width * scale).toInt().coerceAtLeast(16)
                val h = THUMB_MAX_HEIGHT
                val scaled = Bitmap.createScaledBitmap(raw, w, h, true)
                if (scaled !== raw && !raw.isRecycled) raw.recycle()
                scaled
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    fun clear() {
        lru.evictAll()
        inFlight.clear()
        _revision.value = _revision.value + 1L
    }
}
