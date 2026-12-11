package com.example

import android.app.Application
import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.ui.settings.StudioAppearance
import com.example.frameforge.ui.videoeditor.VideoEditorScreen
import com.example.frameforge.viewmodel.StudioViewModel
import com.example.ui.theme.MyApplicationTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 5A test suite covering adaptive Portrait vs Landscape VideoEditorScreen layout,
 * real-only StudioSettingsSheet controls (immersive fullscreen, keep screen on, UI scale),
 * and StudioAppearance window/preference persistence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase5aAdaptiveShellUnitTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("frameforge_appearance", Context.MODE_PRIVATE).edit().clear().commit()
        StudioAppearance.resetForTests()
    }

    @After
    fun tearDown() {
        app.getSharedPreferences("frameforge_appearance", Context.MODE_PRIVATE).edit().clear().commit()
        StudioAppearance.resetForTests()
    }

    @Test
    fun studioAppearancePersistsScaleImmersiveAndKeepScreenOnWindowFlags() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(1.0f, StudioAppearance.uiScale, 0.001f)
        assertFalse(StudioAppearance.immersiveFullscreen)
        assertFalse(StudioAppearance.keepScreenOn)

        StudioAppearance.setUiScale(activity, 0.82f)
        assertEquals(0.8f, StudioAppearance.uiScale, 0.001f)

        StudioAppearance.setImmersiveFullscreen(activity, true, activity)
        assertTrue(StudioAppearance.immersiveFullscreen)

        StudioAppearance.setKeepScreenOn(activity, true, activity)
        assertTrue(StudioAppearance.keepScreenOn)
        assertTrue(
            (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        )

        StudioAppearance.setKeepScreenOn(activity, false, activity)
        assertFalse(
            (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        )

        StudioAppearance.resetForTests()
        StudioAppearance.load(app)
        assertEquals(0.8f, StudioAppearance.uiScale, 0.001f)
        assertTrue(StudioAppearance.immersiveFullscreen)
        assertFalse(StudioAppearance.keepScreenOn)
    }

    @Config(sdk = [36], qualifiers = "w600dp-h960dp-port")
    @Test
    fun portraitLayoutAdaptsWithBottomDockClipQuickBarAndRealOnlySettings() {
        val vm = StudioViewModel(app)
        val project = AnimationProject(
            name = "Portrait Phase5A",
            projectType = ProjectType.VIDEO,
            canvasWidth = 1080,
            canvasHeight = 1920,
            fps = 24,
            totalFrames = 120,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v1",
                    name = "V1",
                    zOrder = 0,
                    clips = listOf(
                        NleVisualClip(
                            id = "clip_p1",
                            kind = VisualClipKind.VIDEO,
                            title = "CosmosIntro.mp4",
                            timelineStartMs = 0L,
                            durationMs = 2_000L
                        )
                    )
                )
            )
        )
        val storage = ProjectStorage(app)
        storage.saveProject(project)
        vm.loadProject(project.id)

        try {
            composeRule.setContent {
                MyApplicationTheme {
                    VideoEditorScreen(
                        viewModel = vm,
                        onNavigateHome = {}
                    )
                }
            }

            composeRule.onNodeWithTag("video_editor_portrait_layout").assertIsDisplayed()
            composeRule.onNodeWithTag("video_editor_landscape_layout").assertDoesNotExist()
            composeRule.onNodeWithTag("portrait_tool_strip").assertIsDisplayed()
            composeRule.onNodeWithTag("portrait_bottom_dock").assertIsDisplayed()
            composeRule.onNodeWithTag("portrait_drawer_sheet").assertDoesNotExist()

            // Tapping Audio dock button opens and closes the bottom drawer sheet
            composeRule.onNodeWithTag("portrait_dock_audio").performClick()
            composeRule.onNodeWithTag("portrait_drawer_sheet").assertIsDisplayed()
            composeRule.onNodeWithText("Audio & Voiceover").assertIsDisplayed()
            composeRule.onNodeWithTag("portrait_dock_audio").performClick()
            composeRule.onNodeWithTag("portrait_drawer_sheet").assertDoesNotExist()

            // Selecting a clip displays the Portrait quick-action strip and allows opening Inspector
            composeRule.runOnIdle {
                vm.selectNleClip("clip_p1")
            }
            composeRule.onNodeWithTag("portrait_clip_quick_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("portrait_dock_inspect").performClick()
            composeRule.onNodeWithTag("portrait_drawer_sheet").assertIsDisplayed()
            composeRule.onNodeWithText("Transform & Inspector").assertIsDisplayed()

            // Settings sheet exposes only real controls (no placebo backend toggles)
            composeRule.onNodeWithTag("video_settings_btn").performClick()
            composeRule.onNodeWithTag("studio_settings_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("setting_immersive_switch").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("setting_keep_screen_on_switch").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("setting_ui_scale_90").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("setting_open_diagnostics_btn").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("setting_open_logs_btn").performScrollTo().assertIsDisplayed()

            assertTrue(composeRule.onAllNodesWithText("FFamp", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue(composeRule.onAllNodesWithText("OpenGL backend", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue(composeRule.onAllNodesWithText("polygon detail", substring = true).fetchSemanticsNodes().isEmpty())

            composeRule.onNodeWithTag("setting_immersive_switch").performScrollTo().performClick()
            composeRule.onNodeWithTag("setting_keep_screen_on_switch").performScrollTo().performClick()
            composeRule.onNodeWithTag("setting_ui_scale_90").performScrollTo().performClick()

            composeRule.runOnIdle {
                assertTrue(StudioAppearance.immersiveFullscreen)
                assertTrue(StudioAppearance.keepScreenOn)
                assertEquals(0.9f, StudioAppearance.uiScale, 0.001f)
            }
        } finally {
            storage.deleteProject(project.id)
        }
    }

    @Config(sdk = [36], qualifiers = "w960dp-h600dp-land")
    @Test
    fun landscapeLayoutPreserves4ZoneWorkspaceAndMediaDrawer() {
        val vm = StudioViewModel(app)
        vm.createNewProject("Landscape Phase5A", 1920, 1080, 24, projectType = ProjectType.VIDEO)

        composeRule.setContent {
            MyApplicationTheme {
                VideoEditorScreen(
                    viewModel = vm,
                    onNavigateHome = {}
                )
            }
        }

        composeRule.onNodeWithTag("video_editor_landscape_layout").assertIsDisplayed()
        composeRule.onNodeWithTag("video_editor_portrait_layout").assertDoesNotExist()
        composeRule.onNodeWithTag("portrait_bottom_dock").assertDoesNotExist()
        composeRule.onNodeWithText("Media & Clips").assertIsDisplayed()
    }
}
