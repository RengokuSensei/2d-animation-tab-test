package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.media.ExportRouter
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleTextPreset
import com.example.frameforge.model.NleTextStyle
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.text.FontLibrary
import com.example.frameforge.text.NleTextController
import com.example.frameforge.text.TextRenderer
import com.example.frameforge.ui.videoeditor.TextDrawerContent
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1280dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase5c1TextAndFontLibraryUnitTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun textController_addsPresets_updatesStyle_andSupportsUndo() {
        val initial = AnimationProject(
            id = "p5c1_ctrl",
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(NleVideoTrack(id = "v1", name = "V1", zOrder = 0))
        )
        var current = initial
        var selected: String? = null
        val history = ArrayDeque<AnimationProject>()
        val controller = NleTextController(
            getProject = { current },
            setProject = { current = it },
            pushHistory = { history.addLast(current) },
            showStatus = {},
            onSelectClip = { selected = it }
        )

        controller.addTextClip(NleTextPreset.LOWER_THIRD_BAR, timelineMs = 1_000L, durationMs = 3_000L)
        assertNotNull(selected)
        assertEquals(2, current.resolvedVideoTracks().size)
        val addedClip = current.resolvedVideoTracks()[1].clips.single()
        assertEquals(VisualClipKind.TEXT, addedClip.kind)
        assertEquals(NleTextPreset.LOWER_THIRD_BAR, addedClip.textStyle?.preset)
        assertTrue(ExportRouter.shouldUseMedia3VideoExport(current, useMedia3Export = true))

        controller.updateTextStyle(addedClip.id, recordHistory = true) {
            it.copy(text = "Dr. Vikram Sarabhai", subtitle = "ISRO Founder")
        }
        val edited = current.resolvedVideoTracks()[1].clips.single()
        assertEquals("Dr. Vikram Sarabhai", edited.title)
        assertEquals("ISRO Founder", edited.textStyle?.subtitle)

        // Undo reverts style edit
        current = history.removeLast()
        assertEquals("Speaker Name", current.resolvedVideoTracks()[1].clips.single().textStyle?.text)
    }

    @Test
    fun projectStorage_roundTripsTextStyle() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val storage = ProjectStorage(context)
        val style = NleTextStyle(
            text = "Cosmic Dawn",
            subtitle = "T + 400M Years",
            preset = NleTextPreset.LOWER_THIRD_PILL,
            fontId = "serif_bold",
            fontSizeSp = 38f,
            textColorHex = 0xFFFFD166,
            bgColorHex = 0xCC11131A,
            accentColorHex = 0xFF6C7BFF,
            strokeWidthPx = 2f,
            shadowEnabled = false,
            align = 0,
            cornerRadiusDp = 16f
        )
        val proj = AnimationProject(
            id = "p5c1_storage",
            schemaVersion = 3,
            projectType = ProjectType.VIDEO,
            videoTracks = listOf(
                NleVideoTrack(
                    id = "v2",
                    name = "V2",
                    zOrder = 1,
                    clips = listOf(
                        NleVisualClip(
                            id = "txt_1",
                            kind = VisualClipKind.TEXT,
                            title = "Cosmic Dawn",
                            timelineStartMs = 500L,
                            durationMs = 2_500L,
                            textStyle = style
                        )
                    )
                )
            )
        )
        storage.saveProject(proj)
        val loaded = storage.loadProject("p5c1_storage")
        assertNotNull(loaded)
        val loadedClip = loaded!!.resolvedVideoTracks().single().clips.single()
        assertEquals(VisualClipKind.TEXT, loadedClip.kind)
        assertEquals(style, loadedClip.textStyle)
    }

    @Test
    fun fontLibrary_and_textRenderer_produceNonEmptyBitmaps() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val fonts = FontLibrary.listFonts(context)
        assertTrue(fonts.size >= 6)
        assertNotNull(FontLibrary.resolveTypeface(context, "sans_bold"))

        val lowerThirdBmp = TextRenderer.renderTextBitmap(
            context = context,
            textStyle = NleTextController.defaultStyleForPreset(NleTextPreset.LOWER_THIRD_BAR),
            maxWidthPx = 1080
        )
        assertTrue(lowerThirdBmp.width > 100 && lowerThirdBmp.height > 40)

        val outlineBmp = TextRenderer.renderTextBitmap(
            context = context,
            textStyle = NleTextController.defaultStyleForPreset(NleTextPreset.MINIMAL_OUTLINE),
            maxWidthPx = 1080
        )
        assertTrue(outlineBmp.width > 100 && outlineBmp.height > 40)
    }

    @Test
    fun textDrawerContent_addsPresetAndUpdatesHeadline() {
        var addedPreset: NleTextPreset? = null
        val activeClipState = androidx.compose.runtime.mutableStateOf<NleVisualClip?>(
            NleVisualClip(
                id = "txt_ui",
                kind = VisualClipKind.TEXT,
                title = "Main Title",
                textStyle = NleTextController.defaultStyleForPreset(NleTextPreset.TITLE_CENTER)
            )
        )

        composeRule.setContent {
            MyApplicationTheme {
                androidx.compose.foundation.layout.Column {
                    TextDrawerContent(
                        selectedClip = activeClipState.value,
                        onAddTextPreset = { addedPreset = it },
                        onUpdateTextStyle = { _, _, updater ->
                            val cur = activeClipState.value?.textStyle ?: NleTextStyle()
                            activeClipState.value = activeClipState.value?.copy(textStyle = updater(cur))
                        },
                        onImportCustomFont = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("add_text_preset_lower_third_bar").assertIsDisplayed().performClick()
        assertEquals(NleTextPreset.LOWER_THIRD_BAR, addedPreset)

        composeRule.onNodeWithTag("text_headline_input").performTextReplacement("JWST Deep Field")
        composeRule.waitForIdle()
        assertEquals("JWST Deep Field", activeClipState.value?.textStyle?.text)
    }
}
