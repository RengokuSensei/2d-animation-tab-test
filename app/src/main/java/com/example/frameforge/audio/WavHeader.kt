// SPDX-License-Identifier: AGPL-3.0-only
// Adapted from videomator (https://git.naxod.com/luca/videomator, AGPL-3.0-only):
// RIFF/WAVE header writer and patchSizes(); extended with writeSilenceWav() for Media3 gaps.
package com.example.frameforge.audio

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Canonical 16-bit PCM RIFF/WAVE header writer and silent-gap WAV generator.
 * Pure JVM helper (no Android APIs) for unit testing, [MicRecorder], and Media3 gap padding.
 */
object WavHeader {

    const val HEADER_BYTES = 44

    fun write(os: OutputStream, channels: Int, sampleRate: Int, dataBytes: Int) {
        os.write(headerBytes(channels, sampleRate, dataBytes))
    }

    fun write(file: RandomAccessFile, channels: Int, sampleRate: Int, dataBytes: Int) {
        file.write(headerBytes(channels, sampleRate, dataBytes))
    }

    fun headerBytes(channels: Int, sampleRate: Int, dataBytes: Int): ByteArray {
        val header = ByteArray(HEADER_BYTES)
        var p = 0

        fun ascii(s: String) {
            for (c in s) header[p++] = c.code.toByte()
        }
        fun u16(v: Int) {
            header[p++] = (v and 0xFF).toByte()
            header[p++] = ((v shr 8) and 0xFF).toByte()
        }
        fun u32(v: Int) {
            header[p++] = (v and 0xFF).toByte()
            header[p++] = ((v shr 8) and 0xFF).toByte()
            header[p++] = ((v shr 16) and 0xFF).toByte()
            header[p++] = ((v shr 24) and 0xFF).toByte()
        }

        ascii("RIFF")
        u32(36 + dataBytes)
        ascii("WAVE")
        ascii("fmt ")
        u32(16)
        u16(1) // PCM
        u16(channels)
        u32(sampleRate)
        u32(sampleRate * channels * 2)
        u16(channels * 2)
        u16(16)
        ascii("data")
        u32(dataBytes)
        return header
    }

    fun patchSizes(file: RandomAccessFile, dataBytes: Int) {
        file.seek(4)
        writeU32(file, 36 + dataBytes)
        file.seek(40)
        writeU32(file, dataBytes)
    }

    /** Writes a silent 16-bit PCM WAV of [durationMs] for clean timeline gap padding in Media3 sequences. */
    fun writeSilenceWav(
        targetFile: File,
        durationMs: Long,
        sampleRate: Int = 44100,
        channels: Int = 2
    ): File {
        val totalFrames = ((durationMs.coerceAtLeast(50L) * sampleRate) / 1_000L).toInt().coerceAtLeast(1)
        val dataBytes = totalFrames * channels * 2
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { out ->
            write(out, channels, sampleRate, dataBytes)
            val zeros = ByteArray(minOf(dataBytes, 8192))
            var remaining = dataBytes
            while (remaining > 0) {
                val chunk = minOf(remaining, zeros.size)
                out.write(zeros, 0, chunk)
                remaining -= chunk
            }
        }
        return targetFile
    }

    private fun writeU32(file: RandomAccessFile, v: Int) {
        file.write(v and 0xFF)
        file.write((v shr 8) and 0xFF)
        file.write((v shr 16) and 0xFF)
        file.write((v shr 24) and 0xFF)
    }
}
