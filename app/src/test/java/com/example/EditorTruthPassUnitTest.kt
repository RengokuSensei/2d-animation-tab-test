package com.example

import android.app.Application
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.CanvasBackgroundPreset
import com.example.frameforge.model.MotionEasingPreset
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleTransformKeyframe
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.ui.a2.ExportFormat
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.viewmodel.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch

/**
 * Commit 1 Truth Pass unit test suite verifying cross-track move + collision preview parity,
 * ripple delete, clip/audio duplication, empty cel hold materialization, and honest PNG background export.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EditorTruthPassUnitTest {

    @Test
    fun crossTrackMoveAndNearestNonOverlappingCollisionRule() {
        var proj = AnimationProject(
            name = "Cross Track Test",
            projectType = ProjectType.VIDEO,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 240,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "c_move",
                            kind = VisualClipKind.VIDEO,
                            title = "clip1.mp4",
                            timelineStartMs = 0L,
                            durationMs = 1_000L
                        )
                    )
                ),
                NleVideoTrack(
                    id = "v2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(
                        NleVisualClip(
                            id = "c_block",
                            kind = VisualClipKind.VIDEO,
                            title = "blocker.mp4",
                            timelineStartMs = 3_000L,
                            durationMs = 2_000L // occupies 3000..5000ms
                        )
                    )
                )
            )
        )

        // 1. Overlapping start of blocker at 2400ms (2400..3400):
        //    Nearest valid non-overlapping slot is 2000ms (2000..3000, delta 400ms) vs 5000ms (delta 2600ms).
        val previewLeft = NleTimelineEngine.previewMoveClip(
            project = proj,
            clipId = "c_move",
            targetTrackId = "v2",
            requestedStartMs = 2_400L,
            magneticSnap = false,
            playheadMs = 0L
        )
        assertNotNull(previewLeft)
        assertFalse(previewLeft!!.isTargetLocked)
        assertEquals("v2", previewLeft.targetTrackId)
        assertEquals(2_000L, previewLeft.resolvedStartMs)

        // Ghost preview and committed drop must match 1:1
        val (movedLeftProj, _) = NleTimelineEngine.moveClip(
            project = proj,
            clipId = "c_move",
            targetTrackId = "v2",
            requestedStartMs = 2_400L,
            magneticSnap = false,
            playheadMs = 0L
        )
        assertEquals(0, movedLeftProj.videoTracks[0].clips.size)
        val landedLeft = movedLeftProj.videoTracks[1].clips.find { it.id == "c_move" }!!
        assertEquals(previewLeft.resolvedStartMs, landedLeft.timelineStartMs)

        // 2. Overlapping tail of blocker at 4200ms (4200..5200): nearest non-overlapping slot is 5000ms
        val previewRight = NleTimelineEngine.previewMoveClip(
            project = proj,
            clipId = "c_move",
            targetTrackId = "v2",
            requestedStartMs = 4_200L,
            magneticSnap = false,
            playheadMs = 0L
        )!!
        assertEquals(5_000L, previewRight.resolvedStartMs)

        // 3. Locked destination track shows isTargetLocked=true in preview and blocks committed move
        val lockedProj = proj.copy(
            videoTracks = proj.videoTracks.map { if (it.id == "v2") it.copy(isLocked = true) else it }
        )
        val lockedPreview = NleTimelineEngine.previewMoveClip(
            project = lockedProj,
            clipId = "c_move",
            targetTrackId = "v2",
            requestedStartMs = 6_000L,
            magneticSnap = false,
            playheadMs = 0L
        )!!
        assertTrue(lockedPreview.isTargetLocked)

        val (unchangedProj, _) = NleTimelineEngine.moveClip(
            project = lockedProj,
            clipId = "c_move",
            targetTrackId = "v2",
            requestedStartMs = 6_000L,
            magneticSnap = false,
            playheadMs = 0L
        )
        assertEquals(1, unchangedProj.videoTracks[0].clips.size)
        assertEquals("c_move", unchangedProj.videoTracks[0].clips.first().id)

        // 4. Audio cross-track move A1 -> A2 obeys identical collision rule & ghost parity
        val audioProj = proj.copy(
            audioTracks = listOf(
                NleAudioTrack(
                    id = "a1",
                    name = "A1",
                    clips = listOf(
                        NleAudioClip(
                            id = "ac_move",
                            title = "bgm.m4a",
                            timelineStartMs = 0L,
                            durationMs = 1_000L
                        )
                    )
                ),
                NleAudioTrack(
                    id = "a2",
                    name = "A2",
                    clips = listOf(
                        NleAudioClip(
                            id = "ac_block",
                            title = "vo.wav",
                            timelineStartMs = 3_000L,
                            durationMs = 2_000L
                        )
                    )
                )
            )
        )
        val audioPreview = NleTimelineEngine.previewMoveAudioClip(
            project = audioProj,
            clipId = "ac_move",
            targetTrackId = "a2",
            requestedStartMs = 2_400L,
            magneticSnap = false,
            playheadMs = 0L
        )!!
        assertEquals(2_000L, audioPreview.resolvedStartMs)
        val (movedAudioProj, _) = NleTimelineEngine.moveAudioClip(
            project = audioProj,
            clipId = "ac_move",
            targetTrackId = "a2",
            requestedStartMs = 2_400L,
            magneticSnap = false,
            playheadMs = 0L
        )
        assertTrue(movedAudioProj.audioTracks[0].clips.isEmpty())
        assertEquals(2_000L, movedAudioProj.audioTracks[1].clips.find { it.id == "ac_move" }!!.timelineStartMs)
    }

    @Test
    fun rippleDeleteShiftsFollowingClipsForVideoAndAudio() {
        val proj = AnimationProject(
            name = "Ripple Test",
            projectType = ProjectType.VIDEO,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 240,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(id = "va", kind = VisualClipKind.VIDEO, title = "A", timelineStartMs = 0L, durationMs = 1_000L),
                        NleVisualClip(id = "vb", kind = VisualClipKind.VIDEO, title = "B", timelineStartMs = 1_000L, durationMs = 1_500L),
                        NleVisualClip(id = "vc", kind = VisualClipKind.VIDEO, title = "C", timelineStartMs = 3_000L, durationMs = 1_000L)
                    )
                )
            ),
            audioTracks = listOf(
                NleAudioTrack(
                    id = "a1",
                    name = "A1",
                    clips = listOf(
                        NleAudioClip(id = "ab", title = "B_audio", timelineStartMs = 500L, durationMs = 1_200L),
                        NleAudioClip(id = "ac", title = "C_audio", timelineStartMs = 2_000L, durationMs = 1_000L)
                    )
                )
            )
        )

        val afterVideoRipple = NleTimelineEngine.deleteClip(proj, "vb", ripple = true)
        val vClips = afterVideoRipple.videoTracks[0].clips
        assertEquals(listOf("va", "vc"), vClips.map { it.id })
        assertEquals(0L, vClips[0].timelineStartMs)
        assertEquals(1_500L, vClips[1].timelineStartMs)

        val afterAudioRipple = NleTimelineEngine.deleteAudioClip(afterVideoRipple, "ab", ripple = true)
        val aClips = afterAudioRipple.audioTracks[0].clips
        assertEquals(listOf("ac"), aClips.map { it.id })
        assertEquals(800L, aClips[0].timelineStartMs)
    }

    @Test
    fun duplicateClipAndAudioClipCloneKeyframesAndPlaceAtNextFreeSlot() {
        val kf = NleTransformKeyframe(
            timeOffsetMs = 400L,
            transform = NleTransform(xPct = 0.25f, yPct = 0.75f, scaleX = 1.4f, scaleY = 1.4f),
            easing = MotionEasingPreset.OVERSHOOT,
            bezierX1 = 0.34f,
            bezierY1 = 1.45f,
            bezierX2 = 0.64f,
            bezierY2 = 1.0f
        )
        val proj = AnimationProject(
            name = "Duplicate Test",
            projectType = ProjectType.VIDEO,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 240,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "v_orig",
                            kind = VisualClipKind.DRAWING_STICKER,
                            title = "HeroSticker",
                            timelineStartMs = 0L,
                            durationMs = 1_000L,
                            transformKeyframes = listOf(kf)
                        ),
                        NleVisualClip(
                            id = "v_next",
                            kind = VisualClipKind.DRAWING_STICKER,
                            title = "Neighbor",
                            timelineStartMs = 1_000L,
                            durationMs = 800L
                        )
                    )
                )
            ),
            audioTracks = listOf(
                NleAudioTrack(
                    id = "a1",
                    name = "A1",
                    clips = listOf(
                        NleAudioClip(
                            id = "a_orig",
                            title = "VoiceLine",
                            timelineStartMs = 200L,
                            durationMs = 900L,
                            gain = 1.35f,
                            fadeInMs = 100L,
                            fadeOutMs = 150L,
                            waveformPeaks = listOf(0.2f, 0.8f, 0.4f)
                        )
                    )
                )
            )
        )

        // v_next occupies 1000..1800ms, so duplicating v_orig (0..1000) skips obstacle and lands at 1800ms
        val (afterDupV, dupVId) = NleTimelineEngine.duplicateClip(proj, "v_orig")
        assertNotNull(dupVId)
        assertNotEquals("v_orig", dupVId)
        val clonedV = afterDupV.videoTracks[0].clips.find { it.id == dupVId }!!
        assertEquals(1_800L, clonedV.timelineStartMs)
        assertEquals(1, clonedV.transformKeyframes.size)
        assertEquals(1.45f, clonedV.transformKeyframes.first().bezierY1, 0.001f)
        assertEquals("HeroSticker Copy", clonedV.title)

        // Duplicate audio places directly after a_orig (200+900 = 1100ms) preserving mix params & peaks
        val (afterDupA, dupAId) = NleTimelineEngine.duplicateAudioClip(afterDupV, "a_orig")
        assertNotNull(dupAId)
        val clonedA = afterDupA.audioTracks[0].clips.find { it.id == dupAId }!!
        assertEquals(1_100L, clonedA.timelineStartMs)
        assertEquals(1.35f, clonedA.gain, 0.001f)
        assertEquals(3, clonedA.waveformPeaks.size)
    }

    @Test
    fun setCelHoldDurationMaterializesEmptyFrameAndMatchesLabelLookup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = StudioViewModel(app)
        vm.createNewProject("Hold Test", 1280, 720, 24)
        vm.addFrame()
        val lastFrameIdx = vm.project.value.totalFrames - 1
        assertFalse(vm.project.value.cels.any { it.frameIndex == lastFrameIdx })

        vm.setCelHoldDuration(lastFrameIdx, 3)

        val materialized = vm.project.value.cels.find { it.frameIndex == lastFrameIdx }
        assertNotNull(materialized)
        assertEquals(3, materialized!!.holdDuration)
        assertTrue(vm.statusMessage.value?.contains("Hold: 3f") == true)
    }

    private fun awaitMainLooperLatch(latch: CountDownLatch, timeoutMs: Long = 10_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (latch.count > 0L && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(15L)
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        return latch.count == 0L
    }

    @Test
    fun exportImageHonorsIncludeBackgroundFlagForPng() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = StudioViewModel(app)
        vm.createNewProject(
            name = "PNG Background Truth",
            width = 160,
            height = 90,
            fps = 24,
            backgroundPreset = CanvasBackgroundPreset.PURE_WHITE
        )

        val latchTransparent = CountDownLatch(1)
        var transparentPng: File? = null
        vm.exportImage(ExportFormat.PNG, includeBackground = false) { f ->
            transparentPng = f
            latchTransparent.countDown()
        }
        assertTrue(awaitMainLooperLatch(latchTransparent))
        assertNotNull(transparentPng)
        val bmpTrans = BitmapFactory.decodeFile(transparentPng!!.absolutePath)
        assertEquals(0, Color.alpha(bmpTrans.getPixel(0, 0)))

        val latchOpaque = CountDownLatch(1)
        var opaquePng: File? = null
        vm.exportImage(ExportFormat.PNG, includeBackground = true) { f ->
            opaquePng = f
            latchOpaque.countDown()
        }
        assertTrue(awaitMainLooperLatch(latchOpaque))
        assertNotNull(opaquePng)
        val bmpOpaque = BitmapFactory.decodeFile(opaquePng!!.absolutePath)
        assertEquals(255, Color.alpha(bmpOpaque.getPixel(0, 0)))

        transparentPng?.delete()
        opaquePng?.delete()
    }

    @Test
    fun undoReconcilesDeletedSelectedClip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = StudioViewModel(app)
        val origClip = NleVisualClip(
            id = "orig_clip_1",
            kind = VisualClipKind.VIDEO,
            title = "shot1.mp4",
            timelineStartMs = 0L,
            durationMs = 1_000L
        )
        val seeded = AnimationProject(
            name = "Undo Select Reconcile",
            projectType = ProjectType.VIDEO,
            canvasWidth = 1920,
            canvasHeight = 1080,
            fps = 24,
            totalFrames = 240,
            videoTracks = listOf(NleVideoTrack(id = "v1", name = "V1", zOrder = 0, clips = listOf(origClip)))
        )
        val storage = ProjectStorage(app)
        storage.saveProject(seeded)
        vm.loadProject(seeded.id)
        vm.selectNleClip("orig_clip_1")
        vm.duplicateNleClip("orig_clip_1")

        val dupId = vm.selectedNleClipId.value
        assertNotNull(dupId)
        assertNotEquals("orig_clip_1", dupId)
        assertEquals(2, vm.project.value.videoTracks.first().clips.size)

        vm.undo()
        assertEquals(1, vm.project.value.videoTracks.first().clips.size)
        // Selected clip ID must no longer dangle to the undone duplicate
        assertEquals("orig_clip_1", vm.selectedNleClipId.value)
        storage.deleteProject(seeded.id)
    }
}
