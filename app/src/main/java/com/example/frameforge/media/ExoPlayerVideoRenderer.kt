package com.example.frameforge.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.example.frameforge.engine.RotoscopingEngine
import com.example.frameforge.engine.VideoFrameCache
import com.example.frameforge.log.AppLogger
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.VideoRotoscopingTrack
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * Official Maven androidx.media3 ExoPlayer preview renderer implementing [IVideoRenderer].
 * - Lazily instantiates [ExoPlayer] only when an actual video clip is displayed (zero cold-launch hit).
 * - Renders directly to a GPU [TextureView] with zero blocking decodes on the UI thread.
 * - Uses coalesced two-stage seeking (CLOSEST_SYNC during fast scrubs -> EXACT settle for tracing).
 * - Retains the last valid decoded frame across STATE_BUFFERING / clip switches to prevent black flashes.
 */
@OptIn(UnstableApi::class)
class ExoPlayerVideoRenderer(
    private val clockMsProvider: () -> Long = { System.currentTimeMillis() },
    private val enableWarmFrameCache: Boolean = true
) : IVideoRenderer {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _prepareState = MutableStateFlow(VideoPrepareState.IDLE)
    override val prepareState: StateFlow<VideoPrepareState> = _prepareState.asStateFlow()

    private val _frameRevision = MutableStateFlow(0L)
    override val frameRevision: StateFlow<Long> = _frameRevision.asStateFlow()

    private val _activeVideoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    override val activeVideoSize: StateFlow<Pair<Int, Int>?> = _activeVideoSize.asStateFlow()

    private val _lastValidBitmap = MutableStateFlow<Bitmap?>(null)
    val lastValidBitmap: StateFlow<Bitmap?> = _lastValidBitmap.asStateFlow()

    private val _renderedCurrentClipFirstFrame = MutableStateFlow(false)
    val renderedCurrentClipFirstFrame: StateFlow<Boolean> = _renderedCurrentClipFirstFrame.asStateFlow()

    @Volatile
    private var lastValidTimeUs: Long = 0L

    @Volatile
    private var lastValidClipUri: String? = null

    private var player: ExoPlayer? = null
    private var textureViewRef: WeakReference<TextureView>? = null
    private var loadedClipUri: String? = null
    private var loadedClipId: String? = null
    private var lastAppliedSpeed: Float = 1.0f
    private var lastRequestedSeekMs: Long = -1L
    private var lastSeekIssuedAtMs: Long = 0L
    private var lastPlayState: Boolean = false
    private var settleJob: Job? = null

    fun hasInitializedPlayer(): Boolean = player != null

    /**
     * Records a newly rendered/decoded valid frame into the anti-flash latch.
     * Exposed internally/publicly so both live TextureView captures and JVM tests can drive state.
     */
    fun recordValidFrame(clipUri: String, sourceTimeUs: Long, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        _lastValidBitmap.value = bitmap
        if (_activeVideoSize.value == null && bitmap.width > 0 && bitmap.height > 0) {
            _activeVideoSize.value = bitmap.width to bitmap.height
        }
        lastValidTimeUs = sourceTimeUs
        lastValidClipUri = clipUri
        _prepareState.value = VideoPrepareState.READY
        _renderedCurrentClipFirstFrame.value = true
        _frameRevision.value = _frameRevision.value + 1L
    }

    /** Marks the pipeline as buffering / preparing while preserving [lastValidBitmap]. */
    fun markBuffering() {
        if (_prepareState.value != VideoPrepareState.ERROR) {
            _prepareState.value = VideoPrepareState.BUFFERING
            _frameRevision.value = _frameRevision.value + 1L
        }
    }

    override fun resolveActiveClip(
        frameIndex: Int,
        totalFrames: Int,
        track: VideoRotoscopingTrack
    ): A2VideoClip? = RotoscopingEngine.resolveActiveClip(frameIndex, totalFrames, track)

    override fun computeSourceTimeUs(
        clip: A2VideoClip,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int
    ): Long = VideoFrameCache.computeSourceTimeUs(clip, frameIndex, totalFrames, fps)

    override fun getFrame(
        context: Context?,
        clip: A2VideoClip,
        sourceTimeUs: Long,
        syncForExport: Boolean
    ): VideoFrameSample {
        if (syncForExport) {
            return RotoscopingEngine.getFrame(context, clip, sourceTimeUs, syncForExport = true)
        }
        val state = _prepareState.value
        val retained = _lastValidBitmap.value?.takeIf { !it.isRecycled }
        if (state == VideoPrepareState.BUFFERING || state == VideoPrepareState.IDLE) {
            if (retained != null) {
                return VideoFrameSample(
                    bitmap = retained,
                    sourceTimeUs = lastValidTimeUs,
                    state = state,
                    isStaleLastValidFrame = true
                )
            }
            val uri = clip.videoUri
            if (enableWarmFrameCache && context != null && !uri.isNullOrBlank()) {
                val warm = VideoFrameCache.peekOrRequestAsync(context, uri, sourceTimeUs, exactSeek = false)
                if (warm != null && !warm.isRecycled) {
                    recordValidFrame(uri, sourceTimeUs, warm)
                    return VideoFrameSample(warm, sourceTimeUs, VideoPrepareState.READY, false)
                }
            }
            return VideoFrameSample(null, sourceTimeUs, state, false)
        }

        return VideoFrameSample(
            bitmap = retained,
            sourceTimeUs = if (retained != null) lastValidTimeUs else sourceTimeUs,
            state = state,
            isStaleLastValidFrame = false
        )
    }

    override fun renderVideoStagePiP(
        canvas: Canvas,
        docWidth: Int,
        docHeight: Int,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int,
        track: VideoRotoscopingTrack,
        context: Context?,
        syncForExport: Boolean
    ) {
        // Export and non-Surface contexts continue through RotoscopingEngine cleanly.
        RotoscopingEngine.renderVideoStagePiP(
            canvas = canvas,
            docWidth = docWidth,
            docHeight = docHeight,
            frameIndex = frameIndex,
            totalFrames = totalFrames,
            fps = fps,
            track = track,
            context = context,
            syncForExport = syncForExport
        )
    }

    fun attachTextureView(textureView: TextureView?) {
        val current = textureViewRef?.get()
        if (current === textureView) return
        if (current != null && textureView == null) {
            captureTextureSnapshot()
            player?.clearVideoTextureView(current)
        }
        textureViewRef = textureView?.let { WeakReference(it) }
        if (textureView != null) {
            player?.setVideoTextureView(textureView)
        }
    }

    fun detachTextureView(textureView: TextureView) {
        val current = textureViewRef?.get()
        if (current === textureView) {
            captureTextureSnapshot()
            player?.clearVideoTextureView(textureView)
            textureViewRef = null
        }
    }

    override fun syncTimelineState(
        context: Context,
        track: VideoRotoscopingTrack,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int,
        isPlaying: Boolean
    ) {
        val activeClip = resolveActiveClip(frameIndex, totalFrames, track)
        val clipUri = activeClip?.videoUri?.takeIf { it.isNotBlank() }
        if (activeClip == null || clipUri == null) {
            player?.let { p ->
                if (p.playWhenReady) p.playWhenReady = false
            }
            lastPlayState = false
            settleJob?.cancel()
            return
        }

        val exo = ensurePlayer(context)
        textureViewRef?.get()?.let { tv ->
            exo.setVideoTextureView(tv)
        }

        val sourceTimeUs = computeSourceTimeUs(activeClip, frameIndex, totalFrames, fps)
        val targetMs = (sourceTimeUs / 1_000L).coerceAtLeast(0L)
        val targetSpeed = activeClip.speed.coerceIn(0.25f, 4.0f)

        // Reuse prepared MediaItem across split segments sharing the same source URI!
        val uriChanged = loadedClipUri != clipUri
        if (uriChanged) {
            captureTextureSnapshot()
            loadedClipUri = clipUri
            loadedClipId = activeClip.id
            _renderedCurrentClipFirstFrame.value = false
            markBuffering()
            lastRequestedSeekMs = targetMs
            lastAppliedSpeed = targetSpeed

            if (enableWarmFrameCache) {
                val warm = VideoFrameCache.peekOrRequestAsync(context, clipUri, sourceTimeUs, exactSeek = false)
                if (warm != null && !warm.isRecycled && _lastValidBitmap.value == null) {
                    _lastValidBitmap.value = warm
                    if (_activeVideoSize.value == null && warm.width > 0 && warm.height > 0) {
                        _activeVideoSize.value = warm.width to warm.height
                    }
                    lastValidTimeUs = sourceTimeUs
                    lastValidClipUri = clipUri
                }
            }

            exo.setMediaItem(MediaItem.fromUri(toPlayableUri(clipUri)))
            exo.playbackParameters = PlaybackParameters(targetSpeed)
            exo.seekTo(targetMs)
            exo.prepare()
        } else {
            loadedClipId = activeClip.id
            if (abs(lastAppliedSpeed - targetSpeed) > 0.01f) {
                lastAppliedSpeed = targetSpeed
                exo.playbackParameters = PlaybackParameters(targetSpeed)
            }
        }

        if (isPlaying) {
            settleJob?.cancel()
            val wrappedOrJumped = !lastPlayState ||
                (lastRequestedSeekMs >= 0L && targetMs + 250L < lastRequestedSeekMs) ||
                abs(exo.currentPosition - targetMs) > 220L
            if (!uriChanged && wrappedOrJumped) {
                exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                exo.seekTo(targetMs)
            }
            lastRequestedSeekMs = targetMs
            if (!exo.playWhenReady) {
                exo.playWhenReady = true
            }
            lastPlayState = true
        } else {
            if (exo.playWhenReady) {
                exo.playWhenReady = false
            }
            lastPlayState = false
            if (!uriChanged && targetMs != lastRequestedSeekMs) {
                scheduleCoalescedScrubSeek(exo, clipUri, targetMs)
            }
        }
    }

    private fun scheduleCoalescedScrubSeek(exo: ExoPlayer, clipUri: String, targetMs: Long) {
        val now = clockMsProvider()
        val elapsedSinceSeek = now - lastSeekIssuedAtMs
        lastSeekIssuedAtMs = now
        lastRequestedSeekMs = targetMs

        captureTextureSnapshot()
        markBuffering()
        settleJob?.cancel()

        if (elapsedSinceSeek in 0L..89L) {
            // Fast interactive drag: seek non-blocking to closest sync, then settle accurately
            exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            exo.seekTo(targetMs)
            settleJob = mainScope.launch {
                delay(75L)
                val p = player ?: return@launch
                if (!lastPlayState && loadedClipUri == clipUri) {
                    p.setSeekParameters(SeekParameters.EXACT)
                    p.seekTo(targetMs)
                }
            }
        } else {
            // Single frame step or slow rotoscoping trace: exact decoded frame
            exo.setSeekParameters(SeekParameters.EXACT)
            exo.seekTo(targetMs)
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer {
        player?.let { return it }
        val appCtx = context.applicationContext
        val cacheBudgetMb = HardwareDiagnosticsBridge.profileFlow.value?.previewCacheBudgetMb ?: 64
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                1500,
                if (cacheBudgetMb >= 96) 8000 else 4000,
                250,
                500
            )
            .build()

        val created = ExoPlayer.Builder(appCtx)
            .setLoadControl(loadControl)
            .build()
        created.repeatMode = Player.REPEAT_MODE_OFF
        created.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> markBuffering()
                    Player.STATE_READY -> {
                        _prepareState.value = VideoPrepareState.READY
                        _frameRevision.value = _frameRevision.value + 1L
                        mainHandler.post { captureTextureSnapshot() }
                    }
                    Player.STATE_ENDED -> {
                        _prepareState.value = VideoPrepareState.READY
                        mainHandler.post { captureTextureSnapshot() }
                    }
                    Player.STATE_IDLE -> {
                        if (_prepareState.value != VideoPrepareState.ERROR) {
                            _prepareState.value = VideoPrepareState.IDLE
                        }
                    }
                }
            }

            override fun onRenderedFirstFrame() {
                _renderedCurrentClipFirstFrame.value = true
                _prepareState.value = VideoPrepareState.READY
                _frameRevision.value = _frameRevision.value + 1L
                mainHandler.post { captureTextureSnapshot() }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _activeVideoSize.value = videoSize.width to videoSize.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                AppLogger.e("MEDIA3_PLAYER", "ExoPlayer preview error: ${error.errorCodeName}", error)
                _prepareState.value = VideoPrepareState.ERROR
                _frameRevision.value = _frameRevision.value + 1L
            }
        })
        player = created
        return created
    }

    private fun captureTextureSnapshot() {
        val tv = textureViewRef?.get() ?: return
        if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return
        val natSize = _activeVideoSize.value
        val srcW = (natSize?.first ?: tv.width).coerceAtLeast(1)
        val srcH = (natSize?.second ?: tv.height).coerceAtLeast(1)
        val maxSide = maxOf(srcW, srcH)
        val scale = if (maxSide > 640) 640f / maxSide else 1f
        val snapW = (srcW * scale).toInt().coerceAtLeast(64)
        val snapH = (srcH * scale).toInt().coerceAtLeast(64)
        val bmp = runCatching { tv.getBitmap(snapW, snapH) }.getOrNull() ?: return
        val uri = loadedClipUri ?: return
        val posUs = ((player?.currentPosition ?: lastRequestedSeekMs.coerceAtLeast(0L)) * 1_000L)
        _lastValidBitmap.value = bmp
        lastValidTimeUs = posUs
        lastValidClipUri = uri
    }

    private fun toPlayableUri(pathOrUri: String): Uri {
        return when {
            pathOrUri.startsWith("/") -> Uri.fromFile(File(pathOrUri))
            else -> Uri.parse(pathOrUri)
        }
    }

    override fun clearCache() {
        settleJob?.cancel()
        loadedClipUri = null
        loadedClipId = null
        lastRequestedSeekMs = -1L
        lastPlayState = false
        _renderedCurrentClipFirstFrame.value = false
        _lastValidBitmap.value = null
        _activeVideoSize.value = null
        _prepareState.value = VideoPrepareState.IDLE
        _frameRevision.value = _frameRevision.value + 1L
        VideoFrameCache.clear()
    }

    override fun release() {
        settleJob?.cancel()
        textureViewRef?.get()?.let { tv ->
            player?.clearVideoTextureView(tv)
        }
        textureViewRef = null
        player?.release()
        player = null
        loadedClipUri = null
        loadedClipId = null
        lastRequestedSeekMs = -1L
        lastPlayState = false
        _renderedCurrentClipFirstFrame.value = false
        _prepareState.value = VideoPrepareState.IDLE
    }

    companion object {
        val shared: ExoPlayerVideoRenderer by lazy { ExoPlayerVideoRenderer() }
    }
}
