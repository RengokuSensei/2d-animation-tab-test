// SPDX-License-Identifier: AGPL-3.0-only
// Adapted from videomator (https://git.naxod.com/luca/videomator, AGPL-3.0-only):
// 44.1 kHz 16-bit mono AudioRecord capture -> WAV with RMS level and elapsed time flows.
package com.example.frameforge.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.frameforge.log.AppLogger
import com.example.frameforge.preflight.EngineThreads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt

/**
 * Microphone voiceover recorder (derived from videomator `AGPL-3.0`):
 * captures 16-bit PCM mono at 44.1 kHz from [AudioRecord] directly into a persistent WAV file
 * and patches the RIFF header cleanly on stop while publishing live RMS level & elapsed ms.
 */
class MicRecorder {

    companion object {
        const val SAMPLE_RATE = 44100
        const val CHANNELS = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + EngineThreads.audioDispatcher)

    private var record: AudioRecord? = null
    private var job: Job? = null
    private var raf: RandomAccessFile? = null
    private var dataBytes = 0

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    var outputFile: File? = null
        private set

    @SuppressLint("MissingPermission")
    fun start(file: File): Boolean {
        if (_isRecording.value) return false
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        var ar: AudioRecord? = null
        var out: RandomAccessFile? = null
        return try {
            ar = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                ar.release()
                return false
            }
            file.parentFile?.mkdirs()
            out = RandomAccessFile(file, "rw")
            out.setLength(0)
            WavHeader.write(out, CHANNELS, SAMPLE_RATE, 0)
            ar.startRecording()

            record = ar
            raf = out
            dataBytes = 0
            outputFile = file
            _elapsedMs.value = 0L
            _level.value = 0f
            _isRecording.value = true

            val startNs = System.nanoTime()
            job = scope.launch {
                val buf = ByteArray(minBuf)
                while (isActive && _isRecording.value) {
                    val read = try {
                        ar.read(buf, 0, buf.size)
                    } catch (e: Exception) {
                        AppLogger.e("MIC_RECORDER", "AudioRecord read failed", e)
                        break
                    }
                    if (read > 0) {
                        var sum = 0.0
                        var i = 0
                        val frames = read / 2
                        while (i + 1 < read) {
                            val s = (buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)
                            val v = (if (s >= 0x8000) s - 0x10000 else s) / 32768.0
                            sum += v * v
                            i += 2
                        }
                        _level.value = sqrt(sum / frames.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
                        _elapsedMs.value = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
                        try {
                            out.write(buf, 0, read)
                            dataBytes += read
                        } catch (e: Exception) {
                            AppLogger.e("MIC_RECORDER", "WAV write failed", e)
                            break
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            AppLogger.e("MIC_RECORDER", "Cannot start recording", e)
            runCatching { ar?.release() }
            runCatching { out?.close() }
            record = null
            raf = null
            outputFile = null
            _isRecording.value = false
            _level.value = 0f
            file.delete()
            false
        }
    }

    fun stop(): Pair<File, Long>? {
        if (!_isRecording.value) return null
        _isRecording.value = false
        job?.cancel()
        job = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        val file = outputFile
        val bytesWritten = dataBytes
        runCatching {
            raf?.let { WavHeader.patchSizes(it, bytesWritten) }
            raf?.close()
        }
        raf = null
        outputFile = null
        _level.value = 0f
        val durationMs = ((bytesWritten.toLong() * 1_000L) / (SAMPLE_RATE * CHANNELS * 2L)).coerceAtLeast(0L)
        return if (file != null && file.exists() && bytesWritten > 0) {
            file to durationMs
        } else {
            file?.delete()
            null
        }
    }

    fun release() {
        if (_isRecording.value) {
            stop()
        }
    }
}
