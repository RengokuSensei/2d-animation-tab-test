package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.MotionEasingPreset
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleTransformKeyframe
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.motion.CubicBezierSolver
import com.example.frameforge.motion.MotionKeyframeController
import com.example.frameforge.motion.MotionKeyframeEngine
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Dedicated Day 4 unit test suite for Cubic Bezier easing, Video Editor transform keyframes,
 * split/trim rebasing, and Schema v3 pre-Day-4 backward compatibility.
 * Kept separate from frozen FrameForgeUnitTest.kt per Day 4+ hygiene rules.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MotionUnitTest {

    @Test
    fun cubicBezierSolverEndpointsMonotonicityOvershootAndVelocity() {
        for (preset in MotionEasingPreset.entries) {
            assertEquals("Start at 0 must be exact 0 for $preset", 0f, CubicBezierSolver.evaluatePreset(0f, preset), 1e-4f)
            assertEquals("End at 1 must be exact 1 for $preset", 1f, CubicBezierSolver.evaluatePreset(1f, preset), 1e-4f)
        }

        // LINEAR matches identity
        assertEquals(0.25f, CubicBezierSolver.evaluatePreset(0.25f, MotionEasingPreset.LINEAR), 1e-4f)
        assertEquals(0.75f, CubicBezierSolver.evaluatePreset(0.75f, MotionEasingPreset.LINEAR), 1e-4f)

        // EASE_IN starts slow (< linear) and ends fast; EASE_OUT starts fast (> linear)
        assertTrue(CubicBezierSolver.evaluatePreset(0.25f, MotionEasingPreset.EASE_IN) < 0.25f)
        assertTrue(CubicBezierSolver.evaluatePreset(0.25f, MotionEasingPreset.EASE_OUT) > 0.25f)

        // Velocity checks: EASE_IN-OUT peaks near middle compared to boundaries
        val vStart = CubicBezierSolver.evaluateVelocity(0.05f, 0.42f, 0f, 0.58f, 1f)
        val vMid = CubicBezierSolver.evaluateVelocity(0.50f, 0.42f, 0f, 0.58f, 1f)
        val vEnd = CubicBezierSolver.evaluateVelocity(0.95f, 0.42f, 0f, 0.58f, 1f)
        assertTrue("Ease In-Out peak velocity at 0.5 ($vMid) should exceed edges ($vStart, $vEnd)", vMid > vStart && vMid > vEnd)

        // OVERSHOOT goes cleanly above 1.0 mid-curve and lands at exact 1.0
        val overshootSamples = CubicBezierSolver.sampleValueCurve(
            MotionEasingPreset.OVERSHOOT.cx1,
            MotionEasingPreset.OVERSHOOT.cy1,
            MotionEasingPreset.OVERSHOOT.cx2,
            MotionEasingPreset.OVERSHOOT.cy2,
            steps = 40
        )
        assertTrue("Overshoot curve should exceed 1.0f", overshootSamples.maxOrNull()!! > 1.02f)
        assertEquals(1.0f, overshootSamples.last(), 1e-4f)
    }

    @Test
    fun motionKeyframeEngineInterpolatesMultiSegmentTransformsAccurately() {
        val clip = NleVisualClip(
            id = "clip_anim",
            kind = VisualClipKind.DRAWING_STICKER,
            timelineStartMs = 1_000L,
            durationMs = 3_000L,
            transform = NleTransform(xPct = 0.1f),
            transformKeyframes = listOf(
                NleTransformKeyframe(
                    timeOffsetMs = 500L,
                    transform = NleTransform(xPct = 0.2f, yPct = 0.3f, scaleX = 0.5f, scaleY = 0.5f, rotationDeg = 0f, opacity = 1.0f),
                    easing = MotionEasingPreset.LINEAR
                ),
                NleTransformKeyframe(
                    timeOffsetMs = 1_500L,
                    transform = NleTransform(xPct = 0.8f, yPct = 0.7f, scaleX = 1.5f, scaleY = 1.5f, rotationDeg = 90f, opacity = 0.4f),
                    easing = MotionEasingPreset.EASE_OUT
                ),
                NleTransformKeyframe(
                    timeOffsetMs = 2_500L,
                    transform = NleTransform(xPct = 0.4f, yPct = 0.2f, scaleX = 1.0f, scaleY = 1.0f, rotationDeg = 180f, opacity = 0.9f),
                    easing = MotionEasingPreset.LINEAR
                )
            )
        )

        // Before first keyframe holds first keyframe transform
        val holdBefore = MotionKeyframeEngine.evaluateTransformAt(clip, 1_100L)
        assertEquals(0.2f, holdBefore.xPct, 1e-4f)
        assertEquals(0f, holdBefore.rotationDeg, 1e-4f)

        // Midpoint of first LINEAR segment (local 1000ms => global 2000ms)
        val midSeg1 = MotionKeyframeEngine.evaluateTransformAt(clip, 2_000L)
        assertEquals(0.5f, midSeg1.xPct, 1e-4f)
        assertEquals(0.5f, midSeg1.yPct, 1e-4f)
        assertEquals(1.0f, midSeg1.scaleX, 1e-4f)
        assertEquals(45f, midSeg1.rotationDeg, 1e-3f)
        assertEquals(0.7f, midSeg1.opacity, 1e-4f)

        // Exact keyframe 2 (local 1500ms => global 2500ms)
        val atKf2 = MotionKeyframeEngine.evaluateTransformAt(clip, 2_500L)
        assertEquals(0.8f, atKf2.xPct, 1e-4f)
        assertEquals(90f, atKf2.rotationDeg, 1e-3f)

        // After last keyframe holds final keyframe transform
        val holdAfter = MotionKeyframeEngine.evaluateTransformAt(clip, 3_900L)
        assertEquals(0.4f, holdAfter.xPct, 1e-4f)
        assertEquals(180f, holdAfter.rotationDeg, 1e-3f)
        assertEquals(0.9f, holdAfter.opacity, 1e-4f)
    }

    @Test
    fun motionControllerUpsertRemoveCurveUpdateAndNavHelpers() {
        var project = AnimationProject(
            id = "ctrl_test",
            schemaVersion = 3,
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "track_v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "c1",
                            kind = VisualClipKind.VIDEO,
                            timelineStartMs = 0L,
                            durationMs = 2_000L,
                            transform = NleTransform(xPct = 0.5f, yPct = 0.5f)
                        )
                    )
                )
            )
        )
        var historyCount = 0
        val controller = MotionKeyframeController(
            getProject = { project },
            setProject = { project = it },
            pushHistory = { historyCount++ },
            showStatus = {}
        )

        // Static edit when zero keyframes exist mutates base transform directly
        controller.updateTransformAtPlayhead("c1", 400L, NleTransform(xPct = 0.3f, yPct = 0.4f))
        assertTrue(project.videoTracks[0].clips[0].transformKeyframes.isEmpty())
        assertEquals(0.3f, project.videoTracks[0].clips[0].transform.xPct, 1e-4f)

        // Add keyframes at 200ms and 1600ms
        controller.toggleKeyframeAtPlayhead("c1", 200L)
        controller.toggleKeyframeAtPlayhead("c1", 1_600L)
        assertEquals(2, project.videoTracks[0].clips[0].transformKeyframes.size)
        assertEquals(2, historyCount)

        // Editing transform at 1600ms updates keyframe 2, editing at 900ms inserts keyframe 3
        controller.updateTransformAtPlayhead("c1", 1_600L, NleTransform(xPct = 0.85f, opacity = 0.5f))
        assertEquals(2, project.videoTracks[0].clips[0].transformKeyframes.size)
        controller.updateTransformAtPlayhead("c1", 900L, NleTransform(xPct = 0.60f, rotationDeg = 30f))
        assertEquals(3, project.videoTracks[0].clips[0].transformKeyframes.size)

        // Update curve with custom bezier handles
        controller.updateSegmentCurve("c1", 200L, MotionEasingPreset.CUSTOM, 0.15f, 0.85f, 0.25f, 1.0f)
        val firstKf = project.videoTracks[0].clips[0].transformKeyframes.first()
        assertEquals(MotionEasingPreset.CUSTOM, firstKf.easing)
        assertEquals(0.15f, firstKf.bezierX1, 1e-4f)
        assertEquals(0.85f, firstKf.bezierY1, 1e-4f)

        // Navigation helpers
        val c = project.videoTracks[0].clips[0]
        assertEquals(200L, MotionKeyframeEngine.previousKeyframeTimelineMs(c, 900L))
        assertEquals(1_600L, MotionKeyframeEngine.nextKeyframeTimelineMs(c, 900L))
        assertNull(MotionKeyframeEngine.previousKeyframeTimelineMs(c, 200L))

        // Toggle off keyframe at 900ms
        controller.toggleKeyframeAtPlayhead("c1", 900L)
        assertEquals(2, project.videoTracks[0].clips[0].transformKeyframes.size)

        // Clear all holds evaluated transform at playhead
        controller.clearClipKeyframes("c1", 1_600L)
        assertTrue(project.videoTracks[0].clips[0].transformKeyframes.isEmpty())
        assertEquals(0.85f, project.videoTracks[0].clips[0].transform.xPct, 1e-4f)
    }

    @Test
    fun splitAndTrimRebaseKeyframesContinuously() {
        val animatedClip = NleVisualClip(
            id = "split_anim",
            kind = VisualClipKind.DRAWING_STICKER,
            timelineStartMs = 0L,
            durationMs = 2_000L,
            transformKeyframes = listOf(
                NleTransformKeyframe(0L, NleTransform(xPct = 0.2f), MotionEasingPreset.LINEAR),
                NleTransformKeyframe(2_000L, NleTransform(xPct = 0.8f), MotionEasingPreset.LINEAR)
            )
        )
        val project = AnimationProject(
            id = "split_proj",
            schemaVersion = 3,
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(NleVideoTrack(id = "v1", name = "V1", zOrder = 0, clips = listOf(animatedClip)))
        )

        val (splitProj, secondId) = NleTimelineEngine.splitClipAt(project, "split_anim", 1_000L)
        assertNotNull(secondId)
        val clips = splitProj.videoTracks[0].clips
        assertEquals(2, clips.size)
        val left = clips[0]
        val right = clips[1]

        // Boundary transform at 1000ms (xPct = 0.5f) is continuous across split
        assertEquals(0.5f, MotionKeyframeEngine.evaluateTransformAt(left, 1_000L).xPct, 1e-4f)
        assertEquals(0.5f, MotionKeyframeEngine.evaluateTransformAt(right, 1_000L).xPct, 1e-4f)
        assertEquals(0.8f, MotionKeyframeEngine.evaluateTransformAt(right, 2_000L).xPct, 1e-4f)

        // TrimIn by +500ms drops past start / rebases remaining keyframe from 2000 -> 1500ms
        val trimmedIn = NleTimelineEngine.trimClipIn(project, "split_anim", 500L)
        val trimClip = trimmedIn.videoTracks[0].clips[0]
        assertEquals(500L, trimClip.timelineStartMs)
        assertEquals(1_500L, trimClip.durationMs)
        assertEquals(1, trimClip.transformKeyframes.size)
        assertEquals(1_500L, trimClip.transformKeyframes[0].timeOffsetMs)
    }

    @Test
    fun preDay4SchemaV3JsonLoadsUnchangedAndDay4KeyframesRoundTrip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storage = ProjectStorage(app)

        // Realistic pre-Day-4 Schema v3 JSON (no "transformKeyframes" key anywhere)
        val preDay4Json = JSONObject().apply {
            put("id", "pre_day4_v3")
            put("name", "UI-2B Project")
            put("schemaVersion", 3)
            put("projectType", "VIDEO")
            put("width", 1920)
            put("height", 1080)
            put("fps", 24)
            put("totalFrames", 48)
            put("videoTracks", JSONArray().put(
                JSONObject().apply {
                    put("id", "track_v1")
                    put("name", "V1")
                    put("zOrder", 0)
                    put("isVisible", true)
                    put("isLocked", false)
                    put("opacity", 1.0)
                    put("clips", JSONArray().put(
                        JSONObject().apply {
                            put("id", "v1_static")
                            put("kind", "VIDEO")
                            put("title", "shot1.mp4")
                            put("timelineStartMs", 0L)
                            put("durationMs", 2000L)
                            put("sourceStartMs", 0L)
                            put("sourceDurationMs", 2000L)
                            put("speed", 1.0)
                            put("transform", JSONObject().apply {
                                put("xPct", 0.62)
                                put("yPct", 0.38)
                                put("scaleX", 0.9)
                                put("scaleY", 0.9)
                                put("rotationDeg", 12.0)
                                put("opacity", 0.85)
                                put("flipH", true)
                                put("flipV", false)
                            })
                        }
                    ))
                }
            ))
        }

        val loadedLegacy = storage.deserializeProject(preDay4Json)
        val legacyClip = loadedLegacy.videoTracks[0].clips[0]
        assertTrue("Pre-Day-4 v3 clip should default transformKeyframes to empty", legacyClip.transformKeyframes.isEmpty())
        assertEquals(0.62f, legacyClip.transform.xPct, 1e-4f)
        assertEquals(12.0f, legacyClip.transform.rotationDeg, 1e-4f)
        assertTrue(legacyClip.transform.flipH)

        // Now attach Day 4 keyframes with custom Cubic Bezier handles and round-trip via ProjectStorage
        val withKeyframes = MotionKeyframeEngine.upsertKeyframe(
            MotionKeyframeEngine.upsertKeyframe(
                loadedLegacy,
                "v1_static",
                0L,
                NleTransform(xPct = 0.25f, yPct = 0.5f, scaleX = 0.5f, scaleY = 0.5f, opacity = 1.0f),
                MotionEasingPreset.LINEAR
            ),
            "v1_static",
            1_800L,
            NleTransform(xPct = 0.75f, yPct = 0.4f, scaleX = 1.2f, scaleY = 1.2f, rotationDeg = 45f, opacity = 0.6f),
            MotionEasingPreset.CUSTOM
        ).let {
            MotionKeyframeEngine.updateKeyframeCurve(it, "v1_static", 0L, MotionEasingPreset.CUSTOM, 0.22f, 0.95f, 0.33f, 1.15f)
        }

        assertTrue(storage.saveProject(withKeyframes))
        val reloaded = storage.loadProject("pre_day4_v3")
        assertNotNull(reloaded)
        val rk = reloaded!!.videoTracks[0].clips[0].transformKeyframes
        assertEquals(2, rk.size)
        assertEquals(MotionEasingPreset.CUSTOM, rk[0].easing)
        assertEquals(0.22f, rk[0].bezierX1, 1e-4f)
        assertEquals(1.15f, rk[0].bezierY2, 1e-4f)
        assertEquals(0.75f, rk[1].transform.xPct, 1e-4f)
        assertEquals(45f, rk[1].transform.rotationDeg, 1e-4f)
        assertEquals(0.6f, rk[1].transform.opacity, 1e-4f)
    }
}
