package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.ToolType
import com.example.frameforge.painting.LayerSandwichCache
import com.example.frameforge.viewmodel.StudioViewModel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compatibility checks for legacy v1/v2 .ffproj projects migrating cleanly into
 * Phase A + UI-3 (PaintingStudioScreen) without losing layers, frames, or strokes.
 * Kept separate from frozen FrameForgeUnitTest.kt per Day 4+ test hygiene rules.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LegacyCompatUnitTest {

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun legacyV1AndV2FfprojMigrateAndOpenWithoutLosingStrokes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storage = ProjectStorage(app)

        // Realistic v1 .ffproj JSON (no schemaVersion, no projectType, no alphaClipped/fillRects, no NLE tracks)
        val v1Stroke1 = JSONObject().apply {
            put("id", "v1_s1")
            put("color", Color.RED)
            put("tool", "PEN")
            put("size", 14.0)
            put("opacity", 1.0)
            put("smoothing", 0.4)
            put("points", JSONArray().apply {
                put(JSONObject().put("x", 120.0).put("y", 160.0).put("p", 0.9))
                put(JSONObject().put("x", 360.0).put("y", 160.0).put("p", 1.0))
            })
        }
        val v1Stroke2 = JSONObject().apply {
            put("id", "v1_s2")
            put("color", Color.BLUE)
            put("tool", "BRUSH")
            put("size", 22.0)
            put("points", JSONArray().apply {
                put(JSONObject().put("x", 200.0).put("y", 280.0))
                put(JSONObject().put("x", 420.0).put("y", 340.0))
            })
        }
        val v1Json = JSONObject().apply {
            put("id", "legacy_v1_draw_proj")
            put("name", "Legacy Sketchbook 2024")
            put("width", 1280)
            put("height", 720)
            put("fps", 12)
            put("totalFrames", 6)
            put("layers", JSONArray().apply {
                put(JSONObject().put("id", "l_bg").put("name", "Background Ink").put("isVisible", true).put("opacity", 1.0))
                put(JSONObject().put("id", "l_fg").put("name", "Character Line").put("isVisible", true).put("opacity", 0.95))
            })
            put("cels", JSONArray().apply {
                put(JSONObject().put("id", "c1").put("frameIndex", 0).put("layerId", "l_bg").put("strokes", JSONArray().put(v1Stroke1)))
                put(JSONObject().put("id", "c2").put("frameIndex", 2).put("layerId", "l_fg").put("strokes", JSONArray().put(v1Stroke2)))
            })
        }

        val deserializedV1 = storage.deserializeProject(v1Json)
        assertEquals(1, deserializedV1.schemaVersion)
        assertEquals(ProjectType.DRAW, deserializedV1.projectType)
        assertEquals(2, deserializedV1.layers.size)
        assertEquals(2, deserializedV1.cels.size)
        assertEquals(1, deserializedV1.cels[0].strokes.size)
        assertEquals(ToolType.PEN, deserializedV1.cels[0].strokes[0].toolType)
        assertFalse(deserializedV1.cels[0].strokes[0].isAlphaClipped)
        assertTrue(deserializedV1.cels[0].strokes[0].fillRects.isEmpty())

        // Save to disk & load via StudioViewModel.loadProject (exact path PaintingStudioScreen receives)
        assertTrue(storage.saveProject(deserializedV1))
        val vm = StudioViewModel(app)
        vm.loadProject("legacy_v1_draw_proj")

        val loaded = vm.project.value
        assertEquals("Legacy Sketchbook 2024", loaded.name)
        assertEquals(ProjectType.DRAW, loaded.projectType)
        assertEquals("l_bg", vm.activeLayerId.value)
        assertEquals(2, loaded.cels.sumOf { it.strokes.size })

        // Verify SandwichCache + DrawingEngine both render migrated v1 strokes cleanly
        val sandwich = LayerSandwichCache(maxCacheLongEdge = 1280)
        val bmpSandwich = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val bmpExport = DrawingEngine.compositeFrame(
            width = 1280,
            height = 720,
            frameIndex = 0,
            layers = loaded.layers,
            cels = loaded.cels,
            backgroundColor = loaded.resolvedBackgroundColorInt()
        )
        try {
            val c = Canvas(bmpSandwich)
            c.scale(0.5f, 0.5f)
            sandwich.drawCompositedLayers(
                targetCanvas = c,
                project = loaded,
                currentFrame = 0,
                activeLayerId = vm.activeLayerId.value,
                liveStrokes = emptyList(),
                backgroundFillArgb = loaded.resolvedBackgroundColorInt()
            )
            // Stroke at (240, 160) in doc space -> (120, 80) in 0.5x canvas -> RED
            assertEquals(Color.RED, bmpExport.getPixel(240, 160))
            assertEquals(Color.RED, bmpSandwich.getPixel(120, 80))
        } finally {
            sandwich.release()
            bmpSandwich.recycle()
            bmpExport.recycle()
            storage.deleteProject("legacy_v1_draw_proj")
        }

        // Legacy v2 .ffproj round-trip preserves strokes and defaults cleanly
        val v2Json = JSONObject(v1Json.toString()).apply {
            put("id", "legacy_v2_draw_proj")
            put("schemaVersion", 2)
            put("projectType", "DRAW")
        }
        val restoredV2 = storage.deserializeProject(v2Json)
        assertEquals(2, restoredV2.schemaVersion)
        assertEquals(ProjectType.DRAW, restoredV2.projectType)
        assertEquals(2, restoredV2.cels.sumOf { it.strokes.size })
        assertEquals(2, restoredV2.cels[1].frameIndex)
        assertEquals(2, restoredV2.cels[1].strokes.first().points.size)
    }
}
