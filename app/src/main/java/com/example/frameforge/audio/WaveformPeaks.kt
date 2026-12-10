// SPDX-License-Identifier: AGPL-3.0-only
// WaveformPeaks.fromPcm() adapted from videomator (https://git.naxod.com/luca/videomator, AGPL-3.0-only);
// streaming WAV and MediaExtractor/MediaCodec extractors are original FrameForge implementations.
package com.example.frameforge.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.example.frameforge.preflight.EngineThreads
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Memory-bounded PCM peak decimation helper (`<= 256` buckets) inspired by `videomator` (`AGPL-3.0`).
 * Supports pure PCM ShortArrays, fast-path streaming WAV files, and MediaExtractor/MediaCodec decoding
 * for MP3/AAC/M4A/OGG/MP4 without holding uncompressed audio buffers in RAM.
 */
object WaveformPeaks {

    const val MAX_BUCKETS = 256

    fun fromPcm(pcm: ShortArray, channels: Int, count: Int): List<Float> {
        val ch = channels.coerceAtLeast(1)
        val safeCount = count.coerceIn(1, MAX_BUCKETS)
        val out = FloatArray(safeCount)
        val frames = pcm.size / ch
        if (frames == 0) return out.toList()
        val per = frames.toFloat() / safeCount
        for (i in 0 until safeCount) {
            val from = (i * per).toInt()
            val to = ((i + 1) * per).toInt().coerceAtMost(frames).coerceAtLeast(from + 1)
            var peak = 0
            for (f in from until to) {
                for (c in 0 until ch) {
                    val v = abs(pcm[f * ch + c].toInt())
                    if (v > peak) peak = v
                }
            }
            out[i] = (peak / 32768f).coerceIn(0f, 1f)
        }
        return out.toList()
    }

    suspend fun extractFromFile(
        filePath: String,
        bucketCount: Int = 140
    ): Pair<Long, List<Float>> = withContext(EngineThreads.audioDispatcher) {
        val safeBuckets = bucketCount.coerceIn(16, MAX_BUCKETS)
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) return@withContext 0L to List(safeBuckets) { 0.1f }

        if (filePath.endsWith(".wav", ignoreCase = true)) {
            val wavRes = runCatching { extractFromWavStreaming(file, safeBuckets) }.getOrNull()
            if (wavRes != null && wavRes.first > 0L) return@withContext wavRes
        }

        val codecRes = runCatching { extractWithMediaCodecStreaming(filePath, safeBuckets) }.getOrNull()
        if (codecRes != null && codecRes.first > 0L) return@withContext codecRes

        val fallbackDur = probeAudioDurationMs(filePath)
        fallbackDur to List(safeBuckets) { 0.2f }
    }

    private fun extractFromWavStreaming(file: File, bucketCount: Int): Pair<Long, List<Float>>? {
        if (file.length() < WavHeader.HEADER_BYTES) return null
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(WavHeader.HEADER_BYTES)
            raf.readFully(hdr)
            if (String(hdr, 0, 4) != "RIFF" || String(hdr, 8, 4) != "WAVE") return null
            val channels = (hdr[22].toInt() and 0xFF) or ((hdr[23].toInt() and 0xFF) shl 8)
            val sampleRate = (hdr[24].toInt() and 0xFF) or
                ((hdr[25].toInt() and 0xFF) shl 8) or
                ((hdr[26].toInt() and 0xFF) shl 16) or
                ((hdr[27].toInt() and 0xFF) shl 24)
            val bits = (hdr[34].toInt() and 0xFF) or ((hdr[35].toInt() and 0xFF) shl 8)
            if (channels <= 0 || sampleRate <= 0 || bits != 16) return null

            val dataBytes = (file.length() - WavHeader.HEADER_BYTES).coerceAtLeast(0L)
            val totalFrames = (dataBytes / (channels * 2L)).coerceAtLeast(1L)
            val durationMs = (totalFrames * 1_000L) / sampleRate
            val peaks = FloatArray(bucketCount)
            val buf = ByteArray(8192)
            var frameIndex = 0L

            while (true) {
                val read = raf.read(buf)
                if (read <= 0) break
                var i = 0
                while (i + channels * 2 <= read) {
                    var frameMax = 0
                    for (c in 0 until channels) {
                        val s = (buf[i + c * 2].toInt() and 0xFF) or (buf[i + c * 2 + 1].toInt() shl 8)
                        val signed = if (s >= 0x8000) s - 0x10000 else s
                        val absV = abs(signed)
                        if (absV > frameMax) frameMax = absV
                    }
                    val bucket = ((frameIndex * bucketCount) / totalFrames).toInt().coerceIn(0, bucketCount - 1)
                    val norm = (frameMax / 32768f).coerceIn(0f, 1f)
                    if (norm > peaks[bucket]) peaks[bucket] = norm
                    frameIndex++
                    i += channels * 2
                }
            }
            return durationMs to peaks.toList()
        }
    }

    private fun extractWithMediaCodecStreaming(filePath: String, bucketCount: Int): Pair<Long, List<Float>>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(filePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null
            extractor.selectTrack(audioTrackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(100_000L)
            } else {
                probeAudioDurationMs(filePath).coerceAtLeast(100L) * 1_000L
            }
            val durationMs = (durationUs / 1_000L).coerceAtLeast(100L)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val peaks = FloatArray(bucketCount)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var decodedFrames = 0

            while (!outputDone && decodedFrames < 1_000_000) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val sb = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val bucket = ((info.presentationTimeUs.coerceIn(0L, durationUs) * bucketCount) / durationUs)
                                .toInt()
                                .coerceIn(0, bucketCount - 1)
                            var maxPeak = 0
                            val step = if (sb.remaining() > 512) 4 else 1
                            var idx = 0
                            while (idx < sb.remaining()) {
                                val v = abs(sb.get(idx).toInt())
                                if (v > maxPeak) maxPeak = v
                                idx += step
                            }
                            val norm = (maxPeak / 32768f).coerceIn(0f, 1f)
                            if (norm > peaks[bucket]) peaks[bucket] = norm
                            decodedFrames++
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
            return durationMs to peaks.toList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun probeAudioDurationMs(filePath: String): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(filePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { mmr.release() }
        }
    }
}
