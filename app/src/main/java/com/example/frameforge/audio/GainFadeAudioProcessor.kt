// SPDX-License-Identifier: AGPL-3.0-only
// Original Media3 BaseAudioProcessor implementation; constant-power sin/cos ramp curve inspired by
// klipp (https://github.com/Flabbjaxaren/klipp, GPL-3.0-only).
package com.example.frameforge.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Media3 [BaseAudioProcessor] applying clip gain, track volume, constant-power `sin`/`cos`
 * fade-in / fade-out curves (`klipp` style), and stereo balance panning (`-1..+1`) in both
 * `16-bit PCM` and `float PCM` pipelines (used identically in preview and export).
 */
@OptIn(UnstableApi::class)
class GainFadeAudioProcessor(
    private val clipDurationMs: Long,
    private val clipGain: Float = 1.0f,
    private val trackVolume: Float = 1.0f,
    private val fadeInMs: Long = 0L,
    private val fadeOutMs: Long = 0L,
    private val pan: Float = 0.0f,
    private val reportMeterTrackIndex: Int = -1
) : BaseAudioProcessor() {

    private var framesOut = 0L
    private var startOffsetUs = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val ch = fmt.channelCount.coerceAtLeast(1)
        val bytesPerSample = if (fmt.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frames = inputBuffer.remaining() / (ch * bytesPerSample)
        if (frames <= 0) return

        val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.nativeOrder())
        val sampleRate = fmt.sampleRate.coerceAtLeast(1).toDouble()

        val clampedPan = pan.coerceIn(-1f, 1f)
        val panLeft = if (clampedPan <= 0f) 1f else (1f - clampedPan).coerceIn(0f, 1f)
        val panRight = if (clampedPan >= 0f) 1f else (1f + clampedPan).coerceIn(0f, 1f)
        val blockFrames = (fmt.sampleRate / 100).coerceAtLeast(1)
        var trackPeak = 0f

        for (f in 0 until frames) {
            val localMs = ((startOffsetUs / 1_000.0) + ((framesOut + f) * 1_000.0 / sampleRate)).toLong()
            val envelope = computeEnvelopeGain(
                localMs = localMs,
                clipDurationMs = clipDurationMs,
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs
            )
            val baseGain = (clipGain.coerceIn(0f, 2f) * trackVolume.coerceIn(0f, 2f) * envelope)

            for (c in 0 until ch) {
                val chPan = when {
                    ch == 1 -> 1f
                    c % 2 == 0 -> panLeft
                    else -> panRight
                }
                val g = baseGain * chPan
                if (bytesPerSample == 2) {
                    val sample = inBuf.short
                    val scaled = (sample * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    out.putShort(scaled.toShort())
                    if (reportMeterTrackIndex >= 0) {
                        val a = abs(scaled) / 32768f
                        if (a > trackPeak) trackPeak = a
                    }
                } else {
                    val scaled = (inBuf.float * g).coerceIn(-1.5f, 1.5f)
                    out.putFloat(scaled)
                    if (reportMeterTrackIndex >= 0) {
                        val a = abs(scaled)
                        if (a > trackPeak) trackPeak = a
                    }
                }
            }

            if (reportMeterTrackIndex >= 0 && ((f + 1) % blockFrames == 0 || f == frames - 1)) {
                val blockTimeUs = startOffsetUs + (((framesOut + f) * 1_000_000L) / fmt.sampleRate.coerceAtLeast(1))
                AudioMeters.reportTrack(reportMeterTrackIndex, blockTimeUs, trackPeak)
                trackPeak = 0f
            }
        }

        framesOut += frames
        out.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        framesOut = 0L
        val off = streamMetadata.positionOffsetUs
        startOffsetUs = if (off > 0L && off < clipDurationMs * 1_000L) off else 0L
    }

    override fun onReset() {
        framesOut = 0L
        startOffsetUs = 0L
    }

    companion object {
        /** Constant-power `sin`/`cos` fade curve (`0..1`) at [localMs] inside [clipDurationMs]. */
        fun computeEnvelopeGain(
            localMs: Long,
            clipDurationMs: Long,
            fadeInMs: Long,
            fadeOutMs: Long
        ): Float {
            val dur = clipDurationMs.coerceAtLeast(1L)
            val t = localMs.coerceIn(0L, dur)
            var gain = 1.0f
            if (fadeInMs > 0L && t < fadeInMs) {
                val p = (t.toDouble() / fadeInMs.toDouble()).coerceIn(0.0, 1.0)
                gain *= sin(p * PI / 2.0).toFloat()
            }
            if (fadeOutMs > 0L && t > dur - fadeOutMs) {
                val rem = (dur - t).coerceAtLeast(0L)
                val p = (rem.toDouble() / fadeOutMs.toDouble()).coerceIn(0.0, 1.0)
                gain *= sin(p * PI / 2.0).toFloat()
            }
            return gain.coerceIn(0f, 1f)
        }
    }
}

/**
 * Real-time lock-free gain (`0..2x`) and stereo pan (`-1..+1`) [BaseAudioProcessor] for live
 * [androidx.media3.exoplayer.ExoPlayer] preview slots without rebuilding players on slider moves.
 */
@OptIn(UnstableApi::class)
class LiveMixAudioProcessor : BaseAudioProcessor() {

    @Volatile var gain: Float = 1.0f
    @Volatile var pan: Float = 0.0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val ch = fmt.channelCount.coerceAtLeast(1)
        val bytesPerSample = if (fmt.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frames = inputBuffer.remaining() / (ch * bytesPerSample)
        if (frames <= 0) return

        val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.nativeOrder())
        val baseGain = gain.coerceIn(0f, 2f)
        val p = pan.coerceIn(-1f, 1f)
        val panLeft = if (p <= 0f) 1f else (1f - p).coerceIn(0f, 1f)
        val panRight = if (p >= 0f) 1f else (1f + p).coerceIn(0f, 1f)

        for (f in 0 until frames) {
            for (c in 0 until ch) {
                val chPan = when {
                    ch == 1 -> 1f
                    c % 2 == 0 -> panLeft
                    else -> panRight
                }
                val g = baseGain * chPan
                if (bytesPerSample == 2) {
                    val scaled = (inBuf.short * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    out.putShort(scaled.toShort())
                } else {
                    out.putFloat((inBuf.float * g).coerceIn(-1.5f, 1.5f))
                }
            }
        }
        out.flip()
    }
}
