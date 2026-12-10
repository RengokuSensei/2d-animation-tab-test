// SPDX-License-Identifier: AGPL-3.0-only
// MeterBallistics and stereo meter bar design adapted from klipp (https://github.com/Flabbjaxaren/klipp,
// GPL-3.0-only), combined under GPL-3.0 Section 13 / AGPL-3.0 Section 13.
package com.example.frameforge.audio

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.example.frameforge.ui.theme.StudioTheme
import kotlinx.coroutines.isActive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10

/**
 * dBFS peak ballistics (`-60..0 dBFS` range, `24 dB/s` release, `1.5s` peak hold, `2.0s` clip lamp),
 * derived from `klipp` (`GPL-3.0`).
 */
class MeterBallistics {
    var db = FLOOR_DB
        private set
    var holdDb = FLOOR_DB
        private set
    private var holdLeft = 0.0
    private var clipLeft = 0.0

    val clipped: Boolean get() = clipLeft > 0.0
    val moving: Boolean get() = db > FLOOR_DB || holdDb > FLOOR_DB || clipped

    fun update(peak: Float, dtSec: Double) {
        val target = toDb(peak)
        db = if (target >= db) target else maxOf(target, db - RELEASE_DB * dtSec)
        if (target >= holdDb) {
            holdDb = target
            holdLeft = HOLD_S
        } else {
            holdLeft = (holdLeft - dtSec).coerceAtLeast(0.0)
            if (holdLeft <= 0.0) {
                holdDb = maxOf(db, holdDb - RELEASE_DB * dtSec)
            }
        }
        clipLeft = if (peak >= CLIP_THRESHOLD) CLIP_S else maxOf(0.0, clipLeft - dtSec)
    }

    companion object {
        const val FLOOR_DB = -60.0
        const val RELEASE_DB = 24.0
        const val HOLD_S = 1.5
        const val CLIP_S = 2.0
        const val CLIP_THRESHOLD = 0.999f

        fun toDb(peak: Float): Double {
            return if (peak <= 1e-6f) FLOOR_DB else (20.0 * log10(peak.toDouble())).coerceIn(FLOOR_DB, 6.0)
        }

        fun frac(db: Double): Float {
            return ((db - FLOOR_DB) / -FLOOR_DB).toFloat().coerceIn(0f, 1f)
        }
    }
}

/**
 * Thread-safe peak ring buffer synchronized with Media3 audio playback timestamps.
 * Supports multi-source aggregation (e.g., master video + audio tracks) using max peak windowing.
 */
object AudioMeters {
    private const val MAX_TRACKS = 8
    private const val LEFT = MAX_TRACKS
    private const val RIGHT = MAX_TRACKS + 1
    private const val RING_SIZE = 256
    private const val WINDOW_US = 60_000L

    private val times = Array(MAX_TRACKS + 2) { LongArray(RING_SIZE) }
    private val peaks = Array(MAX_TRACKS + 2) { FloatArray(RING_SIZE) }
    private val heads = IntArray(MAX_TRACKS + 2)

    @Volatile private var lastHeardUs = Long.MIN_VALUE
    @Volatile private var lastReportedNs = 0L
    @Volatile private var isPlaying = false

    private fun put(ring: Int, timeUs: Long, peak: Float) = synchronized(this) {
        val h = heads[ring]
        times[ring][h] = timeUs
        peaks[ring][h] = peak.coerceIn(0f, 1.5f)
        heads[ring] = (h + 1) % RING_SIZE
    }

    fun reportTrack(trackIdx: Int, timeUs: Long, peak: Float) {
        if (trackIdx in 0 until MAX_TRACKS) put(trackIdx, timeUs, peak)
    }

    fun reportMaster(timeUs: Long, left: Float, right: Float) {
        val wallUs = System.nanoTime() / 1_000L
        put(LEFT, wallUs, left)
        put(RIGHT, wallUs, right)
        lastHeardUs = wallUs
        lastReportedNs = System.nanoTime()
    }

    fun setPlaying(playing: Boolean) {
        isPlaying = playing
        if (playing) lastReportedNs = System.nanoTime()
    }

    fun sampleMaster(): Pair<Float, Float> {
        if (!isPlaying || lastHeardUs == Long.MIN_VALUE) return 0f to 0f
        val nowUs = System.nanoTime() / 1_000L
        return readMaxInWindow(LEFT, nowUs) to readMaxInWindow(RIGHT, nowUs)
    }

    private fun readMaxInWindow(ring: Int, nowUs: Long): Float = synchronized(this) {
        val lo = nowUs - WINDOW_US
        val hi = nowUs + 80_000L
        var best = 0f
        for (i in 0 until RING_SIZE) {
            val t = times[ring][i]
            if (t in lo..hi && peaks[ring][i] > best) {
                best = peaks[ring][i]
            }
        }
        return best
    }

    fun clear() = synchronized(this) {
        for (r in times.indices) {
            times[r].fill(0L)
            peaks[r].fill(0f)
            heads[r] = 0
        }
        lastHeardUs = Long.MIN_VALUE
        isPlaying = false
    }
}

/**
 * Forwarding Media3 [AudioSink] wrapper measuring stereo L/R PCM peaks right before Android AudioTrack output.
 */
@OptIn(UnstableApi::class)
class MeterForwardingAudioSink(
    delegate: AudioSink
) : ForwardingAudioSink(delegate) {

    private var encoding = C.ENCODING_PCM_16BIT
    private var channels = 2
    private var sampleRate = 44100
    @Volatile private var currentVolume = 1.0f

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        super.configure(audioSinkConfig)
        val inputFormat = audioSinkConfig.format
        encoding = inputFormat.pcmEncoding
        channels = inputFormat.channelCount.coerceAtLeast(1)
        sampleRate = inputFormat.sampleRate.coerceAtLeast(1)
    }

    override fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        super.setVolume(volume)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val pos = buffer.position()
        val handled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val consumedEnd = buffer.position()
        if (consumedEnd > pos) {
            runCatching { measureStereo(buffer, pos, consumedEnd, presentationTimeUs) }
        }
        return handled
    }

    private fun measureStereo(buf: ByteBuffer, from: Int, to: Int, timeUs: Long) {
        val bytes = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val ch = channels
        val frameBytes = bytes * ch
        if (frameBytes <= 0) return
        val frames = (to - from) / frameBytes
        if (frames <= 0) return

        val dup = buf.duplicate().order(ByteOrder.nativeOrder())
        val step = if (frames > 256) frames / 64 else 1
        var lPeak = 0f
        var rPeak = 0f
        var f = 0
        while (f < frames) {
            val at = from + f * frameBytes
            for (c in 0 until ch) {
                val v = if (bytes == 2) abs(dup.getShort(at + c * 2) / 32768f) else abs(dup.getFloat(at + c * 4))
                if (ch == 1) {
                    if (v > lPeak) lPeak = v
                    if (v > rPeak) rPeak = v
                } else if (c % 2 == 0) {
                    if (v > lPeak) lPeak = v
                } else {
                    if (v > rPeak) rPeak = v
                }
            }
            f += step
        }
        val scale = currentVolume
        AudioMeters.reportMaster(timeUs, lPeak * scale, rPeak * scale)
    }
}

/**
 * Slim dual L/R vertical dBFS stereo meter matching Concept Board #2 (`StudioTheme`).
 */
@Composable
fun StereoLevelMeterBar(
    playing: Boolean,
    recordingLevel: Float = 0f,
    isRecording: Boolean = false,
    modifier: Modifier = Modifier
) {
    val meters = remember { Array(2) { MeterBallistics() } }
    val frameClock = remember { mutableLongStateOf(0L) }

    LaunchedEffect(playing, isRecording) {
        AudioMeters.setPlaying(playing)
        var lastNs = 0L
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = if (lastNs == 0L) 0.0 else ((now - lastNs) / 1e9).coerceAtMost(0.1)
            lastNs = now
            val (l, r) = if (isRecording) {
                recordingLevel to recordingLevel
            } else {
                AudioMeters.sampleMaster()
            }
            meters[0].update(l, dt)
            meters[1].update(r, dt)
            frameClock.longValue = now
            if (!playing && !isRecording && meters.none { it.moving }) break
        }
    }

    Canvas(modifier = modifier.testTag("stereo_level_meter")) {
        frameClock.longValue
        val active = playing || isRecording || meters.any { it.moving }
        drawRoundRect(
            color = StudioTheme.SidebarSurface.copy(alpha = if (active) 0.95f else 0.75f),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(6.dp.toPx())
        )
        val pad = 3.dp.toPx()
        val gap = 2.5.dp.toPx()
        val barW = (size.width - pad * 2f - gap) / 2f
        val lampH = 4.dp.toPx()
        val top = pad + lampH + gap
        val h = (size.height - top - pad).coerceAtLeast(10f)

        val tickColor = Color.White.copy(alpha = 0.2f)
        for (db in doubleArrayOf(0.0, -6.0, -12.0, -24.0, -48.0)) {
            val y = top + h * (1f - MeterBallistics.frac(db))
            drawLine(tickColor, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 0.8f)
        }

        val trackBg = Color.White.copy(alpha = 0.08f)
        for (k in 0..1) {
            val x = pad + k * (barW + gap)
            drawMeterChannel(meters[k], x, barW, top, h, trackBg)
            drawRoundRect(
                color = if (meters[k].clipped) StudioTheme.ErrorRed else trackBg,
                topLeft = Offset(x, pad),
                size = Size(barW, lampH),
                cornerRadius = CornerRadius(1.5.dp.toPx())
            )
        }
    }
}

private fun DrawScope.drawMeterChannel(
    m: MeterBallistics,
    x: Float,
    w: Float,
    top: Float,
    h: Float,
    bg: Color
) {
    drawRoundRect(bg, Offset(x, top), Size(w, h), CornerRadius(w / 2f))
    val f = MeterBallistics.frac(m.db)
    if (f > 0f) {
        val zones = listOf(-12.0 to StudioTheme.MeterGreen, -3.0 to StudioTheme.MeterYellow, 6.0 to StudioTheme.ErrorRed)
        var lo = 0f
        for ((edgeDb, col) in zones) {
            val hi = minOf(f, MeterBallistics.frac(edgeDb))
            if (hi > lo) {
                drawRect(col, Offset(x, top + h * (1f - hi)), Size(w, h * (hi - lo)))
            }
            lo = maxOf(lo, hi)
            if (lo >= f) break
        }
    }
    if (m.holdDb > MeterBallistics.FLOOR_DB) {
        val y = top + h * (1f - MeterBallistics.frac(m.holdDb))
        val holdColor = when {
            m.holdDb > -3.0 -> StudioTheme.ErrorRed
            m.holdDb > -12.0 -> StudioTheme.MeterYellow
            else -> StudioTheme.MeterGreen
        }
        drawRect(holdColor, Offset(x, y - 1.dp.toPx()), Size(w, 1.5.dp.toPx()))
    }
}
