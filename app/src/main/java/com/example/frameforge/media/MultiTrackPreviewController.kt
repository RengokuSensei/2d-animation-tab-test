// SPDX-License-Identifier: AGPL-3.0-only
// Original FrameForge single-master-clock ExoPlayer multi-track controller.
package com.example.frameforge.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.example.frameforge.audio.AudioMeters
import com.example.frameforge.audio.GainFadeAudioProcessor
import com.example.frameforge.audio.LiveMixAudioProcessor
import com.example.frameforge.audio.MeterForwardingAudioSink
import com.example.frameforge.log.AppLogger
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToLong

enum class PreviewQualityMode(val label: String, val maxSnapshotPx: Int) {
    FULL("Full", 960),
    PROXY("Proxy", 540),
    FAST_BLUR("Fast", 320)
}

data class TrackRenderSlotState(
    val trackId: String,
    val trackName: String,
    val activeClip: NleVisualClip?,
    val videoSize: Pair<Int, Int>? = null,
    val frozenBitmap: Bitmap? = null,
    val isFrozenFallback: Boolean = false,
    val renderedFirstFrame: Boolean = false
)

/**
 * Single-Master-Clock Synchronized Multi-Track [ExoPlayer] Preview Controller (UI-2A).
 * - Selected per Pre-UI-2A Spike ([docs/MULTI_TRACK_SPIKE_DECISION.md]): 336ms init, 23.5fps+/track.
 * - Enforces [HardwareProfile.maxConcurrentVideoDecoders] queried from MediaCodecInfo.
 * - Freezes overflow or errored tracks cleanly on last decoded/thumbnail frame with status warning.
 */
@OptIn(UnstableApi::class)
class MultiTrackPreviewController(
    private val maxDecodersOverride: Int? = null
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private class DecoderSlot(val trackId: String) {
        var player: ExoPlayer? = null
        var textureRef: WeakReference<TextureView>? = null
        var loadedUri: String? = null
        var loadedClipId: String? = null
        var lastSpeed: Float = 1.0f
        var lastSeekMs: Long = -1L
        var lastValidBitmap: Bitmap? = null
        var videoSize: Pair<Int, Int>? = null
        var renderedFirstFrame: Boolean = false
        var isFrozenError: Boolean = false
    }

    private class AudioDecoderSlot(val trackId: String) {
        var player: ExoPlayer? = null
        val mixProcessor = LiveMixAudioProcessor()
        var activeClip: NleAudioClip? = null
        var loadedUri: String? = null
        var loadedClipId: String? = null
        var lastSpeed: Float = 1.0f
        var lastSeekMs: Long = -1L
        var isErrored: Boolean = false
    }

    private val slots = LinkedHashMap<String, DecoderSlot>()
    private val audioSlots = LinkedHashMap<String, AudioDecoderSlot>()
    private val _slotStates = MutableStateFlow<Map<String, TrackRenderSlotState>>(emptyMap())
    val slotStates: StateFlow<Map<String, TrackRenderSlotState>> = _slotStates.asStateFlow()

    private val _decoderWarning = MutableStateFlow<String?>(null)
    val decoderWarning: StateFlow<String?> = _decoderWarning.asStateFlow()

    private val _masterClockPositionMs = MutableStateFlow<Long?>(null)
    val masterClockPositionMs: StateFlow<Long?> = _masterClockPositionMs.asStateFlow()

    private var lastPlayState = false
    private var lastSyncedTimelineMs = 0L
    private var masterTrackId: String? = null
    private var currentQuality = PreviewQualityMode.FULL

    private val scrubScheduler = ScrubSettleScheduler(
        handler = mainHandler,
        onIssueSeek = { exact, targetMs ->
            if (lastPlayState) return@ScrubSettleScheduler
            seekAllLoadedSlots(targetMs, exact)
        }
    )

    fun resolvedDecoderCap(): Int {
        val hwCap = maxDecodersOverride
            ?: HardwareDiagnosticsBridge.profileFlow.value?.maxConcurrentVideoDecoders
            ?: 2
        return hwCap.coerceIn(1, 4)
    }

    fun setQualityMode(mode: PreviewQualityMode) {
        currentQuality = mode
    }

    fun attachTextureView(trackId: String, textureView: TextureView) {
        val slot = slots.getOrPut(trackId) { DecoderSlot(trackId) }
        val prev = slot.textureRef?.get()
        if (prev === textureView) return
        if (prev != null) {
            captureSlotBitmap(slot)
            slot.player?.clearVideoTextureView(prev)
        }
        slot.textureRef = WeakReference(textureView)
        slot.player?.setVideoTextureView(textureView)
    }

    fun detachTextureView(trackId: String, textureView: TextureView) {
        val slot = slots[trackId] ?: return
        if (slot.textureRef?.get() === textureView) {
            captureSlotBitmap(slot)
            slot.player?.clearVideoTextureView(textureView)
            slot.textureRef = null
        }
    }

    fun syncTimeline(
        context: Context,
        tracks: List<NleVideoTrack>,
        timelineMs: Long,
        isPlaying: Boolean,
        audioTracks: List<NleAudioTrack> = emptyList()
    ) {
        AudioMeters.setPlaying(isPlaying)
        val visibleTracks = tracks.filter { it.isVisible }.sortedBy { it.zOrder }
        val activeVideoEntries = visibleTracks.mapNotNull { track ->
            val clip = track.clips
                .filter { it.kind == VisualClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
                .firstOrNull { timelineMs in it.timelineStartMs until it.timelineEndMs }
            clip?.let { track to it }
        }

        val cap = resolvedDecoderCap()
        val liveTracks = activeVideoEntries.take(cap)
        val overflowTracks = activeVideoEntries.drop(cap)

        masterTrackId = liveTracks.firstOrNull()?.first?.id

        // Release slots for tracks no longer in active live set
        val activeLiveIds = liveTracks.map { it.first.id }.toSet()
        slots.keys.filter { it !in activeLiveIds }.forEach { staleId ->
            releaseSlotPlayer(staleId)
        }

        val warnings = mutableListOf<String>()
        if (overflowTracks.isNotEmpty()) {
            warnings += "Decoder cap ($cap): freezing ${overflowTracks.joinToString { it.first.name }}"
        }

        val nextStates = LinkedHashMap<String, TrackRenderSlotState>()
        liveTracks.forEachIndexed { idx, (track, clip) ->
            val slot = slots.getOrPut(track.id) { DecoderSlot(track.id) }
            val isMaster = idx == 0
            syncLiveSlot(
                context = context,
                slot = slot,
                track = track,
                clip = clip,
                timelineMs = timelineMs,
                isPlaying = isPlaying,
                isMaster = isMaster
            )
            if (slot.isFrozenError) {
                warnings += "${track.name} decoder fallback active"
            }
            nextStates[track.id] = TrackRenderSlotState(
                trackId = track.id,
                trackName = track.name,
                activeClip = clip,
                videoSize = slot.videoSize,
                frozenBitmap = slot.lastValidBitmap ?: VideoFilmstripCache.peekOrRequest(
                    clip.sourceUri.orEmpty(),
                    computeSourceTimeMs(clip, timelineMs) * 1_000L
                ),
                isFrozenFallback = slot.isFrozenError,
                renderedFirstFrame = slot.renderedFirstFrame
            )
        }

        overflowTracks.forEach { (track, clip) ->
            val srcUs = computeSourceTimeMs(clip, timelineMs) * 1_000L
            val fallbackThumb = slots[track.id]?.lastValidBitmap
                ?: VideoFilmstripCache.peekOrRequest(clip.sourceUri.orEmpty(), srcUs)
            nextStates[track.id] = TrackRenderSlotState(
                trackId = track.id,
                trackName = track.name,
                activeClip = clip,
                videoSize = fallbackThumb?.let { it.width to it.height },
                frozenBitmap = fallbackThumb,
                isFrozenFallback = true,
                renderedFirstFrame = false
            )
        }

        // Synchronize audible A1..An audio tracks on Media3 single clock
        val activeAudioEntries = audioTracks
            .take(NleTimelineEngine.MAX_AUDIO_TRACKS)
            .mapNotNull { aTrack ->
                val aClip = aTrack.clips
                    .filter { it.audioUri.isNotBlank() }
                    .firstOrNull { timelineMs in it.timelineStartMs until it.timelineEndMs }
                aClip?.let { aTrack to it }
            }
        val activeAudioTrackIds = activeAudioEntries.map { it.first.id }.toSet()
        audioSlots.keys.filter { it !in activeAudioTrackIds }.forEach { staleId ->
            releaseAudioSlotPlayer(staleId)
        }
        activeAudioEntries.forEach { (aTrack, aClip) ->
            val aSlot = audioSlots.getOrPut(aTrack.id) { AudioDecoderSlot(aTrack.id) }
            aSlot.activeClip = aClip
            syncAudioSlot(
                context = context,
                slot = aSlot,
                track = aTrack,
                allTracks = audioTracks,
                clip = aClip,
                timelineMs = timelineMs,
                isPlaying = isPlaying,
                isMasterClock = liveTracks.isEmpty() && aTrack.id == activeAudioEntries.firstOrNull()?.first?.id
            )
            if (aSlot.isErrored) {
                warnings += "${aTrack.name} audio unavailable"
            }
        }

        if (isPlaying && liveTracks.isNotEmpty()) {
            val masterEntry = liveTracks.first()
            val masterSlot = slots[masterEntry.first.id]
            val p = masterSlot?.player
            if (p != null && p.playbackState == Player.STATE_READY) {
                val srcPosMs = p.currentPosition.coerceAtLeast(0L)
                val offsetInClipMs = ((srcPosMs - masterEntry.second.sourceStartMs) / masterEntry.second.speed.coerceIn(0.25f, 4f))
                    .roundToLong()
                    .coerceIn(0L, masterEntry.second.durationMs)
                _masterClockPositionMs.value = masterEntry.second.timelineStartMs + offsetInClipMs
            } else {
                _masterClockPositionMs.value = null
            }
        } else if (isPlaying && activeAudioEntries.isNotEmpty()) {
            // Fallback master clock on A1 when V1 has no active video clip at timelineMs
            val masterAudio = activeAudioEntries.first()
            val aSlot = audioSlots[masterAudio.first.id]
            val p = aSlot?.player
            if (p != null && p.playbackState == Player.STATE_READY) {
                val srcPosMs = p.currentPosition.coerceAtLeast(0L)
                val offsetInClipMs = ((srcPosMs - masterAudio.second.sourceStartMs) / masterAudio.second.speed.coerceIn(0.25f, 4f))
                    .roundToLong()
                    .coerceIn(0L, masterAudio.second.durationMs)
                _masterClockPositionMs.value = masterAudio.second.timelineStartMs + offsetInClipMs
            } else {
                _masterClockPositionMs.value = null
            }
        } else {
            _masterClockPositionMs.value = null
        }

        lastPlayState = isPlaying
        lastSyncedTimelineMs = timelineMs
        _decoderWarning.value = warnings.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        _slotStates.value = nextStates
    }

    private fun syncLiveSlot(
        context: Context,
        slot: DecoderSlot,
        track: NleVideoTrack,
        clip: NleVisualClip,
        timelineMs: Long,
        isPlaying: Boolean,
        isMaster: Boolean
    ) {
        val uri = clip.sourceUri ?: return
        if (slot.isFrozenError && slot.loadedUri == uri) {
            slot.lastValidBitmap = VideoFilmstripCache.peekOrRequest(uri, computeSourceTimeMs(clip, timelineMs) * 1_000L)
                ?: slot.lastValidBitmap
            return
        }

        val exo = ensureSlotPlayer(context, slot, isMaster)
        slot.textureRef?.get()?.let { tv -> exo.setVideoTextureView(tv) }
        exo.volume = if (isMaster) track.opacity.coerceIn(0f, 1f) else 0f

        val targetSourceMs = computeSourceTimeMs(clip, timelineMs)
        val speed = clip.speed.coerceIn(0.25f, 4f)
        val uriChanged = slot.loadedUri != uri
        val clipChanged = !uriChanged && slot.loadedClipId != clip.id

        if (uriChanged) {
            captureSlotBitmap(slot)
            slot.loadedUri = uri
            slot.loadedClipId = clip.id
            slot.renderedFirstFrame = false
            slot.isFrozenError = false
            slot.lastSeekMs = targetSourceMs
            slot.lastSpeed = speed
            if (slot.lastValidBitmap == null) {
                slot.lastValidBitmap = VideoFilmstripCache.peekOrRequest(uri, targetSourceMs * 1_000L)
            }
            exo.setMediaItem(MediaItem.fromUri(toPlayableUri(uri)))
            exo.playbackParameters = PlaybackParameters(speed)
            exo.seekTo(targetSourceMs)
            exo.prepare()
        } else {
            slot.loadedClipId = clip.id
            if (abs(slot.lastSpeed - speed) > 0.01f) {
                slot.lastSpeed = speed
                exo.playbackParameters = PlaybackParameters(speed)
            }
        }

        if (isPlaying) {
            scrubScheduler.cancelAll()
            val curPos = exo.currentPosition
            val drift = abs(curPos - targetSourceMs)
            val needsSeek = !lastPlayState || clipChanged || (!isMaster && drift > 55L) || (isMaster && drift > 280L)
            if (!uriChanged && needsSeek) {
                exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                exo.seekTo(targetSourceMs)
                slot.lastSeekMs = targetSourceMs
            }
            if (!exo.playWhenReady) exo.playWhenReady = true
        } else {
            if (exo.playWhenReady) {
                exo.playWhenReady = false
                captureSlotBitmap(slot)
            }
            if (!uriChanged && targetSourceMs != slot.lastSeekMs) {
                slot.lastSeekMs = targetSourceMs
                captureSlotBitmap(slot)
                scrubScheduler.scheduleSeek(timelineMs)
            }
        }
    }

    private fun seekAllLoadedSlots(timelineMs: Long, exact: Boolean) {
        val states = _slotStates.value
        slots.forEach { (trackId, slot) ->
            val clip = states[trackId]?.activeClip ?: return@forEach
            val p = slot.player ?: return@forEach
            if (slot.isFrozenError) return@forEach
            val targetMs = computeSourceTimeMs(clip, timelineMs)
            p.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
            p.seekTo(targetMs)
            slot.lastSeekMs = targetMs
        }
        audioSlots.values.forEach { aSlot ->
            val aClip = aSlot.activeClip ?: return@forEach
            val p = aSlot.player ?: return@forEach
            if (aSlot.isErrored) return@forEach
            val targetMs = computeAudioSourceTimeMs(aClip, timelineMs)
            p.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
            p.seekTo(targetMs)
            aSlot.lastSeekMs = targetMs
        }
    }

    private fun buildMeteredRenderersFactory(
        context: Context,
        mixProcessor: LiveMixAudioProcessor?
    ): DefaultRenderersFactory {
        val appCtx = context.applicationContext
        return object : DefaultRenderersFactory(appCtx) {
            override fun buildAudioSink(
                sinkContext: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val builder = DefaultAudioSink.Builder(sinkContext)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                if (mixProcessor != null) {
                    builder.setAudioProcessors(arrayOf(mixProcessor))
                }
                return MeterForwardingAudioSink(builder.build())
            }
        }
    }

    private fun ensureSlotPlayer(
        context: Context,
        slot: DecoderSlot,
        isMaster: Boolean
    ): ExoPlayer {
        slot.player?.let { return it }
        val maxBuf = if ((HardwareDiagnosticsBridge.profileFlow.value?.previewCacheBudgetMb ?: 64) >= 96) 6000 else 3000
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1000, maxBuf, 200, 400)
            .build()
        val created = ExoPlayer.Builder(context.applicationContext, buildMeteredRenderersFactory(context, null))
            .setLoadControl(loadControl)
            .build()
        created.repeatMode = Player.REPEAT_MODE_OFF
        created.volume = if (isMaster) 1f else 0f
        created.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                slot.renderedFirstFrame = true
                slot.isFrozenError = false
                mainHandler.post { captureSlotBitmap(slot); publishSlotUpdate(slot) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    slot.videoSize = videoSize.width to videoSize.height
                    publishSlotUpdate(slot)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                AppLogger.e("MULTI_PREVIEW", "Decoder fallback on ${slot.trackId}: ${error.errorCodeName}", error)
                slot.isFrozenError = true
                captureSlotBitmap(slot)
                publishSlotUpdate(slot)
            }
        })
        slot.player = created
        return created
    }

    private fun publishSlotUpdate(slot: DecoderSlot) {
        val current = _slotStates.value.toMutableMap()
        val prev = current[slot.trackId] ?: return
        current[slot.trackId] = prev.copy(
            videoSize = slot.videoSize ?: prev.videoSize,
            frozenBitmap = slot.lastValidBitmap ?: prev.frozenBitmap,
            isFrozenFallback = slot.isFrozenError,
            renderedFirstFrame = slot.renderedFirstFrame
        )
        _slotStates.value = current
    }

    private fun captureSlotBitmap(slot: DecoderSlot) {
        val tv = slot.textureRef?.get() ?: return
        if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return
        val nat = slot.videoSize
        val srcW = (nat?.first ?: tv.width).coerceAtLeast(1)
        val srcH = (nat?.second ?: tv.height).coerceAtLeast(1)
        val maxPx = currentQuality.maxSnapshotPx
        val maxSide = maxOf(srcW, srcH)
        val scale = if (maxSide > maxPx) maxPx.toFloat() / maxSide else 1f
        val bmp = runCatching {
            tv.getBitmap((srcW * scale).toInt().coerceAtLeast(48), (srcH * scale).toInt().coerceAtLeast(48))
        }.getOrNull() ?: return
        slot.lastValidBitmap = bmp
    }

    private fun syncAudioSlot(
        context: Context,
        slot: AudioDecoderSlot,
        track: NleAudioTrack,
        allTracks: List<NleAudioTrack>,
        clip: NleAudioClip,
        timelineMs: Long,
        isPlaying: Boolean,
        isMasterClock: Boolean
    ) {
        val uri = clip.audioUri.takeIf { it.isNotBlank() } ?: return
        if (slot.isErrored && slot.loadedUri == uri) return

        val exo = ensureAudioSlotPlayer(context, slot)
        val trackGain = NleTimelineEngine.effectiveAudioTrackGain(track, allTracks)
        val localMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs)
        val env = GainFadeAudioProcessor.computeEnvelopeGain(
            localMs = localMs,
            clipDurationMs = clip.durationMs,
            fadeInMs = clip.fadeInMs,
            fadeOutMs = clip.fadeOutMs
        )
        val effectiveGain = (trackGain * clip.gain * env).coerceIn(0f, 2f)
        slot.mixProcessor.gain = effectiveGain
        slot.mixProcessor.pan = track.pan.coerceIn(-1f, 1f)
        exo.volume = if (effectiveGain <= 0.0001f) 0f else 1f

        val targetSourceMs = computeAudioSourceTimeMs(clip, timelineMs)
        val speed = clip.speed.coerceIn(0.25f, 4f)
        val uriChanged = slot.loadedUri != uri
        val clipChanged = !uriChanged && slot.loadedClipId != clip.id

        if (uriChanged) {
            slot.loadedUri = uri
            slot.loadedClipId = clip.id
            slot.isErrored = false
            slot.lastSeekMs = targetSourceMs
            slot.lastSpeed = speed
            exo.setMediaItem(MediaItem.fromUri(toPlayableUri(uri)))
            exo.playbackParameters = PlaybackParameters(speed)
            exo.seekTo(targetSourceMs)
            exo.prepare()
        } else {
            slot.loadedClipId = clip.id
            if (abs(slot.lastSpeed - speed) > 0.01f) {
                slot.lastSpeed = speed
                exo.playbackParameters = PlaybackParameters(speed)
            }
        }

        if (isPlaying) {
            scrubScheduler.cancelAll()
            val curPos = exo.currentPosition
            val drift = abs(curPos - targetSourceMs)
            val needsSeek = !lastPlayState || clipChanged || (!isMasterClock && drift > 45L) || (isMasterClock && drift > 280L)
            if (!uriChanged && needsSeek) {
                exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                exo.seekTo(targetSourceMs)
                slot.lastSeekMs = targetSourceMs
            }
            if (!exo.playWhenReady) exo.playWhenReady = true
        } else {
            if (exo.playWhenReady) exo.playWhenReady = false
            if (!uriChanged && targetSourceMs != slot.lastSeekMs) {
                slot.lastSeekMs = targetSourceMs
                scrubScheduler.scheduleSeek(timelineMs)
            }
        }
    }

    private fun ensureAudioSlotPlayer(
        context: Context,
        slot: AudioDecoderSlot
    ): ExoPlayer {
        slot.player?.let { return it }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(800, 4000, 150, 300)
            .build()
        val created = ExoPlayer.Builder(
            context.applicationContext,
            buildMeteredRenderersFactory(context, slot.mixProcessor)
        )
            .setLoadControl(loadControl)
            .build()
        created.repeatMode = Player.REPEAT_MODE_OFF
        created.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                AppLogger.e("MULTI_PREVIEW", "Audio slot error on ${slot.trackId}: ${error.errorCodeName}", error)
                slot.isErrored = true
            }
        })
        slot.player = created
        return created
    }

    private fun releaseAudioSlotPlayer(trackId: String) {
        val slot = audioSlots.remove(trackId) ?: return
        slot.player?.release()
        slot.player = null
    }

    private fun releaseSlotPlayer(trackId: String) {
        val slot = slots.remove(trackId) ?: return
        slot.textureRef?.get()?.let { tv -> slot.player?.clearVideoTextureView(tv) }
        slot.player?.release()
        slot.player = null
    }

    fun releaseAll() {
        scrubScheduler.cancelAll()
        slots.keys.toList().forEach { releaseSlotPlayer(it) }
        audioSlots.keys.toList().forEach { releaseAudioSlotPlayer(it) }
        AudioMeters.clear()
        _slotStates.value = emptyMap()
        _decoderWarning.value = null
        _masterClockPositionMs.value = null
    }

    companion object {
        fun computeSourceTimeMs(clip: NleVisualClip, timelineMs: Long): Long {
            val offsetMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
            val rawMs = clip.sourceStartMs + (offsetMs * clip.speed.coerceIn(0.25f, 4f)).roundToLong()
            val maxSrc = clip.sourceDurationMs.takeIf { it > 50L } ?: Long.MAX_VALUE
            return rawMs.coerceIn(0L, maxSrc)
        }

        fun computeAudioSourceTimeMs(clip: NleAudioClip, timelineMs: Long): Long {
            val offsetMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
            val rawMs = clip.sourceStartMs + (offsetMs * clip.speed.coerceIn(0.25f, 4f)).roundToLong()
            val maxSrc = clip.sourceDurationMs.takeIf { it > 50L } ?: Long.MAX_VALUE
            return rawMs.coerceIn(0L, maxSrc)
        }

        private fun toPlayableUri(pathOrUri: String): Uri {
            return if (pathOrUri.startsWith("/")) Uri.fromFile(File(pathOrUri)) else Uri.parse(pathOrUri)
        }
    }
}
