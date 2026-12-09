package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.frameforge.media.Media3ExportEngine
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VideoRotoscopingTrack
import com.example.frameforge.preflight.GpuTier
import com.example.frameforge.preflight.HardwareProfile
import com.example.frameforge.preflight.ProbeStatus
import kotlinx.coroutines.runBlocking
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
}
