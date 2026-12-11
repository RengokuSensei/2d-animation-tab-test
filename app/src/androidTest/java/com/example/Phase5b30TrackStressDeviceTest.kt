package com.example

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frameforge.media.Media3ExportEngine
import com.example.frameforge.media.MultiTrackPreviewController
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleClipTransition
import com.example.frameforge.model.NleTransitionKind
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class Phase5b30TrackStressDeviceTest {

    companion object {
        private const val TAG = "PHASE5B_STRESS"
    }

    private fun prepareFixture(targetCtx: Context): File {
        val outFile = File(targetCtx.cacheDir, "stress_test_720p.mp4")
        if (!outFile.exists() || outFile.length() < 10_000L) {
            InstrumentationRegistry.getInstrumentation().context.assets.open("stress_test_720p.mp4").use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return outFile
    }

    @Test
    fun runTwoPart30TrackStressTestAndCodecProbe() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val targetCtx = inst.targetContext
        val fixture = prepareFixture(targetCtx)
        val report = StringBuilder()

        fun logLine(line: String) {
            Log.i(TAG, line)
            report.appendLine(line)
        }

        val hwProfile = HardwareDiagnosticsBridge.profileFlow.value
        logLine("DEVICE=${Build.MODEL} SDK=${Build.VERSION.SDK_INT} GPU=${hwProfile?.gpuRenderer} hwMaxDecoders=${hwProfile?.maxConcurrentVideoDecoders}")

        // 0. Probe real MediaCodec concurrent HW AVC decoder ceiling
        val hwDecoderLimit = probeConcurrentDecoders(fixture, hardwareOnly = true, maxCount = 30, ::logLine)
        val anyDecoderLimit = probeConcurrentDecoders(fixture, hardwareOnly = false, maxCount = 30, ::logLine)
        logLine("RAW_MEDIACODEC_LIMIT: hwOnly=$hwDecoderLimit/30 anyAvc=$anyDecoderLimit/30")

        // 1. Probe raw simultaneous ExoPlayer instances (6, 12, 16, 30) on MainActivity surfaces
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val hostContainer = arrayOfNulls<FrameLayout>(1)
            val mainHandler = Handler(Looper.getMainLooper())
            val setupLatch = CountDownLatch(1)
            scenario.onActivity { activity ->
                val container = FrameLayout(activity).apply {
                    layoutParams = ViewGroup.LayoutParams(640, 360)
                }
                activity.addContentView(container, ViewGroup.LayoutParams(640, 360))
                hostContainer[0] = container
                setupLatch.countDown()
            }
            assertTrue(setupLatch.await(5, TimeUnit.SECONDS))
            val container = hostContainer[0]!!

            for (stackCount in listOf(6, 12, 16, 30)) {
                val res = measureRawSimultaneousExoPlayers(targetCtx, container, fixture, stackCount, mainHandler)
                logLine("RAW_EXOPLAYER_STACK_$stackCount: ready=${res.readyCount}/$stackCount errors=${res.errorCount} renderedFrames=${res.firstFrameCount} fps=${"%.1f".format(res.uiFps)} worstFrameMs=${res.worstFrameMs} errMsgs=${res.errors.take(2)}")
            }

            // 2A. Part A: 30 staggered video tracks (1-3 clips active at any playhead) via MultiTrackPreviewController
            val staggeredTracks = (0 until 30).map { idx ->
                val startMs = idx * 500L
                NleVideoTrack(
                    id = "stagger_v${idx + 1}",
                    name = "V${idx + 1}",
                    zOrder = idx,
                    clips = listOf(
                        NleVisualClip(
                            id = "sc_${idx + 1}",
                            kind = VisualClipKind.VIDEO,
                            title = "clip_${idx + 1}.mp4",
                            timelineStartMs = startMs,
                            durationMs = 1_500L,
                            sourceDurationMs = 4_000L,
                            sourceUri = fixture.absolutePath
                        )
                    )
                )
            }
            val partARes = measureControllerPlayback(
                context = targetCtx,
                container = container,
                tracks = staggeredTracks,
                durationToSweepMs = 12_000L,
                stepMs = 100L,
                mainHandler = mainHandler
            )
            logLine("PART_A_30_STAGGERED: activeSlots=${partARes.maxLiveSlots} frozen=${partARes.maxFrozenCount} uiFps=${"%.1f".format(partARes.uiFps)} avgSyncMs=${"%.2f".format(partARes.avgSyncMs)} worstFrameMs=${partARes.worstFrameMs} poolReuses=${partARes.poolReuses} playersAllocated=${partARes.playersAllocated} warning='${partARes.lastWarning}'")

            // 2B. Part B: 30 stacked simultaneous video tracks all active at t=0..4000ms
            val stackedTracks = (0 until 30).map { idx ->
                NleVideoTrack(
                    id = "stack_v${idx + 1}",
                    name = "V${idx + 1}",
                    zOrder = idx,
                    clips = listOf(
                        NleVisualClip(
                            id = "stc_${idx + 1}",
                            kind = VisualClipKind.VIDEO,
                            title = "stack_${idx + 1}.mp4",
                            timelineStartMs = 0L,
                            durationMs = 4_000L,
                            sourceDurationMs = 4_000L,
                            sourceUri = fixture.absolutePath
                        )
                    )
                )
            }
            val partBRes = measureControllerPlayback(
                context = targetCtx,
                container = container,
                tracks = stackedTracks,
                durationToSweepMs = 3_000L,
                stepMs = 100L,
                mainHandler = mainHandler
            )
            logLine("PART_B_30_STACKED: activeSlots=${partBRes.maxLiveSlots} frozen=${partBRes.maxFrozenCount} uiFps=${"%.1f".format(partBRes.uiFps)} avgSyncMs=${"%.2f".format(partBRes.avgSyncMs)} worstFrameMs=${partBRes.worstFrameMs} poolReuses=${partBRes.poolReuses} playersAllocated=${partBRes.playersAllocated} warning='${partBRes.lastWarning}'")
            assertTrue("Expected pooled ExoPlayer reuse across 30 staggered tracks", partARes.poolReuses > 0)
            assertTrue("Expected playersAllocated <= 6 during 30 stacked tracks", partBRes.playersAllocated <= 6)
        }

        File(targetCtx.cacheDir, "phase5b_stress_report.txt").writeText(report.toString())
        assertTrue(report.isNotEmpty())
    }

    @Test
    fun exportCompoundGroupAndBetweenClipTransitionOnDevice() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val targetCtx = inst.targetContext
        val fixture = prepareFixture(targetCtx)
        val outMp4 = File(targetCtx.cacheDir, "phase5b_group_transition_export.mp4")

        val proj = AnimationProject(
            id = "p5b_device_export",
            projectType = ProjectType.VIDEO,
            canvasWidth = 1280,
            canvasHeight = 720,
            fps = 30,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "seg_a",
                            kind = VisualClipKind.VIDEO,
                            title = "Seg A",
                            timelineStartMs = 0L,
                            durationMs = 1_500L,
                            sourceDurationMs = 4_000L,
                            sourceUri = fixture.absolutePath
                        ),
                        NleVisualClip(
                            id = "seg_b",
                            kind = VisualClipKind.VIDEO,
                            title = "Seg B",
                            timelineStartMs = 1_500L,
                            durationMs = 1_500L,
                            sourceStartMs = 500L,
                            sourceDurationMs = 4_000L,
                            sourceUri = fixture.absolutePath,
                            inTransition = NleClipTransition(NleTransitionKind.WIPE_LEFT, 500L)
                        )
                    )
                ),
                NleVideoTrack(
                    id = "v2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(
                        NleVisualClip(
                            id = "seg_grp",
                            kind = VisualClipKind.GROUP,
                            title = "Group Overlay",
                            timelineStartMs = 1_500L,
                            durationMs = 1_500L,
                            groupedTracks = listOf(
                                NleVideoTrack(
                                    id = "sub_c",
                                    name = "SubC",
                                    zOrder = 0,
                                    clips = listOf(
                                        NleVisualClip(
                                            id = "seg_c",
                                            kind = VisualClipKind.VIDEO,
                                            title = "Seg C",
                                            timelineStartMs = 0L,
                                            durationMs = 1_500L,
                                            sourceStartMs = 1_000L,
                                            sourceDurationMs = 4_000L,
                                            sourceUri = fixture.absolutePath,
                                            transform = com.example.frameforge.model.NleTransform(xPct = 0.75f, yPct = 0.25f, scaleX = 0.4f, scaleY = 0.4f)
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            )
        )

        val ok = runBlocking {
            Media3ExportEngine.exportVideoProject(
                context = targetCtx,
                project = proj,
                outputFile = outMp4,
                hardwareProfile = HardwareDiagnosticsBridge.profileFlow.value
            )
        }
        assertTrue("Media3 Phase 5B transition + GROUP export failed", ok)
        assertTrue("Exported MP4 missing or too small", outMp4.exists() && outMp4.length() > 16_384L)

        val ex = MediaExtractor()
        ex.setDataSource(outMp4.absolutePath)
        var hasVideo = false
        var videoDurationUs = 0L
        for (i in 0 until ex.trackCount) {
            val fmt = ex.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/")) {
                hasVideo = true
                if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    videoDurationUs = fmt.getLong(MediaFormat.KEY_DURATION)
                }
            }
        }
        ex.release()
        assertTrue("Exported MP4 must contain valid video track", hasVideo)
        assertTrue("Exported MP4 duration too short: $videoDurationUs us", videoDurationUs >= 2_500_000L)
        Log.i(TAG, "PHASE5B_EXPORT_OK sizeBytes=${outMp4.length()} durationUs=$videoDurationUs")
        if (!InstrumentationRegistry.getArguments().containsKey("keepExport")) {
            outMp4.delete()
        }
    }

    private fun probeConcurrentDecoders(
        fixture: File,
        hardwareOnly: Boolean,
        maxCount: Int,
        logLine: (String) -> Unit
    ): Int {
        val extractor = MediaExtractor()
        extractor.setDataSource(fixture.absolutePath)
        var videoFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                videoFormat = fmt
                break
            }
        }
        extractor.release()
        val format = videoFormat ?: return 0

        val hwCodecName = if (hardwareOnly) {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
                !info.isEncoder &&
                    MediaFormat.MIMETYPE_VIDEO_AVC in info.supportedTypes &&
                    (if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else !info.name.startsWith("c2.android."))
            }?.name
        } else null

        val codecs = mutableListOf<MediaCodec>()
        val textures = mutableListOf<SurfaceTexture>()
        val surfaces = mutableListOf<Surface>()
        var succeeded = 0
        try {
            for (i in 0 until maxCount) {
                try {
                    val codec = if (hwCodecName != null) {
                        MediaCodec.createByCodecName(hwCodecName)
                    } else {
                        MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    }
                    codecs += codec
                    val st = SurfaceTexture(100 + i).apply { setDefaultBufferSize(1280, 720) }
                    textures += st
                    val surf = Surface(st)
                    surfaces += surf
                    codec.configure(format, surf, null, 0)
                    codec.start()
                    succeeded++
                } catch (t: Throwable) {
                    logLine("CODEC_LIMIT(hw=$hardwareOnly) failed at #${i + 1}: ${t.javaClass.simpleName}: ${t.message}")
                    break
                }
            }
        } finally {
            codecs.forEach { runCatching { it.stop() }; runCatching { it.release() } }
            surfaces.forEach { runCatching { it.release() } }
            textures.forEach { runCatching { it.release() } }
        }
        return succeeded
    }

    private data class RawStackResult(
        val readyCount: Int,
        val errorCount: Int,
        val firstFrameCount: Int,
        val uiFps: Float,
        val worstFrameMs: Long,
        val errors: List<String>
    )

    private fun measureRawSimultaneousExoPlayers(
        context: Context,
        container: FrameLayout,
        fixture: File,
        count: Int,
        mainHandler: Handler
    ): RawStackResult {
        val players = mutableListOf<ExoPlayer>()
        val views = mutableListOf<TextureView>()
        val ready = AtomicInteger(0)
        val errors = mutableListOf<String>()
        val firstFrames = AtomicInteger(0)
        val frameCount = AtomicInteger(0)
        var lastFrameNs = 0L
        var worstFrameMs = 0L
        var measuring = true

        val initLatch = CountDownLatch(1)
        mainHandler.post {
            container.removeAllViews()
            for (i in 0 until count) {
                val tv = TextureView(context)
                container.addView(tv, FrameLayout.LayoutParams(64, 36))
                views += tv
                val p = ExoPlayer.Builder(context).build()
                p.volume = 0f
                p.setVideoTextureView(tv)
                p.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) ready.incrementAndGet()
                    }
                    override fun onRenderedFirstFrame() {
                        firstFrames.incrementAndGet()
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        synchronized(errors) { errors += "${error.errorCodeName}: ${error.message}" }
                    }
                })
                p.setMediaItem(MediaItem.fromUri(fixture.toURI().toString()))
                p.prepare()
                p.playWhenReady = true
                players += p
            }
            val cb = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (!measuring) return
                    if (lastFrameNs > 0L) {
                        val dtMs = (frameTimeNanos - lastFrameNs) / 1_000_000L
                        if (dtMs > worstFrameMs) worstFrameMs = dtMs
                    }
                    lastFrameNs = frameTimeNanos
                    frameCount.incrementAndGet()
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
            Choreographer.getInstance().postFrameCallback(cb)
            initLatch.countDown()
        }
        initLatch.await(10, TimeUnit.SECONDS)
        Thread.sleep(2_200L)
        measuring = false

        val releaseLatch = CountDownLatch(1)
        mainHandler.post {
            players.forEach { runCatching { it.release() } }
            container.removeAllViews()
            releaseLatch.countDown()
        }
        releaseLatch.await(10, TimeUnit.SECONDS)

        return RawStackResult(
            readyCount = ready.get().coerceAtMost(count),
            errorCount = synchronized(errors) { errors.size },
            firstFrameCount = firstFrames.get().coerceAtMost(count),
            uiFps = frameCount.get() / 2.2f,
            worstFrameMs = worstFrameMs,
            errors = synchronized(errors) { errors.toList() }
        )
    }

    private data class ControllerStressResult(
        val maxLiveSlots: Int,
        val maxFrozenCount: Int,
        val uiFps: Float,
        val avgSyncMs: Double,
        val worstFrameMs: Long,
        val poolReuses: Int,
        val playersAllocated: Int,
        val lastWarning: String?
    )

    private fun measureControllerPlayback(
        context: Context,
        container: FrameLayout,
        tracks: List<NleVideoTrack>,
        durationToSweepMs: Long,
        stepMs: Long,
        mainHandler: Handler
    ): ControllerStressResult {
        val controller = MultiTrackPreviewController()
        val setupLatch = CountDownLatch(1)
        val frameCount = AtomicInteger(0)
        var lastFrameNs = 0L
        var worstFrameMs = 0L
        var measuring = true
        var maxFrozen = 0
        var maxLive = 0
        var lastWarn: String? = null
        val syncDurationsNs = mutableListOf<Long>()

        mainHandler.post {
            container.removeAllViews()
            tracks.forEach { tr ->
                val tv = TextureView(context)
                container.addView(tv, FrameLayout.LayoutParams(64, 36))
                controller.attachTextureView(tr.id, tv)
            }
            val cb = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (!measuring) return
                    if (lastFrameNs > 0L) {
                        val dtMs = (frameTimeNanos - lastFrameNs) / 1_000_000L
                        if (dtMs > worstFrameMs) worstFrameMs = dtMs
                    }
                    lastFrameNs = frameTimeNanos
                    frameCount.incrementAndGet()
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
            Choreographer.getInstance().postFrameCallback(cb)
            setupLatch.countDown()
        }
        setupLatch.await(10, TimeUnit.SECONDS)

        val steps = (durationToSweepMs / stepMs).toInt().coerceAtLeast(1)
        val sweepStartNs = System.nanoTime()
        for (s in 0..steps) {
            val tMs = s * stepMs
            val stepLatch = CountDownLatch(1)
            mainHandler.post {
                val t0 = System.nanoTime()
                controller.syncTimeline(context, tracks, tMs, isPlaying = true)
                syncDurationsNs += (System.nanoTime() - t0)
                val st = controller.slotStates.value
                val frozenCount = st.values.count { it.isFrozenFallback }
                val liveCount = st.values.count { !it.isFrozenFallback }
                if (frozenCount > maxFrozen) maxFrozen = frozenCount
                if (liveCount > maxLive) maxLive = liveCount
                controller.decoderWarning.value?.let { lastWarn = it }
                stepLatch.countDown()
            }
            stepLatch.await(5, TimeUnit.SECONDS)
            Thread.sleep(50L)
        }
        val elapsedSec = ((System.nanoTime() - sweepStartNs) / 1_000_000_000.0).toFloat().coerceAtLeast(0.1f)
        measuring = false

        var finalPoolReuses = 0
        var finalPlayersAllocated = 0
        val cleanupLatch = CountDownLatch(1)
        mainHandler.post {
            finalPoolReuses = controller.poolReusesCount
            finalPlayersAllocated = controller.playersAllocatedCount
            controller.releaseAll()
            container.removeAllViews()
            cleanupLatch.countDown()
        }
        cleanupLatch.await(10, TimeUnit.SECONDS)

        val avgSyncMs = if (syncDurationsNs.isEmpty()) 0.0 else syncDurationsNs.average() / 1_000_000.0
        return ControllerStressResult(
            maxLiveSlots = maxLive,
            maxFrozenCount = maxFrozen,
            uiFps = frameCount.get() / elapsedSec,
            avgSyncMs = avgSyncMs,
            worstFrameMs = worstFrameMs,
            poolReuses = finalPoolReuses,
            playersAllocated = finalPlayersAllocated,
            lastWarning = lastWarn
        )
    }
}
