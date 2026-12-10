package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.frameforge.cinema.ColorGradingState
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.media.Media3ExportEngine
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.CanvasBackgroundPreset
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.StrokePoint
import com.example.frameforge.model.ToolType
import com.example.frameforge.model.VideoRotoscopingTrack
import com.example.frameforge.preflight.GpuTier
import com.example.frameforge.preflight.HardwareProfile
import com.example.frameforge.preflight.ProbeStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class Media3ExportDeviceTest {

    private fun testHardwareProfile(): HardwareProfile = HardwareProfile(
        cacheKey = "device|1",
        gpuTier = GpuTier.FLAGSHIP,
        gpuVendor = "Qualcomm",
        gpuRenderer = "Adreno 735",
        vulkanSupported = true,
        agslSupported = true,
        displayRefreshHz = 60f,
        previewFpsCeiling = 60,
        exportFpsCeiling = 60,
        maxSafeWidth = 3840,
        maxSafeHeight = 2160,
        supportsHevc = true,
        supportsAvc4k = true,
        previewCacheBudgetMb = 128,
        cpuCores = 8,
        recommendedWorkerThreads = 4,
        totalRamMb = 12288,
        thermalStatus = "Nominal",
        nativeEngineLoaded = true,
        nativeSummary = "aarch64",
        probeStatus = ProbeStatus.READY,
        probeFailureCount = 0,
        probeDurationMs = 10L
    )

    @Test
    fun verifyRealHardwareMedia3ExportsOnDevice() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val fixtureAudio = File(ctx.cacheDir, "test_audio_colors.mp4")
        val fixtureSilent = File(ctx.cacheDir, "test_silent_purple.mp4")

        assertTrue("Missing test_audio_colors.mp4 fixture in ${fixtureAudio.absolutePath}", fixtureAudio.exists())
        assertTrue("Missing test_silent_purple.mp4 fixture in ${fixtureSilent.absolutePath}", fixtureSilent.exists())

        val hw = testHardwareProfile()

        // 1. Single clip with audio + static center RED Drawing Sticker (BitmapOverlay) -> 2.00s
        val redSticker = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            val c = Canvas(this)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED }
            c.drawCircle(160f, 160f, 110f, p)
        }
        val project1 = AnimationProject(
            projectType = ProjectType.VIDEO,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 24,
            totalFrames = 48,
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                clips = listOf(
                    A2VideoClip(
                        id = "c1",
                        title = "audio_colors.mp4",
                        startPct = 0f,
                        endPct = 100f,
                        sourceStartMs = 0L,
                        sourceDurationMs = 6_000L,
                        speed = 1.0f,
                        isCustomVideo = true,
                        videoUri = fixtureAudio.absolutePath
                    )
                )
            )
        )
        val out1 = File(cacheExports, "devtest_1_sticker.mp4")
        assertTrue(
            "Case 1 (Audio + Red Sticker) export failed",
            Media3ExportEngine.exportVideoProject(ctx, project1, out1, hw, stickerBitmap = redSticker)
        )

        // 2. Three split clips from different color windows (blue, green, yellow) -> sum ~3.00s
        val project2 = AnimationProject(
            projectType = ProjectType.VIDEO,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 24,
            totalFrames = 72,
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                clips = listOf(
                    A2VideoClip("s1", "seg1", 0f, 32.8f, 0L, 6_000L, 1.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath),
                    A2VideoClip("s2", "seg2", 33.8f, 66.1f, 2_000L, 6_000L, 1.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath),
                    A2VideoClip("s3", "seg3", 67.1f, 100f, 4_000L, 6_000L, 1.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath)
                )
            )
        )
        val out2 = File(cacheExports, "devtest_2_3splits.mp4")
        assertTrue(
            "Case 2 (3 Split Clips) export failed",
            Media3ExportEngine.exportVideoProject(ctx, project2, out2, hw)
        )

        // 3. Sped-up clip (2.0x) on a 2.00s clip (from 4.00s..6.00s yellow segment -> 1.00s output)
        val project3 = AnimationProject(
            projectType = ProjectType.VIDEO,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 24,
            totalFrames = 48,
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                clips = listOf(
                    A2VideoClip("sp1", "fast2x", 0f, 100f, 4_000L, 6_000L, 2.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath)
                )
            )
        )
        val out3 = File(cacheExports, "devtest_3_speed2x.mp4")
        assertTrue(
            "Case 3 (2.0x Speed + Audio Pitch) export failed",
            Media3ExportEngine.exportVideoProject(ctx, project3, out3, hw)
        )

        // 4. Mixed sequence: Clip WITH audio (1.5s) + SILENT clip (1.5s, no audio stream) -> ~3.00s
        val project4 = AnimationProject(
            projectType = ProjectType.VIDEO,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 24,
            totalFrames = 72,
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                clips = listOf(
                    A2VideoClip("m1", "with_audio", 0f, 49.5f, 0L, 6_000L, 1.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath),
                    A2VideoClip("m2", "silent", 50.5f, 100f, 0L, 1_500L, 1.0f, isCustomVideo = true, videoUri = fixtureSilent.absolutePath)
                )
            )
        )
        val out4 = File(cacheExports, "devtest_4_mixed_audio_silent.mp4")
        assertTrue(
            "Case 4 (Mixed Audio + Silent Sequence) export failed",
            Media3ExportEngine.exportVideoProject(ctx, project4, out4, hw)
        )
    }

    @Test
    fun verifyPhase3B2BDrawUnderlayExportsOnDevice() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val fixtureAudio = File(ctx.cacheDir, "test_audio_colors.mp4")
        val portraitBlack = File(ctx.cacheDir, "test_portrait_black.mp4")
        assertTrue("Missing test_audio_colors.mp4", fixtureAudio.exists())
        assertTrue("Missing test_portrait_black.mp4", portraitBlack.exists())

        val hw = testHardwareProfile()

        fun makeFilledCircleStrokes(color: Int, cx: Float = 320f, cy: Float = 180f, radius: Int = 56): List<DrawingStroke> =
            buildList {
                for (dy in -radius..radius step 6) {
                    val halfSpan = kotlin.math.sqrt((radius * radius - dy * dy).coerceAtLeast(0).toDouble()).toFloat()
                    if (halfSpan >= 2f) {
                        add(
                            DrawingStroke(
                                points = listOf(
                                    StrokePoint(cx - halfSpan, cy + dy, 1.0f),
                                    StrokePoint(cx + halfSpan, cy + dy, 1.0f)
                                ),
                                colorArgb = color,
                                size = 10f,
                                opacity = 1.0f,
                                toolType = ToolType.PEN
                            )
                        )
                    }
                }
            }

        // 1. 48-frame 24fps DRAW project, WHITE bg, 9:16 black underlay, red circle ONLY on frames 10..20
        val redCircleStrokes = makeFilledCircleStrokes(Color.RED)
        val project1 = AnimationProject(
            projectType = ProjectType.DRAW,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 24,
            totalFrames = 48,
            backgroundPreset = CanvasBackgroundPreset.PURE_WHITE,
            backgroundColorArgb = CanvasBackgroundPreset.PURE_WHITE.colorArgb,
            layers = listOf(AnimationLayer(id = "l1", name = "Ink", opacity = 1.0f)),
            cels = (10..20).map { f -> DrawingCel(frameIndex = f, layerId = "l1", strokes = redCircleStrokes) },
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                isUnderlay = true,
                clips = listOf(
                    A2VideoClip(
                        id = "u_portrait",
                        title = "portrait_black.mp4",
                        startPct = 0f,
                        endPct = 100f,
                        sourceStartMs = 0L,
                        sourceDurationMs = 5_000L,
                        speed = 1.0f,
                        isCustomVideo = true,
                        videoUri = portraitBlack.absolutePath
                    )
                )
            )
        )
        val out2b1 = File(cacheExports, "devtest_2b_1_draw_9x16_white.mp4")
        val stats1 = Media3ExportEngine.exportDrawProjectWithUnderlay(
            context = ctx,
            project = project1,
            outputFile = out2b1,
            hardwareProfile = hw,
            includeUnderlayAudio = false
        )
        assertTrue("3B-2B Test 1 failed: $stats1", stats1.success)
        assertTrue("Snapshot must release in finally", stats1.snapshotReleasedInFinally)
        assertTrue("Cache bounded: ${stats1.peakCacheSize} <= ${stats1.maxCacheEntries}", stats1.peakCacheSize <= stats1.maxCacheEntries)

        // 2. Preview-vs-Export isolated stage parity at Frame 15 (<5% pixels differ by >20 per channel)
        val celLayerF15 = DrawingEngine.compositeFrame(
            width = 640,
            height = 360,
            frameIndex = 15,
            layers = project1.layers,
            cels = project1.cels,
            backgroundColor = Color.TRANSPARENT,
            pdfTrack = null,
            totalFrames = project1.totalFrames,
            videoTrack = null,
            colorGradingState = ColorGradingState(),
            context = null
        )
        val expectedF15 = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(Color.WHITE)
            val paint = Paint().apply { color = Color.BLACK }
            // Preview Media3VideoSurfaceLayer draws centered 9:16 video (203x360) over resolved WHITE canvas
            val vp = com.example.frameforge.media.BackgroundPadGlEffect.computeFittedViewport(360, 640, 640, 360)
            canvas.drawRect(
                vp[0].toFloat(),
                0f,
                (vp[0] + vp[2]).toFloat(),
                360f,
                paint
            )
            canvas.drawBitmap(celLayerF15, 0f, 0f, null)
            if (!celLayerF15.isRecycled) celLayerF15.recycle()
        }
        val parityRefOut = File(cacheExports, "devtest_2b_4_parity_ref_f15.png")
        java.io.FileOutputStream(parityRefOut).use { expectedF15.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val mmr = MediaMetadataRetriever()
        mmr.setDataSource(out2b1.absolutePath)
        val exportedF15 = mmr.getFrameAtTime(625_000L, MediaMetadataRetriever.OPTION_CLOSEST)
        mmr.release()
        assertTrue("Failed to extract Frame 15 via MediaMetadataRetriever", exportedF15 != null)
        var diffCount = 0
        val totalPixels = 640 * 360
        for (y in 0 until 360) {
            for (x in 0 until 640) {
                val pExp = expectedF15.getPixel(x, y)
                val pAct = exportedF15!!.getPixel(x, y)
                val dr = kotlin.math.abs(Color.red(pExp) - Color.red(pAct))
                val dg = kotlin.math.abs(Color.green(pExp) - Color.green(pAct))
                val db = kotlin.math.abs(Color.blue(pExp) - Color.blue(pAct))
                if (dr > 20 || dg > 20 || db > 20) diffCount++
            }
        }
        val diffRatio = diffCount.toFloat() / totalPixels.toFloat()
        expectedF15.recycle()
        exportedF15?.recycle()
        assertTrue("Preview-vs-Export parity diff ${diffRatio * 100f}% exceeded 5%", diffRatio < 0.05f)

        // 3. 120-frame 60fps export of 12fps cels (24 frames @ 12fps, outputFpsMultiple=5)
        val alternatingCels = (0 until 24).map { f ->
            val celColor = if (f % 2 == 0) Color.BLUE else Color.GREEN
            DrawingCel(frameIndex = f, layerId = "l1", strokes = makeFilledCircleStrokes(celColor))
        }
        val project60 = AnimationProject(
            projectType = ProjectType.DRAW,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 12,
            totalFrames = 24,
            backgroundPreset = CanvasBackgroundPreset.PURE_WHITE,
            backgroundColorArgb = CanvasBackgroundPreset.PURE_WHITE.colorArgb,
            layers = listOf(AnimationLayer(id = "l1", name = "Ink", opacity = 1.0f)),
            cels = alternatingCels,
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                isUnderlay = true,
                clips = listOf(
                    A2VideoClip(
                        id = "u_60",
                        title = "portrait_black.mp4",
                        startPct = 0f,
                        endPct = 100f,
                        sourceStartMs = 0L,
                        sourceDurationMs = 5_000L,
                        speed = 1.0f,
                        isCustomVideo = true,
                        videoUri = portraitBlack.absolutePath
                    )
                )
            )
        )
        val out2b2 = File(cacheExports, "devtest_2b_2_60fps_12fps_cels.mp4")
        val stats60 = Media3ExportEngine.exportDrawProjectWithUnderlay(
            context = ctx,
            project = project60,
            outputFile = out2b2,
            hardwareProfile = hw,
            includeUnderlayAudio = false,
            outputFpsMultiple = 5
        )
        assertTrue("3B-2B Test 2 (12fps->60fps) failed: $stats60", stats60.success)
        assertTrue("Expected cache bounded (${stats60.peakCacheSize} <= ${stats60.maxCacheEntries})", stats60.peakCacheSize <= stats60.maxCacheEntries)
        assertTrue("Expected cache reuse with no thrash (hits=${stats60.cacheHitsObserved}, renders=${stats60.celRendersExecuted})", stats60.cacheHitsObserved >= 80 && stats60.celRendersExecuted <= 24)
        assertTrue("Snapshot must release in finally", stats60.snapshotReleasedInFinally)

        // 4. DRAW project with split + speed underlay (48f @ 24fps, 2.00s, clipped + sped + tail background)
        val projectSplitSpeed = AnimationProject(
            projectType = ProjectType.DRAW,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 24,
            totalFrames = 48,
            backgroundPreset = CanvasBackgroundPreset.PURE_WHITE,
            backgroundColorArgb = CanvasBackgroundPreset.PURE_WHITE.colorArgb,
            layers = listOf(AnimationLayer(id = "l1", name = "Ink", opacity = 1.0f)),
            cels = (0 until 48).map { f -> DrawingCel(frameIndex = f, layerId = "l1", strokes = makeFilledCircleStrokes(Color.YELLOW, radius = 36)) },
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                isUnderlay = true,
                clips = listOf(
                    A2VideoClip("ds1", "part1", 0f, 49.5f, 0L, 6_000L, 1.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath),
                    A2VideoClip("ds2", "part2", 50.5f, 100f, 2_000L, 6_000L, 2.0f, isCustomVideo = true, videoUri = fixtureAudio.absolutePath)
                )
            )
        )
        val out2b3 = File(cacheExports, "devtest_2b_3_split_speed_draw.mp4")
        val statsSplit = Media3ExportEngine.exportDrawProjectWithUnderlay(
            context = ctx,
            project = projectSplitSpeed,
            outputFile = out2b3,
            hardwareProfile = hw,
            includeUnderlayAudio = true
        )
        assertTrue("3B-2B Test 3 (Split + Speed Underlay) failed: $statsSplit", statsSplit.success)
        assertTrue("Snapshot must release in finally", statsSplit.snapshotReleasedInFinally)

        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(out2b3.absolutePath)
            val clip1Frame = retriever.getFrameAtTime(400_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
            val clip2Frame = retriever.getFrameAtTime(1_400_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
            assertNotNull("Clip 1 frame missing at 400ms", clip1Frame)
            assertNotNull("Clip 2 frame missing at 1400ms", clip2Frame)
            val p1Bg = clip1Frame!!.getPixel(30, 180)
            val p2Bg = clip2Frame!!.getPixel(30, 180)
            val p2Cel = clip2Frame.getPixel(320, 180)
            assertTrue(
                "Expected Clip 1 underlay BLUE at 400ms, got (${Color.red(p1Bg)},${Color.green(p1Bg)},${Color.blue(p1Bg)})",
                Color.blue(p1Bg) > 180 && Color.green(p1Bg) < 60 && Color.red(p1Bg) < 60
            )
            assertTrue(
                "Expected Clip 2 underlay GREEN at 1400ms, got (${Color.red(p2Bg)},${Color.green(p2Bg)},${Color.blue(p2Bg)})",
                Color.green(p2Bg) > 90 && Color.blue(p2Bg) < 60 && Color.red(p2Bg) < 60
            )
            assertTrue(
                "Expected YELLOW cel over Clip 2 at 1400ms, got (${Color.red(p2Cel)},${Color.green(p2Cel)},${Color.blue(p2Cel)})",
                Color.red(p2Cel) > 180 && Color.green(p2Cel) > 180 && Color.blue(p2Cel) < 60
            )
            clip1Frame.recycle()
            clip2Frame.recycle()
        } finally {
            retriever.release()
        }
    }

    @Test
    fun verifyPhase3B2B1080pStageParityOnDevice() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val portrait1080 = File(ctx.cacheDir, "test_1080_portrait_black.mp4")
        assertTrue("Missing test_1080_portrait_black.mp4 in ${portrait1080.absolutePath}", portrait1080.exists())

        val hw = testHardwareProfile()
        val outW = 1920
        val outH = 1080

        val redCircleStrokes = buildList {
            val cx = 960f
            val cy = 540f
            val radius = 160
            for (dy in -radius..radius step 10) {
                val halfSpan = kotlin.math.sqrt((radius * radius - dy * dy).coerceAtLeast(0).toDouble()).toFloat()
                if (halfSpan >= 4f) {
                    add(
                        DrawingStroke(
                            points = listOf(
                                StrokePoint(cx - halfSpan, cy + dy, 1.0f),
                                StrokePoint(cx + halfSpan, cy + dy, 1.0f)
                            ),
                            colorArgb = Color.RED,
                            size = 20f,
                            opacity = 1.0f,
                            toolType = ToolType.PEN
                        )
                    )
                }
            }
        }

        val project1080 = AnimationProject(
            projectType = ProjectType.DRAW,
            canvasWidth = outW,
            canvasHeight = outH,
            fps = 24,
            totalFrames = 48,
            backgroundPreset = CanvasBackgroundPreset.PURE_WHITE,
            backgroundColorArgb = CanvasBackgroundPreset.PURE_WHITE.colorArgb,
            layers = listOf(AnimationLayer(id = "l1", name = "Ink", opacity = 1.0f)),
            cels = (10..20).map { f -> DrawingCel(frameIndex = f, layerId = "l1", strokes = redCircleStrokes) },
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                isUnderlay = true,
                clips = listOf(
                    A2VideoClip(
                        id = "u_portrait_1080",
                        title = "portrait_1080.mp4",
                        startPct = 0f,
                        endPct = 100f,
                        sourceStartMs = 0L,
                        sourceDurationMs = 3_000L,
                        speed = 1.0f,
                        isCustomVideo = true,
                        videoUri = portrait1080.absolutePath
                    )
                )
            )
        )

        val out1080 = File(cacheExports, "devtest_2b_1080p_draw_9x16_white.mp4")
        val stats = Media3ExportEngine.exportDrawProjectWithUnderlay(
            context = ctx,
            project = project1080,
            outputFile = out1080,
            hardwareProfile = hw,
            includeUnderlayAudio = false
        )
        assertTrue("1080p DRAW+Underlay export failed: $stats", stats.success)
        assertTrue("Snapshot must release in finally", stats.snapshotReleasedInFinally)

        val celLayerF15 = DrawingEngine.compositeFrame(
            width = outW,
            height = outH,
            frameIndex = 15,
            layers = project1080.layers,
            cels = project1080.cels,
            backgroundColor = Color.TRANSPARENT,
            pdfTrack = null,
            totalFrames = project1080.totalFrames,
            videoTrack = null,
            colorGradingState = ColorGradingState(),
            context = null
        )
        val expectedF15 = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(Color.WHITE)
            val paint = Paint().apply { color = Color.BLACK }
            val vp = com.example.frameforge.media.BackgroundPadGlEffect.computeFittedViewport(1080, 1920, outW, outH)
            canvas.drawRect(vp[0].toFloat(), 0f, (vp[0] + vp[2]).toFloat(), outH.toFloat(), paint)
            canvas.drawBitmap(celLayerF15, 0f, 0f, null)
            if (!celLayerF15.isRecycled) celLayerF15.recycle()
        }

        val mmr = MediaMetadataRetriever()
        val exportedF15 = try {
            mmr.setDataSource(out1080.absolutePath)
            mmr.getFrameAtTime(625_000L, MediaMetadataRetriever.OPTION_CLOSEST)
        } finally {
            mmr.release()
        }
        assertNotNull("Failed to extract 1080p Frame 15", exportedF15)

        val totalPixels = outW * outH
        val expPx = IntArray(totalPixels)
        val actPx = IntArray(totalPixels)
        expectedF15.getPixels(expPx, 0, outW, 0, 0, outW, outH)
        exportedF15!!.getPixels(actPx, 0, outW, 0, 0, outW, outH)
        expectedF15.recycle()
        exportedF15.recycle()

        var diffCount = 0
        for (i in 0 until totalPixels) {
            val pExp = expPx[i]
            val pAct = actPx[i]
            val dr = kotlin.math.abs(Color.red(pExp) - Color.red(pAct))
            val dg = kotlin.math.abs(Color.green(pExp) - Color.green(pAct))
            val db = kotlin.math.abs(Color.blue(pExp) - Color.blue(pAct))
            if (dr > 20 || dg > 20 || db > 20) diffCount++
        }
        val diffRatio = diffCount.toFloat() / totalPixels.toFloat()
        android.util.Log.i("Media3ExportDeviceTest", "1080p parity diffPct=${diffRatio * 100f}")
        assertTrue("1080p Preview-vs-Export parity diff ${diffRatio * 100f}% exceeded 5%", diffRatio < 0.05f)
    }

    @Test
    fun verifyUi2A1080pPersistedTransformedStickerExport() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val blue1080 = File(ctx.cacheDir, "test_1080_blue.mp4")
        assertTrue("Missing test_1080_blue.mp4 in ${blue1080.absolutePath}", blue1080.exists())

        val hw = testHardwareProfile()
        val projectId = "ui2a-device-1080p"

        val redSquare = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val stickerFile = com.example.frameforge.export.ProjectMediaStore.persistStickerBitmap(
            context = ctx,
            projectId = projectId,
            stickerId = "ui2a_red_sq",
            bitmap = redSquare
        )
        redSquare.recycle()
        assertNotNull("Sticker PNG must persist", stickerFile)

        val v1Track = com.example.frameforge.model.NleVideoTrack(
            id = "track_v1",
            name = "V1",
            zOrder = 0,
            clips = listOf(
                com.example.frameforge.model.NleVisualClip(
                    id = "v1_blue",
                    kind = com.example.frameforge.model.VisualClipKind.VIDEO,
                    title = "blue_1080.mp4",
                    timelineStartMs = 0L,
                    durationMs = 3_000L,
                    sourceStartMs = 0L,
                    sourceDurationMs = 3_000L,
                    speed = 1.0f,
                    sourceUri = blue1080.absolutePath
                )
            )
        )
        val v2Track = com.example.frameforge.model.NleVideoTrack(
            id = "track_v2",
            name = "V2",
            zOrder = 1,
            clips = listOf(
                com.example.frameforge.model.NleVisualClip(
                    id = "st_red",
                    kind = com.example.frameforge.model.VisualClipKind.DRAWING_STICKER,
                    title = "Red Transform Sticker",
                    timelineStartMs = 1_000L,
                    durationMs = 1_200L,
                    sourceUri = stickerFile!!.absolutePath,
                    sourceProjectId = "draw_demo",
                    transform = com.example.frameforge.model.NleTransform(
                        xPct = 0.78f,
                        yPct = 0.28f,
                        scaleX = 0.35f,
                        scaleY = 0.35f,
                        rotationDeg = 20f,
                        opacity = 1.0f
                    )
                )
            )
        )
        val v3Proj = AnimationProject(
            id = projectId,
            schemaVersion = 3,
            projectType = ProjectType.VIDEO,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 72,
            videoTracks = listOf(v1Track, v2Track)
        )

        val outFile = File(cacheExports, "devtest_ui2a_1080p_v3_sticker.mp4")
        val ok = Media3ExportEngine.exportVideoProject(ctx, v3Proj, outFile, hw)
        assertTrue("UI-2A 1080p Schema v3 sticker export failed", ok)

        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(outFile.absolutePath)
            val fBefore = mmr.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST)
            val fDuring = mmr.getFrameAtTime(1_500_000L, MediaMetadataRetriever.OPTION_CLOSEST)
            val fAfter = mmr.getFrameAtTime(2_600_000L, MediaMetadataRetriever.OPTION_CLOSEST)
            assertNotNull("Missing frame at 0.5s", fBefore)
            assertNotNull("Missing frame at 1.5s", fDuring)
            assertNotNull("Missing frame at 2.6s", fAfter)

            val stX = (1920 * 0.78f).toInt()
            val stY = (1080 * 0.28f).toInt()

            val pBefore = fBefore!!.getPixel(stX, stY)
            val pDuringSticker = fDuring!!.getPixel(stX, stY)
            val pDuringBg = fDuring.getPixel(200, 900)
            val pAfter = fAfter!!.getPixel(stX, stY)

            assertTrue("Expected BLUE before sticker at 0.5s", Color.blue(pBefore) > 180 && Color.red(pBefore) < 60)
            assertTrue(
                "Expected RED transformed sticker at 1.5s ($stX,$stY), got (${Color.red(pDuringSticker)},${Color.green(pDuringSticker)},${Color.blue(pDuringSticker)})",
                Color.red(pDuringSticker) > 180 && Color.blue(pDuringSticker) < 60
            )
            assertTrue("Expected BLUE background outside sticker at 1.5s", Color.blue(pDuringBg) > 180 && Color.red(pDuringBg) < 60)
            assertTrue("Expected BLUE after sticker window at 2.6s", Color.blue(pAfter) > 180 && Color.red(pAfter) < 60)

            fBefore.recycle()
            fDuring.recycle()
            fAfter.recycle()
        } finally {
            mmr.release()
            com.example.frameforge.export.ProjectMediaStore.deleteProjectMedia(ctx, projectId)
        }
    }

    @Test
    fun verifyUi2BMultiTrackAudioExportAndWaveformPeaksOnDevice() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val blue1080 = File(ctx.cacheDir, "test_1080_blue.mp4")
        val musicM4a = File(ctx.cacheDir, "test_music_330.m4a")
        assertTrue("Missing test_1080_blue.mp4 in ${blue1080.absolutePath}", blue1080.exists())
        assertTrue("Missing test_music_330.m4a in ${musicM4a.absolutePath}", musicM4a.exists())

        val wavFile = File(ctx.cacheDir, "test_ui2b_vo_440.wav")
        try {
            // Generate clean 1.8s 440Hz mono 16-bit WAV simulating MicRecorder output
            val sr = 44100
            val frames = (sr * 1.8).toInt()
            val dataBytes = frames * 2
            java.io.FileOutputStream(wavFile).use { fos ->
                com.example.frameforge.audio.WavHeader.write(fos, channels = 1, sampleRate = sr, dataBytes = dataBytes)
                val buf = java.nio.ByteBuffer.allocate(dataBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until frames) {
                    val v = (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / sr) * 18000.0).toInt().toShort()
                    buf.putShort(v)
                }
                fos.write(buf.array())
            }

            // 1. Verify WaveformPeaks extraction on both WAV streaming & AAC MediaCodec paths
            val (wavDurMs, wavPeaks) = com.example.frameforge.audio.WaveformPeaks.extractFromFile(wavFile.absolutePath, 100)
            assertTrue("Expected WAV duration >= 1700ms, got $wavDurMs", wavDurMs >= 1700L)
            assertTrue("Expected non-silent WAV peaks, max=${wavPeaks.maxOrNull()}", (wavPeaks.maxOrNull() ?: 0f) > 0.35f)

            val (m4aDurMs, m4aPeaks) = com.example.frameforge.audio.WaveformPeaks.extractFromFile(musicM4a.absolutePath, 100)
            assertTrue("Expected M4A duration >= 2000ms, got $m4aDurMs", m4aDurMs >= 2000L)
            assertTrue("Expected non-silent M4A peaks, max=${m4aPeaks.maxOrNull()}", (m4aPeaks.maxOrNull() ?: 0f) > 0.15f)

            // 2. Build Schema v3 multi-track Video + 2 Audio Stems (A1 WAV w/ gap+fades + A2 AAC w/ pan)
            val v1Track = com.example.frameforge.model.NleVideoTrack(
                id = "track_v1",
                name = "V1",
                zOrder = 0,
                clips = listOf(
                    com.example.frameforge.model.NleVisualClip(
                        id = "v1_blue",
                        kind = com.example.frameforge.model.VisualClipKind.VIDEO,
                        title = "blue_1080.mp4",
                        timelineStartMs = 0L,
                        durationMs = 2_800L,
                        sourceStartMs = 0L,
                        sourceDurationMs = 3_000L,
                        speed = 1.0f,
                        sourceUri = blue1080.absolutePath
                    )
                )
            )
            val a1Track = com.example.frameforge.model.NleAudioTrack(
                id = "track_a1",
                name = "A1",
                volume = 1.0f,
                pan = 0.0f,
                clips = listOf(
                    com.example.frameforge.model.NleAudioClip(
                        id = "a1_vo",
                        title = "Voiceover",
                        audioUri = wavFile.absolutePath,
                        timelineStartMs = 400L, // exercises leading silence gap padding
                        durationMs = 1_800L,
                        sourceStartMs = 0L,
                        sourceDurationMs = wavDurMs,
                        gain = 1.15f,
                        fadeInMs = 200L,
                        fadeOutMs = 200L,
                        isVoiceover = true,
                        waveformPeaks = wavPeaks
                    )
                )
            )
            val a2Track = com.example.frameforge.model.NleAudioTrack(
                id = "track_a2",
                name = "A2",
                volume = 0.85f,
                pan = -0.45f,
                clips = listOf(
                    com.example.frameforge.model.NleAudioClip(
                        id = "a2_bgm",
                        title = "music_330.m4a",
                        audioUri = musicM4a.absolutePath,
                        timelineStartMs = 0L,
                        durationMs = 2_400L,
                        sourceStartMs = 0L,
                        sourceDurationMs = m4aDurMs,
                        gain = 0.9f,
                        fadeInMs = 150L,
                        fadeOutMs = 250L,
                        isVoiceover = false,
                        waveformPeaks = m4aPeaks
                    )
                )
            )
            val proj = AnimationProject(
                id = "ui2b-device-multistem",
                schemaVersion = 3,
                projectType = ProjectType.VIDEO,
                canvasWidth = 1920,
                canvasHeight = 1080,
                fps = 24,
                totalFrames = 68,
                videoTracks = listOf(v1Track),
                audioTracks = listOf(a1Track, a2Track)
            )

            val outFile = File(cacheExports, "devtest_ui2b_1080p_multitrack_audio.mp4")
            val ok = Media3ExportEngine.exportVideoProject(ctx, proj, outFile, testHardwareProfile())
            assertTrue("UI-2B multi-track audio 1080p export failed", ok)
            assertTrue("Exported MP4 too small: ${outFile.length()}", outFile.length() > 15_000L)

            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(outFile.absolutePath)
                assertTrue("Expected HAS_VIDEO=yes", mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
                assertTrue("Expected HAS_AUDIO=yes", mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
                val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                assertTrue("Expected duration >= 2400ms, got $durMs", durMs >= 2400L)
            } finally {
                mmr.release()
            }

            val extractor = android.media.MediaExtractor()
            try {
                extractor.setDataSource(outFile.absolutePath)
                var hasH264 = false
                var hasAac = false
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(android.media.MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        hasH264 = true
                        val w = fmt.getInteger(android.media.MediaFormat.KEY_WIDTH)
                        val h = fmt.getInteger(android.media.MediaFormat.KEY_HEIGHT)
                        assertTrue("Expected 1920x1080 video track, got ${w}x${h}", w == 1920 && h == 1080)
                    } else if (mime.startsWith("audio/")) {
                        hasAac = true
                        val srOut = fmt.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
                        val durUs = if (fmt.containsKey(android.media.MediaFormat.KEY_DURATION)) fmt.getLong(android.media.MediaFormat.KEY_DURATION) else 0L
                        assertTrue("Expected valid audio sample rate >= 44100, got $srOut", srOut >= 44100)
                        assertTrue("Expected audio duration >= 2_200_000us, got $durUs", durUs >= 2_200_000L)
                    }
                }
                assertTrue("Missing video track in exported MP4", hasH264)
                assertTrue("Missing AAC audio track in exported MP4", hasAac)
            } finally {
                extractor.release()
            }
        } finally {
            wavFile.delete()
        }
    }

    @Test
    fun verifyUi3PaintingFillAndEraserIsolation1080pExport() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val inputMp4 = File(ctx.cacheDir, "test_1080_blue.mp4")
        assertTrue("Missing test_1080_blue.mp4 in ${inputMp4.absolutePath}", inputMp4.exists() && inputMp4.length() > 0L)

        // 1. Build a drawing with an ink outline + Close-Gap Scanline Fill + Eraser on Top layer + Alpha-Lock clip
        val lineLayer = AnimationLayer(id = "l_line", name = "Line Art", isVisible = true)
        val fillLayer = AnimationLayer(id = "l_fill", name = "Color", isVisible = true, isAlphaLocked = true)

        val refBmp = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        refBmp.eraseColor(Color.TRANSPARENT)
        val refCanvas = Canvas(refBmp)
        val boxInk = Paint().apply {
            color = Color.BLACK
            strokeWidth = 4f
            style = Paint.Style.STROKE
            isAntiAlias = false
        }
        // Closed square with small 2px gap on right edge
        refCanvas.drawLine(60f, 30f, 260f, 30f, boxInk)
        refCanvas.drawLine(60f, 150f, 260f, 150f, boxInk)
        refCanvas.drawLine(60f, 30f, 60f, 150f, boxInk)
        refCanvas.drawLine(260f, 30f, 260f, 88f, boxInk)
        refCanvas.drawLine(260f, 92f, 260f, 150f, boxInk)

        val fillRects = com.example.frameforge.painting.ScanlineFillEngine.computeFillRects(
            referenceBitmap = refBmp,
            seedX = 960,
            seedY = 540,
            fillColor = Color.RED,
            tolerance = 24,
            closeGapPx = 3,
            docWidth = 1920,
            docHeight = 1080
        )
        refBmp.recycle()
        assertTrue("Expected ScanlineFillEngine rects for 1080p doc", fillRects.isNotEmpty())

        val fillStroke = DrawingStroke(
            points = listOf(StrokePoint(960f, 540f)),
            colorArgb = Color.RED,
            toolType = ToolType.FILL,
            size = 1f,
            fillRects = fillRects
        )
        val alphaClipGreen = DrawingStroke(
            points = listOf(StrokePoint(100f, 540f), StrokePoint(1800f, 540f)),
            colorArgb = Color.GREEN,
            toolType = ToolType.PEN,
            size = 40f,
            isAlphaClipped = true
        )
        val topOutline = DrawingStroke(
            points = listOf(StrokePoint(360f, 180f), StrokePoint(1560f, 180f)),
            colorArgb = Color.BLUE,
            toolType = ToolType.PEN,
            size = 18f
        )
        val topEraseCenter = DrawingStroke(
            points = listOf(StrokePoint(960f, 120f), StrokePoint(960f, 240f)),
            colorArgb = Color.TRANSPARENT,
            toolType = ToolType.ERASER,
            size = 60f
        )

        val cels = (0 until 12).map { f ->
            listOf(
                DrawingCel(frameIndex = f, layerId = "l_fill", strokes = listOf(fillStroke, alphaClipGreen)),
                DrawingCel(frameIndex = f, layerId = "l_line", strokes = listOf(topOutline, topEraseCenter))
            )
        }.flatten()

        val proj = AnimationProject(
            id = "ui3-device-draw-export",
            schemaVersion = 3,
            projectType = ProjectType.DRAW,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 12,
            backgroundPreset = CanvasBackgroundPreset.PURE_WHITE,
            backgroundColorArgb = 0xFFFFFFFFL,
            layers = listOf(fillLayer, lineLayer),
            cels = cels,
            videoTrack = VideoRotoscopingTrack(
                isEnabled = true,
                isUnderlay = true,
                clips = listOf(
                    A2VideoClip(
                        id = "u3_underlay",
                        title = "test_1080_blue.mp4",
                        startPct = 0f,
                        endPct = 100f,
                        sourceStartMs = 0L,
                        sourceDurationMs = 1000L,
                        isCustomVideo = true,
                        videoUri = inputMp4.absolutePath
                    )
                )
            )
        )

        // Verify composited frame honors Alpha Lock + Eraser isolation
        val checkBmp = DrawingEngine.compositeFrame(
            width = 1920,
            height = 1080,
            frameIndex = 0,
            layers = proj.layers,
            cels = proj.cels,
            backgroundColor = Color.WHITE
        )
        assertTrue("Alpha-clipped Green stroke must land inside RED fill at (960,540)", checkBmp.getPixel(960, 540) == Color.GREEN)
        assertTrue("Alpha-clipped Green stroke must NOT spill outside fill at (120,540)", checkBmp.getPixel(120, 540) == Color.WHITE)
        assertTrue("Erased spot on top line layer must reveal RED fill underneath (not black hole)", checkBmp.getPixel(960, 195) == Color.RED)
        checkBmp.recycle()

        val outFile = File(cacheExports, "devtest_ui3_1080p_fill_isolated.mp4")
        val stats = Media3ExportEngine.exportDrawProjectWithUnderlay(
            context = ctx,
            project = proj,
            outputFile = outFile,
            hardwareProfile = testHardwareProfile(),
            colorGradingState = ColorGradingState(),
            includeUnderlayAudio = false
        )
        assertTrue("UI-3 DRAW+Fill+Underlay export failed: $stats", stats.success)
        assertTrue("Exported MP4 too small", outFile.length() > 10_000L)

        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(outFile.absolutePath)
            assertTrue("Expected HAS_VIDEO=yes", mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
            val frame = mmr.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            assertNotNull("Expected decoded exported frame", frame)
            // Inside fill area around (960, 540), Green should dominate over R/B
            val p = frame!!.getPixel(960, 540)
            assertTrue("Expected green alpha-locked fill pixel in exported MP4, got #${Integer.toHexString(p)}", Color.green(p) > Color.red(p) + 40)
        } finally {
            mmr.release()
        }
    }

    @Test
    fun verifyDay4KeyframePreviewVsExport1080pParityOnDevice() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheExports = File(ctx.cacheDir, "frameforge_exports").apply { mkdirs() }
        val blue1080 = File(ctx.cacheDir, "test_1080_blue.mp4")
        assertTrue("Missing test_1080_blue.mp4 in ${blue1080.absolutePath}", blue1080.exists())

        val hw = testHardwareProfile()
        val projectId = "day4-device-1080p-keyframes"

        val redSquare = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val stickerFile = com.example.frameforge.export.ProjectMediaStore.persistStickerBitmap(
            context = ctx,
            projectId = projectId,
            stickerId = "day4_anim_red_sq",
            bitmap = redSquare
        )
        redSquare.recycle()
        assertNotNull("Day 4 sticker PNG must persist", stickerFile)

        // V1: Animated blue 1080p video moving across bottom row (yPct = 0.72) Left -> Right while fading
        val vClip = com.example.frameforge.model.NleVisualClip(
            id = "day4_v1_anim",
            kind = com.example.frameforge.model.VisualClipKind.VIDEO,
            title = "blue_1080_anim.mp4",
            timelineStartMs = 0L,
            durationMs = 3_000L,
            sourceStartMs = 0L,
            sourceDurationMs = 3_000L,
            speed = 1.0f,
            sourceUri = blue1080.absolutePath,
            transformKeyframes = listOf(
                com.example.frameforge.model.NleTransformKeyframe(
                    timeOffsetMs = 0L,
                    transform = com.example.frameforge.model.NleTransform(
                        xPct = 0.25f,
                        yPct = 0.72f,
                        scaleX = 0.35f,
                        scaleY = 0.35f,
                        rotationDeg = 0f,
                        opacity = 1.0f
                    ),
                    easing = com.example.frameforge.model.MotionEasingPreset.LINEAR
                ),
                com.example.frameforge.model.NleTransformKeyframe(
                    timeOffsetMs = 2_800L,
                    transform = com.example.frameforge.model.NleTransform(
                        xPct = 0.75f,
                        yPct = 0.72f,
                        scaleX = 0.35f,
                        scaleY = 0.35f,
                        rotationDeg = 30f,
                        opacity = 0.50f
                    ),
                    easing = com.example.frameforge.model.MotionEasingPreset.LINEAR
                )
            )
        )

        // V2: Animated red sticker moving across top row (yPct = 0.25) Right -> Left via EASE_IN_OUT
        val sClip = com.example.frameforge.model.NleVisualClip(
            id = "day4_st_anim",
            kind = com.example.frameforge.model.VisualClipKind.DRAWING_STICKER,
            title = "Animated Red Sticker",
            timelineStartMs = 0L,
            durationMs = 3_000L,
            sourceUri = stickerFile!!.absolutePath,
            transformKeyframes = listOf(
                com.example.frameforge.model.NleTransformKeyframe(
                    timeOffsetMs = 0L,
                    transform = com.example.frameforge.model.NleTransform(
                        xPct = 0.78f,
                        yPct = 0.25f,
                        scaleX = 0.28f,
                        scaleY = 0.28f,
                        rotationDeg = 0f,
                        opacity = 1.0f
                    ),
                    easing = com.example.frameforge.model.MotionEasingPreset.EASE_IN_OUT
                ),
                com.example.frameforge.model.NleTransformKeyframe(
                    timeOffsetMs = 2_800L,
                    transform = com.example.frameforge.model.NleTransform(
                        xPct = 0.22f,
                        yPct = 0.25f,
                        scaleX = 0.28f,
                        scaleY = 0.28f,
                        rotationDeg = -45f,
                        opacity = 0.50f
                    ),
                    easing = com.example.frameforge.model.MotionEasingPreset.EASE_IN_OUT
                )
            )
        )

        val proj = AnimationProject(
            id = projectId,
            schemaVersion = 3,
            projectType = ProjectType.VIDEO,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 72,
            videoTracks = listOf(
                com.example.frameforge.model.NleVideoTrack(
                    id = "track_v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(vClip)
                ),
                com.example.frameforge.model.NleVideoTrack(
                    id = "track_v2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(sClip)
                )
            )
        )

        val outFile = File(cacheExports, "devtest_day4_1080p_keyframes.mp4")
        val ok = Media3ExportEngine.exportVideoProject(ctx, proj, outFile, hw)
        assertTrue("Day 4 1080p keyframe export failed", ok)
        assertTrue("Day 4 exported MP4 too small", outFile.length() > 15_000L)

        val mmr = MediaMetadataRetriever()
        val videoBlueByTs = mutableMapOf<Long, Int>()
        val stickerRedByTs = mutableMapOf<Long, Int>()
        try {
            mmr.setDataSource(outFile.absolutePath)
            assertTrue("Expected HAS_VIDEO=yes", mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")

            val timestampsMs = listOf(250L, 1_400L, 2_550L)
            for (tMs in timestampsMs) {
                val frame = mmr.getFrameAtTime(tMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                assertNotNull("Expected frame at ${tMs}ms", frame)
                assertTrue("Expected 1920x1080 frame", frame!!.width == 1920 && frame.height == 1080)

                val vTr = com.example.frameforge.motion.MotionKeyframeEngine.evaluateTransformAt(vClip, tMs)
                val vx = (1920 * vTr.xPct).toInt().coerceIn(0, 1919)
                val vy = (1080 * vTr.yPct).toInt().coerceIn(0, 1079)
                val pV = frame.getPixel(vx, vy)
                assertTrue(
                    "Expected BLUE animated V1 pixel at ${tMs}ms ($vx,$vy), got rgb(${Color.red(pV)},${Color.green(pV)},${Color.blue(pV)})",
                    Color.blue(pV) > Color.red(pV) + 50
                )
                videoBlueByTs[tMs] = Color.blue(pV)

                val sTr = com.example.frameforge.motion.MotionKeyframeEngine.evaluateTransformAt(sClip, tMs)
                val sx = (1920 * sTr.xPct).toInt().coerceIn(0, 1919)
                val sy = (1080 * sTr.yPct).toInt().coerceIn(0, 1079)
                val pS = frame.getPixel(sx, sy)
                assertTrue(
                    "Expected RED animated sticker pixel at ${tMs}ms ($sx,$sy), got rgb(${Color.red(pS)},${Color.green(pS)},${Color.blue(pS)})",
                    Color.red(pS) > Color.blue(pS) + 50
                )
                stickerRedByTs[tMs] = Color.red(pS)

                // Verify opposite sides remain dark background (proving scale + translation track cleanly)
                if (tMs == 250L) {
                    val emptyRightVideo = frame.getPixel(1680, vy)
                    val emptyLeftSticker = frame.getPixel(240, sy)
                    assertTrue("Right of V1 should be black at 250ms, got #${Integer.toHexString(emptyRightVideo)}", Color.blue(emptyRightVideo) < 40)
                    assertTrue("Left of Sticker should be black at 250ms, got #${Integer.toHexString(emptyLeftSticker)}", Color.red(emptyLeftSticker) < 40)
                } else if (tMs == 2_550L) {
                    val emptyLeftVideo = frame.getPixel(240, vy)
                    val emptyRightSticker = frame.getPixel(1680, sy)
                    assertTrue("Left of V1 should be black at 2550ms, got #${Integer.toHexString(emptyLeftVideo)}", Color.blue(emptyLeftVideo) < 40)
                    assertTrue("Right of Sticker should be black at 2550ms, got #${Integer.toHexString(emptyRightSticker)}", Color.red(emptyRightSticker) < 40)
                }
                frame.recycle()
            }

            assertTrue(
                "Expected V1 animated opacity decay from 250ms (${videoBlueByTs[250L]}) to 2550ms (${videoBlueByTs[2550L]})",
                videoBlueByTs[250L]!! > videoBlueByTs[2_550L]!! + 30
            )
            assertTrue(
                "Expected Sticker animated opacity decay from 250ms (${stickerRedByTs[250L]}) to 2550ms (${stickerRedByTs[2550L]})",
                stickerRedByTs[250L]!! > stickerRedByTs[2_550L]!! + 30
            )
        } finally {
            mmr.release()
        }
    }
}
