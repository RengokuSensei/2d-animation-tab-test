package com.example.frameforge.painting

import android.graphics.Bitmap
import android.graphics.Color
import com.example.frameforge.model.FillRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Scanline Flood Fill with morphological Close-Gap bridging and merged FillRect extraction.
 * Synthesized from SimurghPhotoEditor (FloodFillScanline) + ImageToolbox (merged rect runs).
 * Runs off the UI thread on EngineThreads.renderDispatcher.
 */
object ScanlineFillEngine {

    private const val MAX_FILL_RECTS = 24_000

    /**
     * Direct in-place scanline fill on a Bitmap (replaces naive pixel-by-pixel BFS).
     */
    fun fillBitmap(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        fillColor: Int,
        tolerance: Int = 32,
        closeGapPx: Int = 0
    ): Int {
        val rects = computeFillRects(
            referenceBitmap = bitmap,
            seedX = startX,
            seedY = startY,
            fillColor = fillColor,
            tolerance = tolerance,
            closeGapPx = closeGapPx,
            docWidth = bitmap.width,
            docHeight = bitmap.height
        )
        if (rects.isEmpty()) return 0
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (r in rects) {
            val l = r.left.coerceIn(0, w)
            val right = r.right.coerceIn(0, w)
            val t = r.top.coerceIn(0, h)
            val b = r.bottom.coerceIn(0, h)
            for (y in t until b) {
                val rowOff = y * w
                for (x in l until right) {
                    pixels[rowOff + x] = fillColor
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        return rects.size
    }

    /**
     * Computes merged [FillRect] regions in document pixel coordinates `(0..docWidth, 0..docHeight)`
     * by flood-filling on [referenceBitmap] with optional Close-Gap dilation (`0..6 px`).
     *
     * Note: [referenceBitmap] may be scaled down from document resolution (e.g. 1080p vs 4K),
     * in which case coordinates are cleanly scaled back to [docWidth] x [docHeight].
     */
    fun computeFillRects(
        referenceBitmap: Bitmap,
        seedX: Int,
        seedY: Int,
        fillColor: Int,
        tolerance: Int = 32,
        closeGapPx: Int = 2,
        docWidth: Int = referenceBitmap.width,
        docHeight: Int = referenceBitmap.height
    ): List<FillRect> {
        val w = referenceBitmap.width
        val h = referenceBitmap.height
        if (w <= 0 || h <= 0 || docWidth <= 0 || docHeight <= 0) return emptyList()

        val sx = ((seedX.toFloat() / docWidth) * w).toInt().coerceIn(0, w - 1)
        val sy = ((seedY.toFloat() / docHeight) * h).toInt().coerceIn(0, h - 1)

        val pixels = IntArray(w * h)
        referenceBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val targetColor = pixels[sy * w + sx]
        if (colorsMatch(targetColor, fillColor, 4)) return emptyList()

        val tol = tolerance.coerceIn(0, 128)
        val gap = closeGapPx.coerceIn(0, 6)

        // 1. Identify barrier pixels (pixels that do NOT match seed region color).
        val baseBarrier = BooleanArray(w * h)
        for (i in pixels.indices) {
            baseBarrier[i] = !colorsMatch(pixels[i], targetColor, tol)
        }
        if (baseBarrier[sy * w + sx]) return emptyList()

        // 2. Morphological Close-Gap: dilate barrier mask so pinholes <= 2*gap px bridge cleanly.
        val effectiveBarrier = if (gap > 0) {
            val dilated = dilateMaskSeparable(baseBarrier, w, h, gap)
            // If the seed pixel itself fell inside the dilated margin near a line, fall back to smaller/zero gap
            if (dilated[sy * w + sx]) baseBarrier else dilated
        } else {
            baseBarrier
        }

        // 3. Fast array-backed Scanline Flood Fill (zero LinkedList boxing).
        val filled = BooleanArray(w * h)
        val stackX = IntArray(max(4096, w * 4))
        val stackY = IntArray(max(4096, w * 4))
        var sp = 0

        fun push(px: Int, py: Int) {
            if (sp < stackX.size) {
                stackX[sp] = px
                stackY[sp] = py
                sp++
            }
        }

        push(sx, sy)
        while (sp > 0) {
            sp--
            val cx = stackX[sp]
            val cy = stackY[sp]
            val rowOff = cy * w
            if (filled[rowOff + cx] || effectiveBarrier[rowOff + cx]) continue

            var leftX = cx
            while (leftX > 0 && !effectiveBarrier[rowOff + leftX - 1] && !filled[rowOff + leftX - 1]) {
                leftX--
            }
            var rightX = cx
            while (rightX < w - 1 && !effectiveBarrier[rowOff + rightX + 1] && !filled[rowOff + rightX + 1]) {
                rightX++
            }

            var spanAbove = false
            var spanBelow = false
            for (x in leftX..rightX) {
                filled[rowOff + x] = true
                if (cy > 0) {
                    val upValid = !effectiveBarrier[(cy - 1) * w + x] && !filled[(cy - 1) * w + x]
                    if (!spanAbove && upValid) {
                        push(x, cy - 1)
                        spanAbove = true
                    } else if (spanAbove && !upValid) {
                        spanAbove = false
                    }
                }
                if (cy < h - 1) {
                    val downValid = !effectiveBarrier[(cy + 1) * w + x] && !filled[(cy + 1) * w + x]
                    if (!spanBelow && downValid) {
                        push(x, cy + 1)
                        spanBelow = true
                    } else if (spanBelow && !downValid) {
                        spanBelow = false
                    }
                }
            }
        }

        // 4. Zero-Halo Margin Recovery: expand filled mask back up to `!baseBarrier` so no white gap
        // separates the fill from thin line art when Close-Gap dilation was active.
        val finalMask = if (gap > 0 && effectiveBarrier !== baseBarrier) {
            val expanded = dilateMaskSeparable(filled, w, h, gap)
            for (i in expanded.indices) {
                if (baseBarrier[i]) expanded[i] = false
            }
            expanded
        } else {
            filled
        }

        // 5. Extract horizontal scanline runs and coalesce vertically identical spans (ImageToolbox pattern).
        val rawRuns = ArrayList<SpanRun>(1024)
        for (y in 0 until h) {
            val rowOff = y * w
            var x = 0
            while (x < w) {
                if (!finalMask[rowOff + x]) {
                    x++
                    continue
                }
                val startX = x
                while (x < w && finalMask[rowOff + x]) {
                    x++
                }
                rawRuns.add(SpanRun(startX, x, y))
            }
        }
        if (rawRuns.isEmpty()) return emptyList()

        rawRuns.sortWith(compareBy<SpanRun>({ it.left }, { it.right }, { it.y }))

        val scaleX = docWidth.toFloat() / w.toFloat()
        val scaleY = docHeight.toFloat() / h.toFloat()
        val merged = ArrayList<FillRect>(min(rawRuns.size, MAX_FILL_RECTS))

        var cur = rawRuns[0]
        var endY = cur.y + 1
        for (i in 1 until rawRuns.size) {
            val next = rawRuns[i]
            if (next.left == cur.left && next.right == cur.right && next.y == endY) {
                endY = next.y + 1
            } else {
                merged.add(scaleRect(cur.left, cur.y, cur.right, endY, scaleX, scaleY, docWidth, docHeight))
                if (merged.size >= MAX_FILL_RECTS) break
                cur = next
                endY = next.y + 1
            }
        }
        if (merged.size < MAX_FILL_RECTS) {
            merged.add(scaleRect(cur.left, cur.y, cur.right, endY, scaleX, scaleY, docWidth, docHeight))
        }
        return merged
    }

    private data class SpanRun(val left: Int, val right: Int, val y: Int)

    private fun scaleRect(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        scaleX: Float,
        scaleY: Float,
        docWidth: Int,
        docHeight: Int
    ): FillRect {
        if (scaleX == 1f && scaleY == 1f) {
            return FillRect(left, top, right, bottom)
        }
        return FillRect(
            left = (left * scaleX).toInt().coerceIn(0, docWidth),
            top = (top * scaleY).toInt().coerceIn(0, docHeight),
            right = kotlin.math.ceil((right * scaleX).toDouble()).toInt().coerceIn(0, docWidth),
            bottom = kotlin.math.ceil((bottom * scaleY).toDouble()).toInt().coerceIn(0, docHeight)
        )
    }

    /**
     * Two-pass separable box dilation in O(W * H) regardless of radius.
     */
    internal fun dilateMaskSeparable(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        if (radius <= 0) return src.copyOf()
        val horiz = BooleanArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            var countdown = 0
            for (x in 0 until w) {
                if (src[rowOff + x]) countdown = radius + 1
                if (countdown > 0) {
                    horiz[rowOff + x] = true
                    countdown--
                }
            }
            countdown = 0
            for (x in w - 1 downTo 0) {
                if (src[rowOff + x]) countdown = radius + 1
                if (countdown > 0) {
                    horiz[rowOff + x] = true
                    countdown--
                }
            }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var countdown = 0
            for (y in 0 until h) {
                val idx = y * w + x
                if (horiz[idx]) countdown = radius + 1
                if (countdown > 0) {
                    out[idx] = true
                    countdown--
                }
            }
            countdown = 0
            for (y in h - 1 downTo 0) {
                val idx = y * w + x
                if (horiz[idx]) countdown = radius + 1
                if (countdown > 0) {
                    out[idx] = true
                    countdown--
                }
            }
        }
        return out
    }

    internal fun colorsMatch(c1: Int, c2: Int, tolerance: Int): Boolean {
        if (c1 == c2) return true
        val dr = abs(Color.red(c1) - Color.red(c2))
        val dg = abs(Color.green(c1) - Color.green(c2))
        val db = abs(Color.blue(c1) - Color.blue(c2))
        val da = abs(Color.alpha(c1) - Color.alpha(c2))
        return max(max(dr, dg), max(db, da)) <= tolerance
    }
}
