package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.StaticOverlaySettings
import androidx.test.core.app.ApplicationProvider
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.media.MultiTrackPreviewController
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleClipTransition
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleTransitionKind
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.motion.ForwardedOverlaySettings
import com.example.frameforge.motion.TransitionEngine
import com.example.frameforge.ui.videoeditor.TransitionPickerSheet
import com.example.frameforge.ui.videoeditor.VideoLeftTool
import com.example.frameforge.ui.videoeditor.VideoTimelinePanel
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1280dp")
@androidx.annotation.OptIn(UnstableApi::class)
class Phase5bTransitionsGroupPoolUnitTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun forwardedOverlaySettings_preservesAllSixJavaDefaultGetters() {
        val base = StaticOverlaySettings.Builder()
            .setAlphaScale(0.6f)
            .setOverlayFrameAnchor(0.15f, -0.25f)
            .setBackgroundFrameAnchor(0.5f, -0.4f)
            .setScale(0.4f, 0.7f)
            .setRotationDegrees(24f)
            .setHdrLuminanceMultiplier(1.5f)
            .build()

        val wrapped = ForwardedOverlaySettings(base)
        assertEquals(0.6f, wrapped.alphaScale, 0.0001f)
        assertEquals(0.4f, wrapped.scale.first, 0.0001f)
        assertEquals(0.7f, wrapped.scale.second, 0.0001f)
        assertEquals(0.5f, wrapped.backgroundFrameAnchor.first, 0.0001f)
        assertEquals(-0.4f, wrapped.backgroundFrameAnchor.second, 0.0001f)
        assertEquals(0.15f, wrapped.overlayFrameAnchor.first, 0.0001f)
        assertEquals(-0.25f, wrapped.overlayFrameAnchor.second, 0.0001f)
        assertEquals(24f, wrapped.rotationDegrees, 0.0001f)
        assertEquals(1.5f, wrapped.hdrLuminanceMultiplier, 0.0001f)

        val attenuated = ForwardedOverlaySettings(base, alphaMultiplier = 0.5f, rotationOffsetDeg = 6f)
        assertEquals(0.3f, attenuated.alphaScale, 0.0001f)
        assertEquals(30f, attenuated.rotationDegrees, 0.0001f)
    }

    @Test
    fun nleTimelineEngine_supports30PlusTracks_mergeAndGroupRoundTrip() {
        val baseTracks = (0 until 32).map { idx ->
            NleVideoTrack(
                id = "v_$idx",
                name = "V${idx + 1}",
                zOrder = idx,
                clips = listOf(
                    NleVisualClip(
                        id = "c_$idx",
                        kind = VisualClipKind.VIDEO,
                        title = "Shot $idx",
                        timelineStartMs = idx * 100L,
                        durationMs = 2_000L,
                        sourceUri = "/tmp/clip_$idx.mp4"
                    )
                )
            )
        }
        val project32 = AnimationProject(
            id = "p_32",
            projectType = ProjectType.VIDEO,
            videoTracks = baseTracks
        )
        assertEquals(36, NleTimelineEngine.MAX_VIDEO_TRACKS)
        assertEquals(32, project32.resolvedVideoTracks().size)

        // Overlapping merge V2 -> V1 creates a lossless compound GROUP
        val merged = NleTimelineEngine.mergeTrackDown(project32, "v_1")
        assertEquals(31, merged.resolvedVideoTracks().size)
        val mergedClip = merged.resolvedVideoTracks().first().clips.single()
        assertEquals(VisualClipKind.GROUP, mergedClip.kind)
        assertEquals(2, mergedClip.groupedTracks.size)

        // Ungroup restores both tracks cleanly
        val ungrouped = NleTimelineEngine.ungroupClip(merged, mergedClip.id)
        assertEquals(32, ungrouped.resolvedVideoTracks().size)

        // Staggered merge flattens cleanly onto lower track without creating GROUP
        val staggeredProj = AnimationProject(
            id = "p_staggered",
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "t1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(NleVisualClip(id = "a", timelineStartMs = 0L, durationMs = 1_500L, sourceUri = "/a.mp4"))
                ),
                NleVideoTrack(
                    id = "t2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(NleVisualClip(id = "b", timelineStartMs = 1_500L, durationMs = 1_500L, sourceUri = "/b.mp4"))
                )
            )
        )
        val mergedStaggered = NleTimelineEngine.mergeTrackDown(staggeredProj, "t2")
        assertEquals(1, mergedStaggered.resolvedVideoTracks().size)
        assertEquals(2, mergedStaggered.resolvedVideoTracks().first().clips.size)
        assertEquals(VisualClipKind.VIDEO, mergedStaggered.resolvedVideoTracks().first().clips.first().kind)
    }

    @Test
    fun groupTracksAndUngroup_preservesMovedTimelineOffset_andVirtualExpansion() {
        val p = AnimationProject(
            id = "grp_offset",
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(NleVisualClip(id = "c1", timelineStartMs = 1_000L, durationMs = 2_000L, sourceUri = "/v1.mp4"))
                ),
                NleVideoTrack(
                    id = "v2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(NleVisualClip(id = "c2", timelineStartMs = 1_500L, durationMs = 1_000L, sourceUri = "/v2.mp4"))
                )
            )
        )
        val grouped = NleTimelineEngine.groupTracksToSingleTrack(p)
        val grpClip = grouped.resolvedVideoTracks().single().clips.single()
        assertEquals(VisualClipKind.GROUP, grpClip.kind)
        assertEquals(1_000L, grpClip.timelineStartMs)
        assertEquals(2_000L, grpClip.durationMs)

        // Move group 2s forward -> virtual expansion and ungroup reflect 3_000ms start
        val (moved, _) = NleTimelineEngine.moveClip(grouped, grpClip.id, targetTrackId = null, requestedStartMs = 3_000L, magneticSnap = false, playheadMs = 0L)
        val expanded = NleTimelineEngine.expandGroupedTracksForRendering(moved.resolvedVideoTracks())
        assertEquals(2, expanded.size)
        assertEquals(3_000L, expanded[0].clips.single().timelineStartMs)
        assertEquals(3_500L, expanded[1].clips.single().timelineStartMs)

        val ungrouped = NleTimelineEngine.ungroupClip(moved, grpClip.id)
        assertEquals(2, ungrouped.resolvedVideoTracks().size)
        assertEquals(3_000L, ungrouped.resolvedVideoTracks()[0].clips.single().timelineStartMs)
        assertEquals(3_500L, ungrouped.resolvedVideoTracks()[1].clips.single().timelineStartMs)
    }

    @Test
    fun projectStorage_roundTripsTransitionsAndGroupTracks() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val storage = ProjectStorage(context)
        val proj = AnimationProject(
            id = "p5b_storage_test",
            schemaVersion = 4,
            projectType = ProjectType.VIDEO,
            name = "Phase 5B RoundTrip",
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "clip_a",
                            kind = VisualClipKind.VIDEO,
                            title = "Intro",
                            timelineStartMs = 0L,
                            durationMs = 2_000L,
                            sourceUri = "/tmp/a.mp4"
                        ),
                        NleVisualClip(
                            id = "clip_grp",
                            kind = VisualClipKind.GROUP,
                            title = "Combo",
                            timelineStartMs = 2_000L,
                            durationMs = 1_500L,
                            inTransition = NleClipTransition(NleTransitionKind.CLOCK_WIPE, 600L),
                            groupedTracks = listOf(
                                NleVideoTrack(
                                    id = "sub1",
                                    name = "Sub1",
                                    zOrder = 0,
                                    clips = listOf(
                                        NleVisualClip(
                                            id = "subclip1",
                                            kind = VisualClipKind.VIDEO,
                                            title = "Sub",
                                            timelineStartMs = 0L,
                                            durationMs = 1_500L,
                                            sourceUri = "/tmp/b.mp4"
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            ),
            audioTracks = listOf(
                NleAudioTrack(
                    id = "a1",
                    name = "A1",
                    clips = listOf(
                        NleAudioClip(id = "ac1", audioUri = "/tmp/1.wav", timelineStartMs = 0L, durationMs = 1_000L, fadeOutMs = 250L),
                        NleAudioClip(
                            id = "ac2",
                            audioUri = "/tmp/2.wav",
                            timelineStartMs = 1_000L,
                            durationMs = 1_000L,
                            fadeInMs = 250L,
                            inTransition = NleClipTransition(NleTransitionKind.CONSTANT_POWER, 500L)
                        )
                    )
                )
            )
        )

        storage.saveProject(proj)
        val loaded = storage.loadProject("p5b_storage_test")
        assertNotNull(loaded)
        val loadedTracks = loaded!!.resolvedVideoTracks()
        val loadedGrp = loadedTracks.single().clips[1]
        assertEquals(VisualClipKind.GROUP, loadedGrp.kind)
        assertEquals(NleTransitionKind.CLOCK_WIPE, loadedGrp.inTransition?.kind)
        assertEquals(600L, loadedGrp.inTransition?.durationMs)
        assertEquals(1, loadedGrp.groupedTracks.size)
        assertEquals("subclip1", loadedGrp.groupedTracks.single().clips.single().id)

        val loadedAudio = loaded.resolvedAudioTracks().single().clips[1]
        assertEquals(NleTransitionKind.CONSTANT_POWER, loadedAudio.inTransition?.kind)
        assertEquals(500L, loadedAudio.inTransition?.durationMs)
    }

    @Test
    fun transitionEngine_evaluatesVisualAndAudioCutWindowsAccurately() {
        val c1 = NleVisualClip(id = "c1", timelineStartMs = 0L, durationMs = 2_000L, sourceUri = "/1.mp4")
        val c2 = NleVisualClip(
            id = "c2",
            timelineStartMs = 2_000L,
            durationMs = 2_000L,
            sourceUri = "/2.mp4",
            inTransition = NleClipTransition(NleTransitionKind.WIPE_LEFT, 800L)
        )
        val vTrack = NleVideoTrack(id = "v1", clips = listOf(c1, c2))

        assertNull(TransitionEngine.evaluateTrackCutTransition(vTrack, 1_500L))
        val atStart = TransitionEngine.evaluateTrackCutTransition(vTrack, 1_600L)!!
        assertEquals(0f, atStart.progress, 0.001f)
        val atCut = TransitionEngine.evaluateTrackCutTransition(vTrack, 2_000L)!!
        assertEquals(0.5f, atCut.progress, 0.001f)
        val atEnd = TransitionEngine.evaluateTrackCutTransition(vTrack, 2_400L)!!
        assertEquals(1.0f, atEnd.progress, 0.001f)
        assertNull(TransitionEngine.evaluateTrackCutTransition(vTrack, 2_500L))

        val a1 = NleAudioClip(id = "a1", audioUri = "/1.wav", timelineStartMs = 0L, durationMs = 2_000L)
        val a2 = NleAudioClip(
            id = "a2",
            audioUri = "/2.wav",
            timelineStartMs = 2_000L,
            durationMs = 2_000L,
            inTransition = NleClipTransition(NleTransitionKind.CONSTANT_POWER, 800L)
        )
        val aTrack = NleAudioTrack(id = "a1", clips = listOf(a1, a2))
        val midIn = TransitionEngine.computeAudioCutGainMultiplier(aTrack, a2, 2_200L)
        assertEquals(sin(0.5 * (PI / 2.0)).toFloat(), midIn, 0.001f)
    }

    @Test
    fun previewController_decoderCapAllowsUpToSixConcurrentDecoders() {
        val c6 = MultiTrackPreviewController(maxDecodersOverride = 6)
        assertEquals(6, c6.resolvedDecoderCap())
        val cClamped = MultiTrackPreviewController(maxDecodersOverride = 12)
        assertEquals(6, cClamped.resolvedDecoderCap())
    }

    @Test
    fun timelineCutTransitionBadge_and_transitionPickerSheet_applyTransition() {
        var appliedTransition: NleClipTransition? = null
        val proj = AnimationProject(
            id = "ui_tr",
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(id = "c1", title = "A", timelineStartMs = 0L, durationMs = 2_000L, sourceUri = "/a.mp4"),
                        NleVisualClip(id = "c2", title = "B", timelineStartMs = 2_000L, durationMs = 2_000L, sourceUri = "/b.mp4")
                    )
                )
            )
        )

        composeRule.setContent {
            val openClipId = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
            MyApplicationTheme(darkTheme = true) {
                VideoTimelinePanel(
                    project = proj,
                    timelineMs = 0L,
                    selectedClipId = "c2",
                    activeTool = VideoLeftTool.SELECT,
                    magneticSnap = true,
                    timelineZoom = 1f,
                    onTimelineZoomChange = {},
                    onToggleMagneticSnap = {},
                    onSeekMs = {},
                    onSelectClip = {},
                    onAddTrack = {},
                    onToggleTrackVisible = {},
                    onToggleTrackLock = {},
                    onDeleteEmptyTrack = {},
                    onSplitClipAt = { _, _ -> },
                    onBeginTimelineEdit = {},
                    onTrimIn = { _, _ -> },
                    onTrimOut = { _, _ -> },
                    onMoveClip = { _, _, _, _ -> null },
                    onOpenVisualTransitionPicker = { openClipId.value = it }
                )
                openClipId.value?.let {
                    TransitionPickerSheet(
                        clipTitle = "B",
                        isAudioCut = false,
                        currentTransition = null,
                        onApply = { appliedTransition = it },
                        onDismiss = { openClipId.value = null }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("cut_transition_c2").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transition_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("transition_dur_1000").performClick()
        composeRule.onNodeWithTag("transition_kind_wipe_left").performScrollTo().performClick()
        composeRule.onNodeWithTag("transition_apply_btn").performClick()
        composeRule.waitForIdle()

        assertEquals(NleTransitionKind.WIPE_LEFT, appliedTransition?.kind)
        assertEquals(1_000L, appliedTransition?.durationMs)
    }

    @Test
    fun mergeTrackDown_thenUndo_preservesAllTracksClipsAndTransitions() {
        val initial = AnimationProject(
            id = "merge_undo_test",
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "c1",
                            kind = VisualClipKind.VIDEO,
                            title = "Base",
                            timelineStartMs = 0L,
                            durationMs = 2_000L,
                            sourceUri = "/tmp/base.mp4"
                        )
                    )
                ),
                NleVideoTrack(
                    id = "v2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(
                        NleVisualClip(
                            id = "c2",
                            kind = VisualClipKind.VIDEO,
                            title = "Overlay",
                            timelineStartMs = 500L,
                            durationMs = 1_200L,
                            sourceUri = "/tmp/overlay.mp4",
                            inTransition = NleClipTransition(NleTransitionKind.CROSS_DISSOLVE, 350L)
                        )
                    )
                ),
                NleVideoTrack(
                    id = "v3",
                    name = "V3",
                    zOrder = 2,
                    clips = listOf(
                        NleVisualClip(
                            id = "c3",
                            kind = VisualClipKind.VIDEO,
                            title = "Staggered",
                            timelineStartMs = 2_000L,
                            durationMs = 1_000L,
                            sourceUri = "/tmp/stagger.mp4",
                            inTransition = NleClipTransition(NleTransitionKind.WIPE_LEFT, 400L)
                        )
                    )
                )
            )
        )

        var current = initial
        val history = ArrayDeque<AnimationProject>()
        val controller = com.example.frameforge.motion.NleTransitionAndGroupController(
            getProject = { current },
            setProject = { current = it },
            pushHistory = { history.addLast(current) },
            showStatus = {},
            onSelectClip = {}
        )

        // 1. Overlapping Merge ↓ (V2 -> V1) creates GROUP
        controller.mergeTrackDown("v2")
        assertEquals(2, current.resolvedVideoTracks().size)
        assertEquals(VisualClipKind.GROUP, current.resolvedVideoTracks().first().clips.single().kind)
        assertEquals(1, history.size)

        // 2. Undo restores all 3 tracks and exact clips/transitions
        current = history.removeLast()
        assertEquals(initial, current)
        assertEquals(3, current.resolvedVideoTracks().size)
        assertEquals("c2", current.resolvedVideoTracks()[1].clips.single().id)
        assertEquals(NleTransitionKind.CROSS_DISSOLVE, current.resolvedVideoTracks()[1].clips.single().inTransition?.kind)

        // 3. Staggered Merge ↓ (V3 -> V2) flattens onto V2 cleanly, then Undo restores V3
        controller.mergeTrackDown("v3")
        assertEquals(2, current.resolvedVideoTracks().size)
        assertEquals(listOf("c2", "c3"), current.resolvedVideoTracks()[1].clips.map { it.id })

        current = history.removeLast()
        assertEquals(initial, current)
        assertEquals(3, current.resolvedVideoTracks().size)
        assertEquals(NleTransitionKind.WIPE_LEFT, current.resolvedVideoTracks()[2].clips.single().inTransition?.kind)
    }

    @Test
    fun multiTrackPreviewController_flushDecodersForExport_preservesTextureAndClearsClock() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val controller = MultiTrackPreviewController(maxDecodersOverride = 2)
        val tv = android.view.TextureView(context)
        controller.attachTextureView("v1", tv)
        controller.flushDecodersForExport()
        assertNull(controller.masterClockPositionMs.value)
        assertEquals(0, controller.playersAllocatedCount)
        controller.releaseAll()
    }
}
