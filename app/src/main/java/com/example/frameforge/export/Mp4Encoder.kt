package com.example.frameforge.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.File

/**
 * Hardware-accelerated MP4 (H.264/AVC) video encoder for Android.
 * Encodes animation frames into a standard playable .mp4 container with strictly
 * monotonic normalized presentation timestamps across both active and EOS drain loops.
 */
class Mp4Encoder {

    companion object {
        /** Computes strictly monotonic frame PTS in microseconds from 0. */
        fun normalizePresentationTimeUs(outputFrameIndex: Long, frameDurationUs: Long): Long {
            val safeIndex = outputFrameIndex.coerceAtLeast(0L)
            val safeDuration = frameDurationUs.coerceAtLeast(1L)
            return safeIndex * safeDuration
        }
    }

    fun encodeFramesToMp4(
        frames: List<Bitmap>,
        outputFile: File,
        fps: Int = 24,
        bitRate: Int = 4_000_000
    ): Boolean {
        if (frames.isEmpty()) return false
        return encodeWithProvider(
            outputFile = outputFile,
            width = frames[0].width,
            height = frames[0].height,
            totalFrames = frames.size,
            fps = fps,
            bitRate = bitRate,
            recycleAfterDraw = false,
            frameProvider = { index -> frames.getOrNull(index) }
        )
    }

    /**
     * Streams frames dynamically via [frameProvider] and recycles each returned Bitmap after draw
     * so multi-second 1080p/4K renders remain within tablet heap limits.
     */
    fun encodeStreamingMp4(
        outputFile: File,
        width: Int,
        height: Int,
        totalFrames: Int,
        fps: Int = 24,
        bitRate: Int = 6_000_000,
        frameProvider: (frameIndex: Int) -> Bitmap?
    ): Boolean {
        if (totalFrames <= 0) return false
        return encodeWithProvider(
            outputFile = outputFile,
            width = width,
            height = height,
            totalFrames = totalFrames,
            fps = fps,
            bitRate = bitRate,
            recycleAfterDraw = true,
            frameProvider = frameProvider
        )
    }

    private fun encodeWithProvider(
        outputFile: File,
        width: Int,
        height: Int,
        totalFrames: Int,
        fps: Int,
        bitRate: Int,
        recycleAfterDraw: Boolean,
        frameProvider: (frameIndex: Int) -> Bitmap?
    ): Boolean {
        val encWidth = (width / 2) * 2
        val encHeight = (height / 2) * 2
        if (encWidth <= 0 || encHeight <= 0 || totalFrames <= 0) return false

        val safeFps = fps.coerceAtLeast(1)
        val frameDurationUs = 1_000_000L / safeFps
        val mimeType = MediaFormat.MIMETYPE_VIDEO_AVC

        var mediaCodec: MediaCodec? = null
        var mediaMuxer: MediaMuxer? = null
        var inputSurface: Surface? = null
        var trackIndex = -1
        var muxerStarted = false
        var muxedFrameIndex = 0L

        fun drainEncoder(waitForEos: Boolean) {
            val codec = mediaCodec ?: return
            val muxer = mediaMuxer ?: return
            val bufferInfo = MediaCodec.BufferInfo()
            val timeoutUs = if (waitForEos) 20_000L else 10_000L

            while (true) {
                val status = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!waitForEos) break
                    // Give hardware encoder a bounded retry window during EOS flush
                    val retryStatus = codec.dequeueOutputBuffer(bufferInfo, 50_000L)
                    if (retryStatus < 0) break
                    if (!processOutputBuffer(codec, muxer, retryStatus, bufferInfo)) {
                        break
                    }
                    continue
                } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxerStarted) {
                        throw RuntimeException("MediaFormat changed after MediaMuxer started")
                    }
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (status >= 0) {
                    val encodedData = codec.getOutputBuffer(status)
                        ?: throw RuntimeException("Encoder output buffer was null")

                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }

                    if (bufferInfo.size > 0 && muxerStarted) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        // Re-stamp PTS monotonically across BOTH normal and EOS flush loops so
                        // raw monotonic surface uptime never leaks into the MP4 container duration.
                        bufferInfo.presentationTimeUs =
                            normalizePresentationTimeUs(muxedFrameIndex, frameDurationUs)
                        muxedFrameIndex++
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }

                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(status, false)
                    if (isEos) break
                }
            }
        }

        try {
            val format = MediaFormat.createVideoFormat(mimeType, encWidth, encHeight).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, safeFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            mediaCodec = MediaCodec.createEncoderByType(mimeType).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }
            mediaMuxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            for (i in 0 until totalFrames) {
                val frame = frameProvider(i) ?: break
                val surface = inputSurface ?: break
                val canvas: Canvas = surface.lockHardwareCanvas()
                try {
                    canvas.drawColor(Color.WHITE)
                    if (frame.width != encWidth || frame.height != encHeight) {
                        val scaled = Bitmap.createScaledBitmap(frame, encWidth, encHeight, true)
                        try {
                            canvas.drawBitmap(scaled, 0f, 0f, null)
                        } finally {
                            if (scaled !== frame) scaled.recycle()
                        }
                    } else {
                        canvas.drawBitmap(frame, 0f, 0f, null)
                    }
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }

                if (recycleAfterDraw && !frame.isRecycled) {
                    frame.recycle()
                }

                drainEncoder(waitForEos = false)
            }

            mediaCodec.signalEndOfInputStream()
            drainEncoder(waitForEos = true)
            return muxedFrameIndex > 0L
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        } finally {
            try {
                inputSurface?.release()
            } catch (_: Exception) {}
            try {
                mediaCodec?.stop()
            } catch (_: Exception) {}
            try {
                mediaCodec?.release()
            } catch (_: Exception) {}
            if (mediaMuxer != null) {
                if (muxerStarted) {
                    try {
                        mediaMuxer.stop()
                    } catch (_: Exception) {}
                }
                try {
                    mediaMuxer.release()
                } catch (_: Exception) {}
            }
        }
    }

    private fun processOutputBuffer(
        codec: MediaCodec,
        muxer: MediaMuxer,
        status: Int,
        bufferInfo: MediaCodec.BufferInfo
    ): Boolean {
        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
        codec.releaseOutputBuffer(status, false)
        return !isEos
    }
}
