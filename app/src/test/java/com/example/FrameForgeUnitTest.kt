package com.example

import android.graphics.Bitmap
import androidx.compose.ui.graphics.toArgb
import com.example.frameforge.ai.AiMotionAssistant
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.engine.InverseKinematics
import com.example.frameforge.engine.ProceduralMotion
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.BlendModeType
import com.example.frameforge.model.BonePose
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.SkeletonRig
import com.example.frameforge.model.StrokePoint
import com.example.frameforge.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrameForgeUnitTest {

    @Test
    fun testDefaultSkeletonHierarchy() {
        val rig = SkeletonRig.createDefaultBiped()
        assertTrue("Rig should contain bones", rig.bones.isNotEmpty())
        assertEquals("Root bone should be bone_hips", "bone_hips", rig.rootBoneId)

        val transforms = rig.computeWorldTransforms(null)
        assertTrue("Should calculate world transforms for all bones", transforms.size == rig.bones.size)
        assertNotNull(transforms["bone_head"])
        assertNotNull(transforms["bone_arm_r_low"])
    }

    @Test
    fun testProceduralWalkCycleGeneration() {
        val keyframes = ProceduralMotion.generateKeyframes(
            motionType = ProceduralMotion.MotionType.WALK,
            totalFrames = 16
        )
        assertEquals(16, keyframes.size)
        keyframes.forEach { kf ->
            assertTrue(kf.pose.boneAnglesDeg.containsKey("bone_leg_l_up"))
            assertTrue(kf.pose.boneAnglesDeg.containsKey("bone_arm_l_up"))
            assertFalse(kf.pose.rootY.isNaN())
        }
    }

    @Test
    fun testProceduralWaveGestureGeneration() {
        val keyframes = ProceduralMotion.generateKeyframes(
            motionType = ProceduralMotion.MotionType.WAVE,
            totalFrames = 12
        )
        assertEquals(12, keyframes.size)
        val firstArm = keyframes[0].pose.boneAnglesDeg["bone_arm_r_low"] ?: 0f
        val midArm = keyframes[6].pose.boneAnglesDeg["bone_arm_r_low"] ?: 0f
        assertTrue("Right arm should animate in wave gesture", firstArm != midArm)
    }

    @Test
    fun testTwoBoneInverseKinematics() {
        val rig = SkeletonRig.createDefaultBiped()
        val initialPose = BonePose()
        val updatedPose = InverseKinematics.solveTwoBoneIK(
            rig = rig,
            currentPose = initialPose,
            upperBoneId = "bone_arm_r_up",
            lowerBoneId = "bone_arm_r_low",
            targetX = 640f + 80f,
            targetY = 320f + 60f
        )

        val upperAngle = updatedPose.boneAnglesDeg["bone_arm_r_up"]
        val lowerAngle = updatedPose.boneAnglesDeg["bone_arm_r_low"]
        assertNotNull(upperAngle)
        assertNotNull(lowerAngle)
        assertFalse(upperAngle!!.isNaN())
        assertFalse(lowerAngle!!.isNaN())
    }

    @Test
    fun testAiTextToMotionPrompt() {
        val walkResult = AiMotionAssistant.generateMotionFromPrompt("make the character walk quickly", 16)
        assertEquals(16, walkResult.totalFrames)
        assertEquals(16, walkResult.keyframes.size)

        val waveResult = AiMotionAssistant.generateMotionFromPrompt("wave at camera", 14)
        assertEquals(14, waveResult.keyframes.size)
    }

    @Test
    fun testInBetweenBoneKeyframes() {
        val poseA = BonePose(boneAnglesDeg = mapOf("bone_head" to 0f))
        val poseB = BonePose(boneAnglesDeg = mapOf("bone_head" to 30f))

        val inBetweens = AiMotionAssistant.generateInBetweenBoneKeyframes(
            startFrame = 0,
            startPose = poseA,
            endFrame = 4,
            endPose = poseB
        )

        assertEquals("Should create 3 in-between frames between 0 and 4", 3, inBetweens.size)
        val middleHead = inBetweens[1].pose.boneAnglesDeg["bone_head"] ?: 0f
        assertTrue("Interpolated angle should be between 0 and 30", middleHead in 5f..25f)
    }

    @Test
    fun testStrokeSmoothing() {
        val raw = listOf(
            StrokePoint(0f, 0f),
            StrokePoint(10f, 20f),
            StrokePoint(20f, 15f),
            StrokePoint(30f, 35f)
        )
        val smoothed = DrawingEngine.smoothPoints(raw, 0.5f)
        assertEquals(raw.size, smoothed.size)
        assertEquals(raw[0].x, smoothed[0].x, 0.001f)
    }

    @Test
    fun testNodeGraphInitialization() {
        val graph = com.example.frameforge.model.AnimationNodeGraph()
        assertTrue("Node graph should contain default nodes", graph.nodes.isNotEmpty())
        assertTrue("Node graph should contain default connections", graph.connections.isNotEmpty())
        val hasLayerNode = graph.nodes.any { it.nodeType == com.example.frameforge.model.AnimationNodeType.LAYER_SOURCE }
        val hasAiNode = graph.nodes.any { it.nodeType == com.example.frameforge.model.AnimationNodeType.AI_MOTION }
        val hasOutputNode = graph.nodes.any { it.nodeType == com.example.frameforge.model.AnimationNodeType.COMPOSITE_OUTPUT }
        assertTrue(hasLayerNode && hasAiNode && hasOutputNode)
    }

    @Test
    fun testBlendModesAndCurves() {
        val blendModes = com.example.frameforge.model.BlendModeType.values()
        assertTrue(blendModes.contains(com.example.frameforge.model.BlendModeType.MULTIPLY))
        assertTrue(blendModes.contains(com.example.frameforge.model.BlendModeType.SCREEN))
        assertTrue(blendModes.contains(com.example.frameforge.model.BlendModeType.OVERLAY))

        val curves = com.example.frameforge.model.PressureCurve.values()
        assertTrue(curves.contains(com.example.frameforge.model.PressureCurve.LINEAR))
        assertTrue(curves.contains(com.example.frameforge.model.PressureCurve.SOFT))
        assertTrue(curves.contains(com.example.frameforge.model.PressureCurve.HARD))
        assertTrue(curves.contains(com.example.frameforge.model.PressureCurve.EXPONENTIAL))
    }

    @Test
    fun testProcreateBrushStudioPresets() {
        val brushes = com.example.frameforge.model.BrushDefinition.defaultBrushes()
        assertTrue("Should provide rich brush library", brushes.size >= 12)
        val hasSketching = brushes.any { it.category == com.example.frameforge.model.BrushCategory.SKETCHING }
        val hasInking = brushes.any { it.category == com.example.frameforge.model.BrushCategory.INKING }
        val hasPainting = brushes.any { it.category == com.example.frameforge.model.BrushCategory.PAINTING }
        val hasAirbrushing = brushes.any { it.category == com.example.frameforge.model.BrushCategory.AIRBRUSHING }
        assertTrue(hasSketching && hasInking && hasPainting && hasAirbrushing)
    }

    @Test
    fun testCanvasResolutionPresetsUpTo4K() {
        val presets = com.example.frameforge.model.CanvasResolutionPreset.values()
        val uhd4k = presets.find { it == com.example.frameforge.model.CanvasResolutionPreset.UHD_4K }
        assertNotNull(uhd4k)
        assertEquals(3840, uhd4k!!.width)
        assertEquals(2160, uhd4k.height)

        val fhd = presets.find { it == com.example.frameforge.model.CanvasResolutionPreset.FULL_HD_1080 }
        assertNotNull(fhd)
        assertEquals(1920, fhd!!.width)
        assertEquals(1080, fhd.height)
    }

    @Test
    fun testAudioTrackWaveformGeneration() {
        val waveform = com.example.frameforge.model.AudioTrack.generateSampleWaveform(60)
        assertEquals(60, waveform.size)
        waveform.forEach { peak ->
            assertTrue("Waveform peak should be normalized between 0.1 and 1.0", peak in 0.05f..1.0f)
        }
    }

    @Test
    fun testPdfPageRangeParserComprehensive() {
        // Standard range parsing
        val range1 = com.example.frameforge.pdf.PdfEngine.parsePageRange("1-3, 5, 8-10", 12)
        assertEquals(setOf(0, 1, 2, 4, 7, 8, 9), range1)

        // Single page
        val single = com.example.frameforge.pdf.PdfEngine.parsePageRange("4", 8)
        assertEquals(setOf(3), single)

        // Empty and blank strings
        assertTrue(com.example.frameforge.pdf.PdfEngine.parsePageRange("", 8).isEmpty())
        assertTrue(com.example.frameforge.pdf.PdfEngine.parsePageRange("   ", 8).isEmpty())

        // Out of bounds and clamping
        val clamped = com.example.frameforge.pdf.PdfEngine.parsePageRange("1-20", 5)
        assertEquals(setOf(0, 1, 2, 3, 4), clamped)

        // Inverted range order (e.g. 5-3)
        val inverted = com.example.frameforge.pdf.PdfEngine.parsePageRange("5-3", 10)
        assertEquals(setOf(2, 3, 4), inverted)

        // Invalid tokens gracefully ignored
        val invalidTokens = com.example.frameforge.pdf.PdfEngine.parsePageRange("1, abc, -5, 2-x, 3", 6)
        assertEquals(setOf(0, 2), invalidTokens)
    }

    @Test
    fun testWhiteToAlphaExtractionFilter() {
        // Create 2x2 test bitmap: TopLeft=White, TopRight=Black, BottomLeft=Red, BottomRight=LightGray
        val bmp = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, android.graphics.Color.WHITE) // #FFFFFFFF
        bmp.setPixel(1, 0, android.graphics.Color.BLACK) // #FF000000
        bmp.setPixel(0, 1, android.graphics.Color.RED)   // #FFFF0000
        bmp.setPixel(1, 1, android.graphics.Color.rgb(250, 250, 250)) // Near-white paper

        val extracted = com.example.frameforge.pdf.PdfEngine.extractWhiteToAlpha(bmp, tolerance = 0.12f, invert = false)

        // Pure white should have alpha 0 (completely transparent)
        val whiteAlpha = android.graphics.Color.alpha(extracted.getPixel(0, 0))
        assertEquals("Pure white background must be 100% transparent", 0, whiteAlpha)

        // Pure black must remain fully opaque (alpha 255)
        val blackAlpha = android.graphics.Color.alpha(extracted.getPixel(1, 0))
        assertEquals("Black ink lines must remain fully opaque", 255, blackAlpha)

        // Near-white paper should have zero or near-zero alpha
        val lightAlpha = android.graphics.Color.alpha(extracted.getPixel(1, 1))
        assertTrue("Light paper should be transparent or faded", lightAlpha < 30)

        // Red drawing should remain visible
        val redAlpha = android.graphics.Color.alpha(extracted.getPixel(0, 1))
        assertTrue("Colored drawing should retain opacity", redAlpha > 200)
    }

    @Test
    fun testDarkModeInkInversion() {
        val bmp = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, android.graphics.Color.BLACK)

        val inverted = com.example.frameforge.pdf.PdfEngine.extractWhiteToAlpha(bmp, tolerance = 0.12f, invert = true)
        val pixel = inverted.getPixel(0, 0)
        assertEquals(255, android.graphics.Color.red(pixel))
        assertEquals(255, android.graphics.Color.green(pixel))
        assertEquals(255, android.graphics.Color.blue(pixel))
    }

    @Test
    fun testSmartHighlighterAndLaserPointerBrushes() {
        val brushes = com.example.frameforge.model.BrushDefinition.defaultBrushes()
        val highlighter = brushes.find { it.toolType == com.example.frameforge.model.ToolType.HIGHLIGHTER }
        assertNotNull("Should include Smart Highlighter brush", highlighter)

        val laserPointer = brushes.find { it.toolType == com.example.frameforge.model.ToolType.LASER_POINTER }
        assertNotNull("Should include Laser Pointer brush", laserPointer)

        val hasSpecialFx = brushes.any { it.category == com.example.frameforge.model.BrushCategory.SPECIAL_FX }
        assertTrue("Should include Special FX brush category", hasSpecialFx)
    }

    @Test
    fun testRoughShapeGenerator() {
        val rect = com.example.frameforge.ai.RoughShapeGenerator.createRoughRectangle(
            x = 100f, y = 100f, width = 200f, height = 150f,
            roughness = 1.2f, fillStyle = com.example.frameforge.ai.RoughFillStyle.HACHURE
        )
        assertTrue("Rough rectangle should generate multiple strokes", rect.isNotEmpty())
        rect.forEach { stroke ->
            assertTrue("Stroke should contain points", stroke.points.isNotEmpty())
        }

        val diamond = com.example.frameforge.ai.RoughShapeGenerator.createRoughDiamond(
            centerX = 200f, centerY = 200f, width = 160f, height = 120f
        )
        assertTrue("Rough diamond should generate strokes", diamond.isNotEmpty())

        val ellipse = com.example.frameforge.ai.RoughShapeGenerator.createRoughEllipse(
            centerX = 200f, centerY = 200f, radiusX = 80f, radiusY = 60f
        )
        assertTrue("Rough ellipse should generate strokes", ellipse.isNotEmpty())

        val arrow = com.example.frameforge.ai.RoughShapeGenerator.createRoughArrow(
            x1 = 50f, y1 = 50f, x2 = 250f, y2 = 150f, curved = true, label = "Flow"
        )
        assertTrue("Rough arrow should generate stem and head strokes", arrow.size >= 3)

        val note = com.example.frameforge.ai.RoughShapeGenerator.createRoughStickyNote(
            x = 100f, y = 100f, width = 150f, height = 150f, text = "Sprint Plan"
        )
        assertTrue("Rough sticky note should generate border, fold, and fill", note.isNotEmpty())
    }

    @Test
    fun testMermaidDiagramParserAndLayout() {
        val mermaidCode = """
            flowchart TD
                Client[Mobile Client App] --> Auth{Authenticate}
                Auth -->|Success| DB[(User Database)]
                Auth -->|Failure| Error([Error Page])
        """.trimIndent()

        val parsed = com.example.frameforge.ai.MermaidDiagramEngine.parseMermaid(mermaidCode)
        assertEquals("TD", parsed.direction)
        assertEquals(4, parsed.nodes.size)
        assertEquals(3, parsed.edges.size)

        assertEquals(com.example.frameforge.ai.ExcalidrawShapeType.RECTANGLE, parsed.nodes["Client"]?.shape)
        assertEquals(com.example.frameforge.ai.ExcalidrawShapeType.DIAMOND, parsed.nodes["Auth"]?.shape)
        assertEquals(com.example.frameforge.ai.ExcalidrawShapeType.CYLINDER, parsed.nodes["DB"]?.shape)

        val strokes = com.example.frameforge.ai.MermaidDiagramEngine.renderDiagramToStrokes(parsed)
        assertTrue("Rendering diagram should produce vector strokes", strokes.size > 10)
    }

    @Test
    fun testWireframeToCodeEnginePresets() {
        val loginResult = kotlinx.coroutines.runBlocking {
            com.example.frameforge.ai.WireframeToCodeEngine.convertWireframeToCompose(
                "Login with email and password",
                com.example.frameforge.ai.WireframePreset.LOGIN_AUTH
            )
        }
        assertNotNull(loginResult.composeCode)
        assertTrue("Generated code should contain @Composable", loginResult.composeCode.contains("@Composable"))
        assertTrue("Generated code should contain OutlinedTextField", loginResult.composeCode.contains("OutlinedTextField"))
        assertTrue("Wireframe mockup should generate sketched strokes", loginResult.wireframeStrokes.isNotEmpty())

        val feedResult = kotlinx.coroutines.runBlocking {
            com.example.frameforge.ai.WireframeToCodeEngine.convertWireframeToCompose(
                "Social media feed card",
                com.example.frameforge.ai.WireframePreset.SOCIAL_FEED
            )
        }
        assertTrue("Generated code should contain SocialFeedCard", feedResult.composeCode.contains("SocialFeedCard"))
        assertTrue("Feed card should include testTag", feedResult.composeCode.contains("testTag"))
    }

    @Test
    fun testTextToDiagramOfflineFallback() {
        val authMermaid = com.example.frameforge.ai.TextToDiagramEngine.generateOfflineMermaid("User login and authentication token flow")
        assertTrue(authMermaid.contains("flowchart"))
        assertTrue(authMermaid.contains("AuthServer") || authMermaid.contains("User"))

        val k8sMermaid = com.example.frameforge.ai.TextToDiagramEngine.generateOfflineMermaid("Kubernetes pod container cluster deployment")
        assertTrue(k8sMermaid.contains("Ingress") || k8sMermaid.contains("Pod"))
    }

    // --- MASTER CINEMA SYSTEM TESTS ---

    @Test
    fun testClipEditorEngineSplit() {
        val originalClip = com.example.frameforge.cinema.TimelineClip(
            id = "clip_1",
            trackId = "track_main",
            name = "Drawing Cel",
            startFrame = 0,
            durationFrames = 20,
            sourceInFrame = 0,
            speedMultiplier = 1.0f
        )
        val split = com.example.frameforge.cinema.ClipEditorEngine.splitClipAt(originalClip, 8)
        assertNotNull("Splitting at valid playhead should succeed", split)
        val (first, second) = split!!

        assertEquals("First clip starts at 0", 0, first.startFrame)
        assertEquals("First clip duration is 8", 8, first.durationFrames)
        assertEquals("Second clip starts at playhead 8", 8, second.startFrame)
        assertEquals("Second clip duration is 12", 12, second.durationFrames)
        assertEquals("Second clip source in offset is 8", 8, second.sourceInFrame)
    }

    @Test
    fun testClipEditorEngineRippleTrim() {
        val clipA = com.example.frameforge.cinema.TimelineClip(
            id = "clip_a",
            trackId = "track_1",
            name = "Clip A",
            startFrame = 0,
            durationFrames = 10
        )
        val clipB = com.example.frameforge.cinema.TimelineClip(
            id = "clip_b",
            trackId = "track_1",
            name = "Clip B",
            startFrame = 10,
            durationFrames = 15
        )

        // Trim Out-point of Clip A from 10 to 6 with Ripple ON
        val trimResult = com.example.frameforge.cinema.ClipEditorEngine.trimOutPoint(
            clip = clipA,
            newEndFrame = 6,
            isRipple = true,
            subsequentClips = listOf(clipB)
        )

        assertEquals("Trimmed duration is 6", 6, trimResult.trimmedClip.durationFrames)
        assertEquals("Subsequent clip shifted forward by 4 frames", 1, trimResult.shiftedClips.size)
        assertEquals("Clip B shifted start is 6", 6, trimResult.shiftedClips[0].startFrame)
    }

    @Test
    fun testClipEditorEngineTimeStretch() {
        val clip = com.example.frameforge.cinema.TimelineClip(
            id = "stretch_clip",
            trackId = "track_1",
            name = "Stretch Test",
            startFrame = 0,
            durationFrames = 10,
            sourceDuration = 10,
            speedMultiplier = 1.0f
        )

        // 200% Fast-forward (target duration = 5 frames -> speed 2.0x)
        val fastResult = com.example.frameforge.cinema.ClipEditorEngine.timeStretchClip(clip, 5)
        assertEquals(5, fastResult.durationFrames)
        assertEquals(2.0f, fastResult.speedMultiplier, 0.001f)

        // 50% Slow-Mo (target duration = 20 frames -> speed 0.5x)
        val slowResult = com.example.frameforge.cinema.ClipEditorEngine.timeStretchClip(clip, 20)
        assertEquals(20, slowResult.durationFrames)
        assertEquals(0.5f, slowResult.speedMultiplier, 0.001f)
    }

    @Test
    fun testCubicBezierNewtonRaphsonAndVelocity() {
        val curve = com.example.frameforge.cinema.BezierPresets.CINEMA_SNAP

        // At x = 0, y should be 0; at x = 1, y should be 1
        val y0 = curve.evaluate(0f)
        val y1 = curve.evaluate(1f)
        assertEquals(0f, y0, 0.01f)
        assertEquals(1f, y1, 0.01f)

        // Monotonic velocity derivative check
        val velMid = curve.evaluateVelocity(0.5f)
        assertFalse("Velocity should not be NaN", velMid.isNaN())
        assertTrue("Velocity should be positive in forward curve", velMid >= 0f)

        // Elastic overshoot should exceed 1.0 at peak
        val elastic = com.example.frameforge.cinema.BezierPresets.ELASTIC_OVERSHOOT
        var maxVal = 0f
        for (i in 0..100) {
            val v = elastic.evaluate(i / 100f)
            if (v > maxVal) maxVal = v
        }
        assertTrue("Elastic overshoot should exceed 1.0", maxVal > 1.0f)
    }

    @Test
    fun testMultiplaneVirtualCamera3DPerspectiveAndDoF() {
        val camera = com.example.frameforge.cinema.VirtualCamera3D(
            focalLengthMm = 50f,
            focusDistanceZ = 0f,
            aperture = 2.8f,
            dofEnabled = true
        )

        // Foreground layer (Z < 0) should be magnified (scale > 1.0)
        val fgScale = camera.computePerspectiveScale(layerZ = -500f, autoScaleComp = false)
        assertTrue("Foreground layer should have perspective scale > 1.0", fgScale > 1.0f)

        // Background layer (Z > 0) should be demagnified (scale < 1.0)
        val bgScale = camera.computePerspectiveScale(layerZ = 1000f, autoScaleComp = false)
        assertTrue("Background layer should have perspective scale < 1.0", bgScale < 1.0f)

        // Focal plane (Z = 0) has 0 blur; deep layer (Z = 2000) has substantial blur
        val focusBlur = camera.computeDoFBlurRadius(0f)
        val deepBlur = camera.computeDoFBlurRadius(2000f)
        assertEquals("Focal plane has 0 blur radius", 0f, focusBlur, 0.01f)
        assertTrue("Out-of-focus plane has bokeh blur radius", deepBlur > 10f)

        // 2D Projection point
        val (px, py) = camera.projectPoint(x = 960f, y = 540f, z = 0f, canvasWidth = 1920f, canvasHeight = 1080f)
        assertEquals("Center point projects to center on focal plane", 960f, px, 0.1f)
        assertEquals("Center point projects to center on focal plane", 540f, py, 0.1f)
    }

    @Test
    fun testPsychovisualTransitionGeneration() {
        val bmp = android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888)
        val impactBitmap = com.example.frameforge.cinema.PsychovisualTransitionEngine.generateImpactFrame(
            source = bmp,
            threshold = 0.5f,
            invert = true,
            addSpeedLines = true
        )
        assertNotNull("Impact frame generates bitmap", impactBitmap)

        val strokeA = com.example.frameforge.model.DrawingStroke(
            points = listOf(com.example.frameforge.model.StrokePoint(100f, 100f), com.example.frameforge.model.StrokePoint(150f, 150f)),
            colorArgb = 0xFF000000.toInt(),
            toolType = com.example.frameforge.model.ToolType.PEN,
            size = 10f
        )
        val strokeB = com.example.frameforge.model.DrawingStroke(
            points = listOf(com.example.frameforge.model.StrokePoint(200f, 200f), com.example.frameforge.model.StrokePoint(250f, 250f)),
            colorArgb = 0xFF000000.toInt(),
            toolType = com.example.frameforge.model.ToolType.PEN,
            size = 10f
        )
        val smearEchoes = com.example.frameforge.cinema.PsychovisualTransitionEngine.generateSmearStrokes(
            strokeA = strokeA,
            strokeB = strokeB,
            smearProgress = 0.5f,
            chromaEchoes = true
        )
        assertTrue("Smear echoes generate trailing passes", smearEchoes.isNotEmpty())
    }

    @Test
    fun testAtmosphericParticlesAndLetterbox() {
        val letterbox239 = com.example.frameforge.cinema.CinemaAspectLetterbox.CINEMASCOPE_239
        assertNotNull(letterbox239.ratio)
        assertEquals(2.39f, letterbox239.ratio!!, 0.01f)

        val lightGizmo = com.example.frameforge.cinema.LightSourceGizmo(x = 0.8f, y = 0.2f)
        assertTrue("Light gizmo is enabled by default", lightGizmo.isEnabled)
    }

    @Test
    fun testShiftAndTraceState() {
        val state = com.example.frameforge.cinema.ShiftAndTraceState(
            isActive = true,
            offsetX = 40f,
            offsetY = -20f,
            rotationDeg = 15f,
            scale = 1.2f
        )
        assertTrue("Modified light table pegs should return isModified = true", state.isModified())

        val canonical = com.example.frameforge.cinema.ShiftAndTraceState()
        assertFalse("Default state is not modified", canonical.isModified())

        // Test Local vs World Space toggle
        assertTrue("Default is world space", canonical.isWorldSpace)
        val localSpace = canonical.copy(isWorldSpace = false)
        assertFalse("Toggled state is local space", localSpace.isWorldSpace)
    }

    @Test
    fun testClipEditorEngineSplitAndSlip() {
        val clip = com.example.frameforge.cinema.TimelineClip(
            id = "test_clip_1",
            trackId = "track_main",
            name = "Hero Cel",
            startFrame = 10,
            durationFrames = 20,
            sourceInFrame = 0,
            sourceDuration = 20
        )

        // Split at frame 18 (inside clip: 10 + 8)
        val split = com.example.frameforge.cinema.ClipEditorEngine.splitClipAt(clip, 18)
        assertNotNull("Split should succeed inside clip bounds", split)
        assertEquals("First clip starts at 10", 10, split!!.first.startFrame)
        assertEquals("First clip duration is 8", 8, split.first.durationFrames)
        assertEquals("Second clip starts at 18", 18, split.second.startFrame)
        assertEquals("Second clip duration is 12", 12, split.second.durationFrames)

        // Split outside bounds should return null
        val invalidSplit = com.example.frameforge.cinema.ClipEditorEngine.splitClipAt(clip, 5)
        assertTrue("Split outside clip should fail", invalidSplit == null)

        // Slip clip by +4 frames (shifts media window without moving timeline placement)
        val slipped = com.example.frameforge.cinema.ClipEditorEngine.slipClip(clip, 4)
        assertEquals("Timeline start frame stays identical", 10, slipped.startFrame)
        assertEquals("Timeline duration stays identical", 20, slipped.durationFrames)
        assertEquals("Source In-point shifted by 4", 4, slipped.sourceInFrame)
    }

    @Test
    fun testMagneticSnappingCalculations() {
        val clipA = com.example.frameforge.cinema.TimelineClip(
            trackId = "t1", name = "A", startFrame = 0, durationFrames = 24
        )
        val clipB = com.example.frameforge.cinema.TimelineClip(
            trackId = "t1", name = "B", startFrame = 48, durationFrames = 24
        )

        // Near frame 23 (threshold 3 frames) -> should snap to clip A end (24)
        val boundaries = listOf(clipA.startFrame, clipA.endFrame, clipB.startFrame, clipB.endFrame)
        val snapped = com.example.frameforge.cinema.ClipEditorEngine.findMagneticSnap(
            targetFrame = 23,
            clipBoundaries = boundaries,
            tolerance = 3
        )
        assertNotNull("Should snap near clip edge", snapped)
        assertEquals(24, snapped!!.frameIndex)

        // Far from any boundary (frame 36) -> no snap
        val noSnap = com.example.frameforge.cinema.ClipEditorEngine.findMagneticSnap(
            targetFrame = 36,
            clipBoundaries = boundaries,
            tolerance = 3
        )
        assertTrue("No snap when outside threshold", noSnap == null)
    }

    @Test
    fun testAutoAdvanceMomentumVelocityExtraction() {
        val stroke = com.example.frameforge.model.DrawingStroke(
            points = listOf(
                com.example.frameforge.model.StrokePoint(100f, 100f, 0.5f, tiltDeg = 15f),
                com.example.frameforge.model.StrokePoint(120f, 115f, 0.7f, tiltDeg = 18f),
                com.example.frameforge.model.StrokePoint(150f, 130f, 0.9f, tiltDeg = 20f)
            ),
            colorArgb = 0xFF000000.toInt(),
            toolType = com.example.frameforge.model.ToolType.PEN,
            size = 8f
        )

        // Verify tilt preservation
        assertEquals(20f, stroke.points.last().tiltDeg, 0.01f)

        // Verify velocity vector between last two points: dx = 150 - 120 = 30, dy = 130 - 115 = 15
        val pEnd = stroke.points.last()
        val pPrev = stroke.points[stroke.points.size - 2]
        val vx = pEnd.x - pPrev.x
        val vy = pEnd.y - pPrev.y
        assertEquals(30f, vx, 0.01f)
        assertEquals(15f, vy, 0.01f)
    }

    @Test
    fun testStylusTiltAndPressureMapping() {
        // Linear mapping
        val ptLinear = com.example.frameforge.model.StrokePoint(50f, 50f, 0.6f, tiltDeg = 45f)
        assertEquals(0.6f, ptLinear.pressure, 0.01f)
        assertEquals(45f, ptLinear.tiltDeg, 0.01f)

        // S-Curve mapping test
        val p = 0.5f
        val sCurve = (3f * p * p - 2f * p * p * p)
        assertEquals(0.5f, sCurve, 0.01f)
    }

    @Test
    fun testMermaidDiagramParsingAndStrokes() {
        val mermaidCode = """
            flowchart TD
                User([Mobile Client]) --> Gateway[API Gateway]
                Gateway --> Auth{Valid Auth?}
                Auth -->|Yes| DB[(Cloud Database)]
        """.trimIndent()

        val parsed = com.example.frameforge.ai.MermaidDiagramEngine.parseMermaid(mermaidCode)
        assertEquals(4, parsed.nodes.size)
        assertTrue(parsed.nodes.containsKey("User"))
        assertEquals("Mobile Client", parsed.nodes["User"]?.label)
        assertEquals(com.example.frameforge.ai.ExcalidrawShapeType.ROUNDED_RECT, parsed.nodes["User"]?.shape)
        assertEquals(com.example.frameforge.ai.ExcalidrawShapeType.CYLINDER, parsed.nodes["DB"]?.shape)
        assertEquals(3, parsed.edges.size)

        val strokes = com.example.frameforge.ai.MermaidDiagramEngine.renderDiagramToStrokes(parsed)
        assertTrue("Rendered strokes should not be empty", strokes.isNotEmpty())
    }

    @Test
    fun testColorGradingEngineAndPresets() {
        // Kelvin to RGB test
        val (warmR, warmG, warmB) = com.example.frameforge.cinema.ColorGradingEngine.kelvinToRgbMultipliers(3200f, 0f)
        assertTrue("Warm 3200K should have red > blue", warmR > warmB)

        val (coolR, coolG, coolB) = com.example.frameforge.cinema.ColorGradingEngine.kelvinToRgbMultipliers(8500f, 0f)
        assertTrue("Cool 8500K should have blue > red", coolB > coolR)

        // Presets
        val tealOrange = com.example.frameforge.cinema.ColorGradingEngine.applyPreset(
            com.example.frameforge.cinema.ColorGradingPreset.TEAL_AND_ORANGE
        )
        assertTrue(tealOrange.isEnabled)
        assertTrue(tealOrange.liftGammaGain.gain.red > 0f)
        assertTrue(tealOrange.liftGammaGain.lift.blue > 0f)

        // ColorMatrix generation
        val matrix = com.example.frameforge.cinema.ColorGradingEngine.buildColorMatrix(tealOrange)
        assertNotNull(matrix)
    }

    @Test
    fun testChromaKeyingAndDespill() {
        // Create 100x100 pure green test bitmap
        val bmp = android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.GREEN)

        val config = com.example.frameforge.cinema.ChromaKeyConfig(
            isEnabled = true,
            keyColorArgb = android.graphics.Color.GREEN,
            similarity = 0.35f,
            smoothness = 0.10f
        )

        val keyed = com.example.frameforge.cinema.KeyingEngine.processChromaKey(bmp, config)
        val centerPixel = keyed.getPixel(50, 50)
        val alpha = android.graphics.Color.alpha(centerPixel)
        assertEquals("Pure green screen pixel should be keyed fully transparent (alpha 0)", 0, alpha)
    }

    @Test
    fun testRotoscopingSplineAndPerVertexFeathering() {
        val vertices = listOf(
            com.example.frameforge.cinema.RotoVertex(x = 100f, y = 100f, featherOffsetX = 10f, featherOffsetY = 10f),
            com.example.frameforge.cinema.RotoVertex(x = 200f, y = 100f, featherOffsetX = 20f, featherOffsetY = 0f),
            com.example.frameforge.cinema.RotoVertex(x = 200f, y = 200f, featherOffsetX = 15f, featherOffsetY = 10f),
            com.example.frameforge.cinema.RotoVertex(x = 100f, y = 200f, featherOffsetX = 5f, featherOffsetY = 5f)
        )
        val shape = com.example.frameforge.cinema.RotoShape(
            name = "Test Mask",
            keyframes = mapOf(0 to vertices)
        )

        val resolved = shape.getVerticesForFrame(0)
        assertEquals(4, resolved.size)
        assertEquals(110f, resolved[0].featherAbsX, 0.01f)

        // Generate Matte
        val matte = com.example.frameforge.cinema.RotoscopingSplineEngine.generateRotoMatte(
            300, 300, listOf(shape), 0
        )
        assertNotNull(matte)
        assertEquals(300, matte.width)
    }

    @Test
    fun testCurveEditorBezierInterpolation() {
        val track = com.example.frameforge.cinema.AnimatedPropertyTrack(
            name = "Test Property",
            minValue = 0f,
            maxValue = 100f,
            keyframes = listOf(
                com.example.frameforge.cinema.GraphKeyframe(frame = 0f, value = 0f),
                com.example.frameforge.cinema.GraphKeyframe(frame = 10f, value = 100f)
            )
        )

        assertEquals(0f, track.evaluate(0f), 0.01f)
        assertEquals(100f, track.evaluate(10f), 0.01f)
        val mid = track.evaluate(5f)
        assertTrue("Midpoint value should be around 50", mid in 40f..60f)
    }

    @Test
    fun testAnimatedHandwritingStrokeProgression() {
        val stroke = com.example.frameforge.model.DrawingStroke(
            points = listOf(
                com.example.frameforge.model.StrokePoint(0f, 0f),
                com.example.frameforge.model.StrokePoint(10f, 10f),
                com.example.frameforge.model.StrokePoint(20f, 20f),
                com.example.frameforge.model.StrokePoint(30f, 30f)
            ),
            colorArgb = android.graphics.Color.BLACK,
            toolType = com.example.frameforge.model.ToolType.PEN,
            size = 4f
        )
        val animStroke = com.example.frameforge.pdf.AnimatedStroke(
            pageIndex = 0,
            startFrame = 10,
            durationFrames = 10,
            stroke = stroke,
            isRevealAnimated = true
        )

        // Before start frame -> 0 points
        assertTrue(animStroke.getVisiblePointsForFrame(5).isEmpty())
        // At halfway (frame 15) -> 2 points
        assertEquals(2, animStroke.getVisiblePointsForFrame(15).size)
        // At completion (frame 20) -> all 4 points
        assertEquals(4, animStroke.getVisiblePointsForFrame(20).size)
    }

    @Test
    fun testStudioWorkspaceEnumeration() {
        val workspaces = com.example.frameforge.model.StudioWorkspace.values()
        assertEquals(5, workspaces.size)
        assertTrue(workspaces.contains(com.example.frameforge.model.StudioWorkspace.DRAW))
        assertTrue(workspaces.contains(com.example.frameforge.model.StudioWorkspace.EDIT))
        assertTrue(workspaces.contains(com.example.frameforge.model.StudioWorkspace.NODES))
        assertTrue(workspaces.contains(com.example.frameforge.model.StudioWorkspace.COLOR))
        assertTrue(workspaces.contains(com.example.frameforge.model.StudioWorkspace.DELIVER))
    }

    @Test
    fun testNodeGraphProperSpacing() {
        val graph = com.example.frameforge.model.AnimationNodeGraph()
        val nodeSource = graph.nodes.find { it.id == "node_layer_src" }
        val nodeFx = graph.nodes.find { it.id == "node_fx" }
        assertNotNull(nodeSource)
        assertNotNull(nodeFx)
        // The horizontal gap between column 1 and column 2 should be at least 300 units to prevent overlap
        val horizontalGap = nodeFx!!.x - nodeSource!!.x
        assertTrue("Node columns must have adequate gap (>= 300px) to prevent card overlap", horizontalGap >= 300f)
    }

    @Test
    fun testMp4NormalizedPtsIsStrictlyMonotonic() {
        val frameDurationUs = 1_000_000L / 12L // 12 fps (~83,333 us)
        var prev = -1L
        for (i in 0L until 24L) {
            val pts = com.example.frameforge.export.Mp4Encoder.normalizePresentationTimeUs(i, frameDurationUs)
            assertTrue("PTS must strictly increase", pts > prev)
            assertTrue("24 frames at 12fps must stay within ~2 seconds", pts < 2_500_000L)
            prev = pts
        }
        assertEquals(0L, com.example.frameforge.export.Mp4Encoder.normalizePresentationTimeUs(-5L, frameDurationUs))
    }

    @Test
    fun testVideoFrameCacheComputeSourceTimeRespectsTrimAndSpeed() {
        val tMid = com.example.frameforge.engine.VideoFrameCache.computeSourceTimeUs(
            frameIndex = 12,
            totalFrames = 24,
            fps = 12,
            startPct = 0f,
            endPct = 100f,
            sourceStartMs = 2000L,
            sourceDurationMs = 10000L,
            speed = 2.0f
        )
        // Must start >= 2,000,000 us and stay clamped within < 10,000,000 us
        assertTrue("Trimmed clip offset must start >= 2s", tMid >= 2_000_000L)
        assertTrue("Source time must remain within 10s video", tMid <= 10_000_000L)
    }

    @Test
    fun testProjectStorageRoundTripPreservesTracksAndLayerProps() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val storage = com.example.frameforge.export.ProjectStorage(ctx)
        val project = com.example.frameforge.model.AnimationProject(
            name = "RoundTrip Test",
            layers = listOf(
                com.example.frameforge.model.AnimationLayer(
                    id = "l1",
                    name = "Ink",
                    blendMode = com.example.frameforge.model.BlendModeType.MULTIPLY,
                    posZ = -120f,
                    offsetX = 42f,
                    onionSkinPinned = true
                )
            ),
            videoTrack = com.example.frameforge.model.VideoRotoscopingTrack(
                isEnabled = true,
                clips = listOf(
                    com.example.frameforge.model.A2VideoClip(
                        id = "c1",
                        title = "sample.mp4",
                        startPct = 10f,
                        endPct = 80f,
                        sourceStartMs = 1500L,
                        sourceDurationMs = 8000L,
                        speed = 1.5f,
                        isCustomVideo = true,
                        videoUri = "/tmp/sample.mp4"
                    )
                ),
                selectedClipId = "c1"
            ),
            pdfTrack = com.example.frameforge.pdf.PdfDocumentTrack(
                isEnabled = true,
                documentTitle = "Notes.pdf",
                totalDocumentPages = 5,
                pageIndices = listOf(0, 1, 2)
            )
        )

        val json = storage.serializeProject(project)
        val restored = storage.deserializeProject(json)

        assertEquals("RoundTrip Test", restored.name)
        assertEquals(com.example.frameforge.model.BlendModeType.MULTIPLY, restored.layers.first().blendMode)
        assertEquals(-120f, restored.layers.first().posZ, 0.01f)
        assertEquals(42f, restored.layers.first().offsetX, 0.01f)
        assertTrue(restored.layers.first().onionSkinPinned)
        assertTrue(restored.videoTrack.isEnabled)
        assertEquals(1, restored.videoTrack.clips.size)
        assertEquals("/tmp/sample.mp4", restored.videoTrack.clips.first().videoUri)
        assertEquals(1500L, restored.videoTrack.clips.first().sourceStartMs)
        assertEquals(8000L, restored.videoTrack.clips.first().sourceDurationMs)
        assertTrue(restored.pdfTrack.isEnabled)
        assertEquals("Notes.pdf", restored.pdfTrack.documentTitle)
        assertEquals(listOf(0, 1, 2), restored.pdfTrack.pageIndices)
    }

    @Test
    fun testDefaultVideoUnderlayAndCleanEffects() {
        val project = com.example.frameforge.model.AnimationProject()
        assertTrue(
            "Video track PiP should default to underlay behind 2D cel strokes",
            project.videoTrack.pipTransform.isUnderlayMode
        )
        assertFalse("Fresh project should have video track disabled until clip imported", project.videoTrack.isEnabled)
        assertTrue("Fresh project should have no fake video clips", project.videoTrack.clips.isEmpty())
        assertTrue("Fresh project should have no fake object transform keyframes", project.objectTracks.isEmpty())

        val vfx = com.example.frameforge.cinema.CinematicVfxConfig()
        assertFalse("Volumetric rays should default off on fresh canvas", vfx.volumetricRays)
        assertFalse("Light gizmo should default off in VFX config", vfx.lightGizmo.isEnabled)
        assertEquals(
            com.example.frameforge.cinema.CinemaAspectLetterbox.NONE,
            vfx.letterbox
        )
        assertEquals(
            com.example.frameforge.cinema.AtmosphericParticleType.NONE,
            vfx.particles
        )
    }

    @Test
    fun testStylusPalmFilterSelectsStylusAndRejectsRestingPalm() {
        val palmThenStylus = com.example.frameforge.engine.StylusPalmFilter.evaluate(
            toolTypes = intArrayOf(
                android.view.MotionEvent.TOOL_TYPE_FINGER,
                android.view.MotionEvent.TOOL_TYPE_STYLUS
            ),
            touchMajors = floatArrayOf(180f, 12f),
            palmRejectionMode = com.example.frameforge.model.PalmRejectionMode.AUTOMATIC,
            fingerTouchMode = com.example.frameforge.ui.a2.FingerTouchMode.DRAW,
            isStylusStrokeInProgress = false,
            isStylusHovering = false,
            millisSinceLastStylusHover = Long.MAX_VALUE
        )
        assertTrue("Must detect stylus even on pointer index 1", palmThenStylus.isStylus)
        assertEquals("Active index must switch to stylus index 1", 1, palmThenStylus.activePointerIndex)
        assertFalse("Stylus stroke must not be rejected when palm rests on index 0", palmThenStylus.shouldRejectDraw)
        assertFalse("Palm + stylus must never trigger two-finger pinch zoom", palmThenStylus.allowTwoFingerPinch)

        val fingerWhileHovering = com.example.frameforge.engine.StylusPalmFilter.evaluate(
            toolTypes = intArrayOf(android.view.MotionEvent.TOOL_TYPE_FINGER),
            touchMajors = floatArrayOf(24f),
            palmRejectionMode = com.example.frameforge.model.PalmRejectionMode.AUTOMATIC,
            fingerTouchMode = com.example.frameforge.ui.a2.FingerTouchMode.DRAW,
            isStylusStrokeInProgress = false,
            isStylusHovering = true,
            millisSinceLastStylusHover = 10L
        )
        assertTrue(
            "Finger touch must be rejected while stylus is hovering in AUTOMATIC mode",
            fingerWhileHovering.shouldRejectDraw
        )
    }

    @Test
    fun testMp4NormalizedPtsClampsNegativeIndexAndMatchesFrameDuration() {
        val fps24DurationUs = 1_000_000L / 24L
        assertEquals(0L, com.example.frameforge.export.Mp4Encoder.normalizePresentationTimeUs(0L, fps24DurationUs))
        assertEquals(0L, com.example.frameforge.export.Mp4Encoder.normalizePresentationTimeUs(-12L, fps24DurationUs))
        val frame47 = com.example.frameforge.export.Mp4Encoder.normalizePresentationTimeUs(47L, fps24DurationUs)
        assertEquals(47L * fps24DurationUs, frame47)
    }

    @Test
    fun testLegacyFfprojWithoutProjectTypeDefaultsToDraw() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val storage = com.example.frameforge.export.ProjectStorage(ctx)
        val legacyJson = org.json.JSONObject().apply {
            put("id", "legacy-v1-id")
            put("name", "Old Sequence")
            put("width", 1280)
            put("height", 720)
            put("fps", 12)
            put("totalFrames", 24)
        }
        val restored = storage.deserializeProject(legacyJson)
        assertEquals(com.example.frameforge.model.ProjectType.DRAW, restored.projectType)
        assertEquals(1, restored.schemaVersion)
        assertEquals("Old Sequence", restored.name)
        assertEquals(1280, restored.canvasWidth)
        assertEquals(720, restored.canvasHeight)
    }

    @Test
    fun testVideoProjectSerializationPreservesSpecsAndBackground() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val storage = com.example.frameforge.export.ProjectStorage(ctx)
        val videoProj = com.example.frameforge.model.AnimationProject(
            id = "video-proj-1",
            projectType = com.example.frameforge.model.ProjectType.VIDEO,
            name = "Reels Cut",
            aspectRatioLabel = "9:16",
            canvasWidth = 1080,
            canvasHeight = 1920,
            fps = 30,
            totalFrames = 150,
            backgroundPreset = com.example.frameforge.model.CanvasBackgroundPreset.TRANSPARENT,
            backgroundColorArgb = 0x00000000L
        )
        val json = storage.serializeProject(videoProj)
        val restored = storage.deserializeProject(json)

        assertEquals(2, restored.schemaVersion)
        assertEquals(com.example.frameforge.model.ProjectType.VIDEO, restored.projectType)
        assertEquals("9:16", restored.aspectRatioLabel)
        assertEquals(1080, restored.canvasWidth)
        assertEquals(1920, restored.canvasHeight)
        assertEquals(30, restored.fps)
        assertEquals(150, restored.totalFrames)
        assertEquals(com.example.frameforge.model.CanvasBackgroundPreset.TRANSPARENT, restored.backgroundPreset)
    }

    @Test
    fun testProbeGuardRetriesUpToThreeThenSkipsUntilRescan() {
        val retry0 = com.example.frameforge.preflight.ProbeGuard.judgeFailureState(failures = 0, wasInProgress = false)
        assertTrue(retry0.shouldRunProbe)
        assertFalse(retry0.skippedDueToFailures)

        val retry2 = com.example.frameforge.preflight.ProbeGuard.judgeFailureState(failures = 2, wasInProgress = true)
        assertTrue("Second failure should still retry probe", retry2.shouldRunProbe)
        assertFalse(retry2.skippedDueToFailures)

        val skip3 = com.example.frameforge.preflight.ProbeGuard.judgeFailureState(failures = 3, wasInProgress = true)
        assertFalse("After 3 failures, startup probe must skip", skip3.shouldRunProbe)
        assertTrue(skip3.skippedDueToFailures)
        assertEquals(3, skip3.failureCount)
    }

    @Test
    fun testHardwareProfileSplitsCeilingsAndWizardWarnings() {
        val midProfile = com.example.frameforge.preflight.HardwareProfile(
            cacheKey = "fp|1",
            gpuTier = com.example.frameforge.preflight.GpuTier.MID,
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno 619",
            vulkanSupported = true,
            agslSupported = true,
            displayRefreshHz = 120f,
            previewFpsCeiling = 30,
            exportFpsCeiling = 30,
            maxSafeWidth = 1920,
            maxSafeHeight = 1080,
            supportsHevc = false,
            supportsAvc4k = false,
            previewCacheBudgetMb = 64,
            cpuCores = 8,
            recommendedWorkerThreads = 2,
            totalRamMb = 6144,
            thermalStatus = "Nominal",
            nativeEngineLoaded = true,
            nativeSummary = "arch=aarch64",
            probeStatus = com.example.frameforge.preflight.ProbeStatus.READY,
            probeFailureCount = 0,
            probeDurationMs = 15L
        )
        assertEquals(120f, midProfile.displayRefreshHz, 0.01f)
        assertEquals(30, midProfile.previewFpsCeiling)
        assertEquals(30, midProfile.exportFpsCeiling)

        // Safe preset gives no warning
        assertEquals(null, midProfile.wizardRiskWarning(1920, 1080, 24))

        // Over 4K / 60fps produces soft warning while leaving preset selectable
        val warn4k60 = midProfile.wizardRiskWarning(3840, 2160, 60)
        assertNotNull(warn4k60)
        assertTrue(warn4k60!!.contains("May be slow"))

        // JSON round-trip preserves split ceilings
        val roundTripped = com.example.frameforge.preflight.HardwareProfile.fromJson(midProfile.toJson())
        assertNotNull(roundTripped)
        assertEquals(com.example.frameforge.preflight.GpuTier.MID, roundTripped!!.gpuTier)
        assertEquals(120f, roundTripped.displayRefreshHz, 0.01f)
        assertEquals(64, roundTripped.previewCacheBudgetMb)
    }

    @Test
    fun testThermalMapAndStallWatchThreshold() {
        assertEquals(
            "Nominal",
            com.example.frameforge.preflight.ThermalAndStallMonitor.mapThermalStatus(android.os.PowerManager.THERMAL_STATUS_NONE)
        )
        assertTrue(
            com.example.frameforge.preflight.ThermalAndStallMonitor.mapThermalStatus(android.os.PowerManager.THERMAL_STATUS_SEVERE)
                .contains("Severe")
        )
        assertTrue(com.example.frameforge.preflight.ThermalAndStallMonitor.STALL_THRESHOLD_MS >= 2_500L)
        assertTrue(com.example.frameforge.preflight.ThermalAndStallMonitor.STALL_COOLDOWN_MS >= 30_000L)
    }

    @Test
    fun testVideoRendererRetainsLastFrameDuringBuffering() {
        val renderer = com.example.frameforge.media.ExoPlayerVideoRenderer(enableWarmFrameCache = false)
        assertFalse("ExoPlayer must stay lazy-uninitialized until active clip playback", renderer.hasInitializedPlayer())

        val clip = A2VideoClip(
            id = "clip-1",
            title = "ref.mp4",
            startPct = 0f,
            endPct = 100f,
            sourceStartMs = 0L,
            sourceDurationMs = 4000L,
            speed = 1.0f,
            isCustomVideo = true,
            videoUri = "/tmp/fake_clip.mp4"
        )

        val validBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        renderer.recordValidFrame("/tmp/fake_clip.mp4", 100_000L, validBmp)

        val readySample = renderer.getFrame(context = null, clip = clip, sourceTimeUs = 100_000L, syncForExport = false)
        assertEquals(com.example.frameforge.media.VideoPrepareState.READY, readySample.state)
        assertEquals(validBmp, readySample.bitmap)
        assertFalse(readySample.isStaleLastValidFrame)

        // Transition to BUFFERING on seek / clip transition: must retain validBmp instead of returning null
        renderer.markBuffering()
        val bufferingSample = renderer.getFrame(context = null, clip = clip, sourceTimeUs = 500_000L, syncForExport = false)
        assertEquals(com.example.frameforge.media.VideoPrepareState.BUFFERING, bufferingSample.state)
        assertNotNull("Last valid frame must stay cached during BUFFERING to prevent black flashes", bufferingSample.bitmap)
        assertEquals(validBmp, bufferingSample.bitmap)
        assertTrue(bufferingSample.isStaleLastValidFrame)

        // Verify new rendered frame clears stale flag cleanly
        val nextBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        renderer.recordValidFrame("/tmp/fake_clip.mp4", 500_000L, nextBmp)
        val settled = renderer.getFrame(context = null, clip = clip, sourceTimeUs = 500_000L, syncForExport = false)
        assertEquals(com.example.frameforge.media.VideoPrepareState.READY, settled.state)
        assertEquals(nextBmp, settled.bitmap)
        assertFalse(settled.isStaleLastValidFrame)
        assertFalse("Unit test sample checks must not spin up ExoPlayer", renderer.hasInitializedPlayer())
    }

    @Test
    fun testMedia3AspectFitMath() {
        // Portrait 1198x1920 into 1920x1080 stage -> must keep ~0.624 aspect, NOT 16:9
        val (pW, pH) = com.example.frameforge.media.computeFittedSize(1198, 1920, 1920, 1080)
        assertEquals(1080, pH)
        assertEquals(1198f / 1920f, pW.toFloat() / pH.toFloat(), 0.01f)
        assertTrue("Portrait width must stay < height inside 16:9 bounds", pW < pH)

        // Landscape 1920x1080 into 1920x1080 stage -> exact fit
        val (lW, lH) = com.example.frameforge.media.computeFittedSize(1920, 1080, 1920, 1080)
        assertEquals(1920 to 1080, lW to lH)

        // Square 1080x1080 into 1920x1080 stage -> centered 1080x1080
        val (sW, sH) = com.example.frameforge.media.computeFittedSize(1080, 1080, 1920, 1080)
        assertEquals(1080 to 1080, sW to sH)
    }

    @Test
    fun testScrubSettleCancelledOnNewDrag() {
        var fakeClockMs = 1_000L
        val issued = mutableListOf<Pair<Boolean, Long>>()
        val scheduler = com.example.frameforge.media.ScrubSettleScheduler(
            handler = android.os.Handler(android.os.Looper.getMainLooper()),
            clockMsProvider = { fakeClockMs },
            settleDelayMs = 75L,
            rapidWindowMs = 89L,
            onIssueSeek = { exact, targetMs -> issued.add(exact to targetMs) }
        )

        // Initial slow tap -> immediate EXACT seek to 100ms
        scheduler.scheduleSeek(100L)
        assertEquals(listOf(true to 100L), issued)

        // Rapid drag 1 at +40ms -> CLOSEST_SYNC to 500ms + pending EXACT settle at 500ms
        fakeClockMs += 40L
        scheduler.scheduleSeek(500L)
        assertEquals(listOf(true to 100L, false to 500L), issued)

        // Rapid drag 2 at +30ms (total +70ms < 75ms settle) -> cancels 500ms settle, issues CLOSEST_SYNC to 900ms
        fakeClockMs += 30L
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(30, java.util.concurrent.TimeUnit.MILLISECONDS)
        scheduler.scheduleSeek(900L)
        assertEquals(listOf(true to 100L, false to 500L, false to 900L), issued)

        // Advance past original + new settle window (100ms): ONLY 900ms EXACT settle must fire (ZERO back-jump to 500ms!)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(
            "Cancelled 500ms settle must never back-jump after newer 900ms drag",
            listOf(true to 100L, false to 500L, false to 900L, true to 900L),
            issued
        )
    }

    @Test
    fun testExportRouterSelectsMedia3OnlyForVideoWithClipsAndFlagOn() {
        val clip = A2VideoClip(title = "clip.mp4", isCustomVideo = true, videoUri = "/tmp/clip.mp4")
        val videoWithClip = com.example.frameforge.model.AnimationProject(
            projectType = com.example.frameforge.model.ProjectType.VIDEO,
            videoTrack = com.example.frameforge.model.VideoRotoscopingTrack(isEnabled = true, clips = listOf(clip))
        )
        val drawWithClip = videoWithClip.copy(projectType = com.example.frameforge.model.ProjectType.DRAW)
        val drawingOnly = com.example.frameforge.model.AnimationProject(
            projectType = com.example.frameforge.model.ProjectType.DRAW
        )

        assertTrue(com.example.frameforge.media.ExportRouter.shouldUseMedia3VideoExport(videoWithClip, useMedia3Export = true))
        assertFalse("Safety fallback flag must disable Media3 export", com.example.frameforge.media.ExportRouter.shouldUseMedia3VideoExport(videoWithClip, useMedia3Export = false))
        assertFalse("Drawing-only projects must remain on Mp4Encoder", com.example.frameforge.media.ExportRouter.shouldUseMedia3VideoExport(drawingOnly, useMedia3Export = true))
        assertFalse("3B-2A keeps DRAW+underlay on Mp4Encoder until 3B-2B", com.example.frameforge.media.ExportRouter.shouldUseMedia3VideoExport(drawWithClip, useMedia3Export = true))
    }

    @Test
    fun testMedia3ExportComputesSplitAndSpeedClipSpecs() {
        // Three split clips produced by splitVideoClip (with ~1% visual NLE gap between splits)
        val splits = listOf(
            A2VideoClip(id = "c1", startPct = 0f, endPct = 32.5f, sourceStartMs = 0L, sourceDurationMs = 10_000L, speed = 1.0f, isCustomVideo = true, videoUri = "/tmp/src.mp4"),
            A2VideoClip(id = "c2", startPct = 33.5f, endPct = 66.0f, sourceStartMs = 1_000L, sourceDurationMs = 10_000L, speed = 1.0f, isCustomVideo = true, videoUri = "/tmp/src.mp4"),
            A2VideoClip(id = "c3", startPct = 67.0f, endPct = 100f, sourceStartMs = 2_000L, sourceDurationMs = 10_000L, speed = 1.0f, isCustomVideo = true, videoUri = "/tmp/src.mp4")
        )
        val specs = com.example.frameforge.media.Media3ExportEngine.computeVideoClipSpecs(splits, timelineDurationMs = 3_000L)
        assertEquals("All 3 split clips must survive into export sequence", 3, specs.size)
        val sumMs = specs.sumOf { it.expectedOutputMs }
        assertTrue("Split sum ($sumMs ms) must match 3000ms timeline", sumMs in 2_980L..3_020L)

        // Short 2.0s clip sped up to 2.0x -> exact 1.00s output duration
        val sped = listOf(
            A2VideoClip(id = "fast", startPct = 0f, endPct = 100f, sourceStartMs = 0L, sourceDurationMs = 2_000L, speed = 2.0f, isCustomVideo = true, videoUri = "/tmp/short.mp4")
        )
        val spedSpecs = com.example.frameforge.media.Media3ExportEngine.computeVideoClipSpecs(sped, timelineDurationMs = 2_000L)
        assertEquals(1, spedSpecs.size)
        assertEquals(2.0f, spedSpecs[0].speed, 0.01f)
        assertEquals(1_000L, spedSpecs[0].expectedOutputMs)
    }

    @Test
    fun testMedia3ExportResolvesFpsAndStickerOverlay() {
        assertEquals(24, com.example.frameforge.media.Media3ExportEngine.resolveVideoProjectOutputFps(24, exportFpsCeiling = 60))
        assertEquals(30, com.example.frameforge.media.Media3ExportEngine.resolveVideoProjectOutputFps(60, exportFpsCeiling = 30))

        // Must never upscale 640x360 or 1920x1080 up to 4K maxSafeBounds
        assertEquals(640 to 360, com.example.frameforge.media.Media3ExportEngine.resolveOutputDimensions(640, 360, 3840, 2160))
        assertEquals(1920 to 1080, com.example.frameforge.media.Media3ExportEngine.resolveOutputDimensions(1920, 1080, 3840, 2160))
        assertEquals(3840 to 2160, com.example.frameforge.media.Media3ExportEngine.resolveOutputDimensions(7680, 4320, 3840, 2160))

        val redSticker = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.RED)
        }
        val placement = com.example.frameforge.media.Media3ExportEngine.computeStaticStickerPlacement(
            stickerWidth = 200,
            stickerHeight = 200,
            outWidth = 640,
            outHeight = 360
        )
        assertEquals(140f, placement.left, 0.5f)
        assertEquals(0f, placement.top, 0.5f)
        assertEquals(500f, placement.right, 0.5f)
        assertEquals(360f, placement.bottom, 0.5f)
        assertTrue("Placement must cover canvas center", placement.contains(320f, 180f))
        assertFalse("Margins outside square sticker remain uncovered", placement.contains(10f, 180f))

        val overlay = com.example.frameforge.media.Media3ExportEngine.prepareStaticStickerOverlayBitmap(
            sticker = redSticker,
            outWidth = 640,
            outHeight = 360
        )
        assertEquals(640, overlay.width)
        assertEquals(360, overlay.height)
    }

    @Test
    fun testStudioThemeTimecodeAndProjectSearchFilters() {
        assertEquals("00:02", com.example.frameforge.ui.theme.StudioTheme.formatDurationMmSs(48, 24))
        assertEquals("01:05", com.example.frameforge.ui.theme.StudioTheme.formatDurationMmSs(1950, 30))
        assertEquals("00:02:18", com.example.frameforge.ui.theme.StudioTheme.formatTimecode(66, 24))

        val summaries = listOf(
            com.example.frameforge.export.SavedProjectSummary(
                id = "1",
                name = "Character Walk",
                projectType = com.example.frameforge.model.ProjectType.DRAW,
                canvasWidth = 1920,
                canvasHeight = 1080,
                aspectRatioLabel = "16:9",
                fps = 24,
                totalFrames = 48,
                backgroundPreset = com.example.frameforge.model.CanvasBackgroundPreset.STUDIO_PAPER,
                backgroundColorArgb = com.example.frameforge.model.CanvasBackgroundPreset.STUDIO_PAPER.colorArgb,
                updatedAt = 100L,
                clipCount = 0,
                strokeCount = 12
            ),
            com.example.frameforge.export.SavedProjectSummary(
                id = "2",
                name = "Neon Reel",
                projectType = com.example.frameforge.model.ProjectType.VIDEO,
                canvasWidth = 1080,
                canvasHeight = 1920,
                aspectRatioLabel = "9:16",
                fps = 30,
                totalFrames = 150,
                backgroundPreset = com.example.frameforge.model.CanvasBackgroundPreset.PURE_BLACK,
                backgroundColorArgb = com.example.frameforge.model.CanvasBackgroundPreset.PURE_BLACK.colorArgb,
                updatedAt = 200L,
                clipCount = 3,
                strokeCount = 0
            )
        )
        assertEquals(2, com.example.frameforge.ui.theme.StudioTheme.filterAndSearchProjects(summaries, null, "").size)
        assertEquals(listOf("2"), com.example.frameforge.ui.theme.StudioTheme.filterAndSearchProjects(summaries, null, "9:16").map { it.id })
        assertEquals(listOf("1"), com.example.frameforge.ui.theme.StudioTheme.filterAndSearchProjects(summaries, com.example.frameforge.model.ProjectType.DRAW, "walk").map { it.id })
        assertTrue(com.example.frameforge.ui.theme.StudioTheme.filterAndSearchProjects(summaries, com.example.frameforge.model.ProjectType.VIDEO, "walk").isEmpty())
    }

    @Test
    fun testDrawUnderlayExportFpsCacheAndSnapshotIsolation() {
        // DRAW projects strictly lock to project.fps unless integer multiples specified
        assertEquals(12, com.example.frameforge.media.Media3ExportEngine.resolveDrawProjectOutputFps(12, integerMultiple = 1))
        assertEquals(24, com.example.frameforge.media.Media3ExportEngine.resolveDrawProjectOutputFps(24, integerMultiple = 1))
        assertEquals(60, com.example.frameforge.media.Media3ExportEngine.resolveDrawProjectOutputFps(12, integerMultiple = 5))

        // Cache budget & lookahead formula: 1080p 12->60 gets 7 entries; 4K respects 128MB memory budget
        assertEquals(
            7,
            com.example.frameforge.media.CelTimelineBitmapOverlay.resolveCelCacheCapacity(
                projectFps = 12,
                outputFps = 60,
                width = 1920,
                height = 1080,
                previewCacheBudgetMb = 128
            )
        )
        assertEquals(
            4,
            com.example.frameforge.media.CelTimelineBitmapOverlay.resolveCelCacheCapacity(
                projectFps = 24,
                outputFps = 24,
                width = 3840,
                height = 2160,
                previewCacheBudgetMb = 128
            )
        )

        // 9:16 portrait video centered inside 16:9 canvas must leave horizontal pillars
        val vp = com.example.frameforge.media.BackgroundPadGlEffect.computeFittedViewport(
            inputWidth = 360,
            inputHeight = 640,
            outWidth = 640,
            outHeight = 360
        )
        assertTrue("Expected left pillar padding (${vp[0]} > 150)", vp[0] > 150)
        assertEquals(360, vp[3])

        // Snapshot deep-copy isolation against live project mutations + 12->60 cel timestamp mapping
        val mutablePoints = mutableListOf(com.example.frameforge.model.StrokePoint(100f, 100f, 1.0f))
        val drawProj = com.example.frameforge.model.AnimationProject(
            projectType = com.example.frameforge.model.ProjectType.DRAW,
            canvasWidth = 640,
            canvasHeight = 360,
            fps = 12,
            totalFrames = 24,
            cels = listOf(
                com.example.frameforge.model.DrawingCel(
                    frameIndex = 0,
                    layerId = "l1",
                    strokes = listOf(
                        com.example.frameforge.model.DrawingStroke(
                            points = mutablePoints,
                            colorArgb = android.graphics.Color.RED,
                            size = 8f,
                            opacity = 1.0f,
                            toolType = com.example.frameforge.model.ToolType.PEN
                        )
                    )
                )
            ),
            videoTrack = com.example.frameforge.model.VideoRotoscopingTrack(
                isEnabled = true,
                clips = listOf(A2VideoClip(id = "u1", isCustomVideo = true, videoUri = "/tmp/u.mp4"))
            )
        )
        val snap = com.example.frameforge.media.ImmutableCelExportSnapshot.capture(
            project = drawProj,
            outWidth = 640,
            outHeight = 360,
            colorGradingState = com.example.frameforge.cinema.ColorGradingState()
        )
        mutablePoints.clear() // Mutate source after capture
        assertEquals(1, snap.celsByFrame[0]?.firstOrNull()?.strokes?.firstOrNull()?.points?.size)
        assertEquals(0, snap.celFrameIndexForPtsUs(66_666L)) // Frame 4 @ 60fps -> cel 0
        assertEquals(1, snap.celFrameIndexForPtsUs(83_333L)) // Frame 5 @ 60fps -> cel 1
        assertTrue(com.example.frameforge.media.ExportRouter.shouldUseMedia3DrawUnderlayExport(drawProj, useMedia3Export = true))
        assertFalse(com.example.frameforge.media.ExportRouter.shouldUseMedia3DrawUnderlayExport(drawProj, useMedia3Export = false))

        // Value equality ensures Media3 DefaultVideoFrameProcessor reuses BackgroundPadAndPacerShaderProgram across split clips
        val padA = com.example.frameforge.media.BackgroundPadGlEffect(
            outWidth = 640,
            outHeight = 360,
            backgroundColorArgb = android.graphics.Color.WHITE,
            targetFps = 24,
            targetFrameCount = 48,
            streamEndFrames = intArrayOf(24, 48)
        )
        val padB = com.example.frameforge.media.BackgroundPadGlEffect(
            outWidth = 640,
            outHeight = 360,
            backgroundColorArgb = android.graphics.Color.WHITE,
            targetFps = 24,
            targetFrameCount = 48,
            streamEndFrames = intArrayOf(24, 48)
        )
        assertEquals(padA, padB)
        assertEquals(padA.hashCode(), padB.hashCode())
    }

    @Test
    fun testSchemaV3MigrationAndMultiTrackRoundTrip() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val storage = com.example.frameforge.export.ProjectStorage(ctx)

        // 1. Legacy v2 JSON (without videoTracks) migrates videoTrack clips into V1 automatically
        val legacyV2Json = org.json.JSONObject().apply {
            put("schemaVersion", 2)
            put("projectType", com.example.frameforge.model.ProjectType.VIDEO.name)
            put("id", "legacy-v2-video")
            put("name", "Legacy Cut")
            put("width", 1920)
            put("height", 1080)
            put("fps", 24)
            put("totalFrames", 48)
            put("videoTrack", org.json.JSONObject().apply {
                put("isEnabled", true)
                put("opacity", 0.9)
                put("clips", org.json.JSONArray().apply {
                    put(org.json.JSONObject().apply {
                        put("id", "c1")
                        put("title", "clip_a.mp4")
                        put("startPct", 0.0)
                        put("endPct", 50.0)
                        put("sourceStartMs", 500L)
                        put("sourceDurationMs", 4_000L)
                        put("speed", 1.5)
                        put("isCustomVideo", true)
                        put("videoUri", "/data/user/0/com.rengoku.frameforge/files/frameforge_media/a.mp4")
                    })
                })
            })
        }
        val migrated = storage.deserializeProject(legacyV2Json)
        assertEquals(2, migrated.schemaVersion)
        assertEquals(1, migrated.videoTracks.size)
        val v1 = migrated.videoTracks.first()
        assertEquals("V1", v1.name)
        assertEquals(1, v1.clips.size)
        assertEquals(0L, v1.clips.first().timelineStartMs)
        assertEquals(1_000L, v1.clips.first().durationMs)
        assertEquals(500L, v1.clips.first().sourceStartMs)
        assertEquals(1.5f, v1.clips.first().speed, 0.01f)

        // 2. Schema v3 multi-track + persisted transformed Drawing Sticker round-trip
        var proj = com.example.frameforge.model.NleTimelineEngine.addVideoTrack(migrated)
        assertEquals(3, proj.schemaVersion)
        assertEquals(2, proj.videoTracks.size)
        val v2Id = proj.videoTracks[1].id

        val bmp = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.CYAN)
        }
        val persistedSticker = com.example.frameforge.export.ProjectMediaStore.persistStickerBitmap(
            context = ctx,
            projectId = proj.id,
            stickerId = "st1",
            bitmap = bmp
        )
        assertNotNull("Sticker PNG must persist under filesDir/frameforge_media", persistedSticker)
        assertTrue(com.example.frameforge.export.ProjectMediaStore.isPersistentMediaPath(ctx, persistedSticker!!.absolutePath))

        val stickerClip = com.example.frameforge.model.NleVisualClip(
            id = "st1",
            kind = com.example.frameforge.model.VisualClipKind.DRAWING_STICKER,
            title = "Hero Sticker",
            timelineStartMs = 400L,
            durationMs = 1_200L,
            sourceUri = persistedSticker.absolutePath,
            sourceProjectId = "draw_src_1",
            transform = com.example.frameforge.model.NleTransform(
                xPct = 0.72f,
                yPct = 0.31f,
                scaleX = 0.55f,
                scaleY = 0.55f,
                rotationDeg = 22.5f,
                opacity = 0.82f,
                flipH = true,
                flipV = false
            )
        )
        proj = com.example.frameforge.model.NleTimelineEngine.appendClip(proj, v2Id, stickerClip)
        val roundTripped = storage.deserializeProject(storage.serializeProject(proj))
        assertEquals(3, roundTripped.schemaVersion)
        assertEquals(2, roundTripped.videoTracks.size)
        val restoredSticker = roundTripped.videoTracks[1].clips.first()
        assertEquals(com.example.frameforge.model.VisualClipKind.DRAWING_STICKER, restoredSticker.kind)
        assertEquals("draw_src_1", restoredSticker.sourceProjectId)
        assertEquals(0.72f, restoredSticker.transform.xPct, 0.001f)
        assertEquals(22.5f, restoredSticker.transform.rotationDeg, 0.01f)
        assertEquals(0.82f, restoredSticker.transform.opacity, 0.01f)
        assertTrue(restoredSticker.transform.flipH)
        assertFalse(restoredSticker.transform.flipV)

        // Cleanup on deleteProject
        assertTrue(storage.saveProject(roundTripped))
        assertTrue(storage.deleteProject(roundTripped.id))
        assertFalse(persistedSticker.exists())
    }

    @Test
    fun testNleTimelineEngineSplitTrimMagneticSnapAndSpeed() {
        var proj = com.example.frameforge.model.AnimationProject(
            projectType = com.example.frameforge.model.ProjectType.VIDEO,
            fps = 24,
            totalFrames = 96
        )
        proj = com.example.frameforge.model.NleTimelineEngine.ensureBaseTrack(proj)
        val v1Id = proj.videoTracks.first().id

        proj = com.example.frameforge.model.NleTimelineEngine.appendClip(
            proj,
            v1Id,
            com.example.frameforge.model.NleVisualClip(
                id = "clip1",
                kind = com.example.frameforge.model.VisualClipKind.VIDEO,
                title = "shot1.mp4",
                timelineStartMs = 0L,
                durationMs = 4_000L,
                sourceStartMs = 0L,
                sourceDurationMs = 6_000L,
                speed = 1.0f,
                sourceUri = "/tmp/shot1.mp4"
            )
        )
        val (splitProj, secondId) = com.example.frameforge.model.NleTimelineEngine.splitClipAt(proj, "clip1", 1_500L)
        assertNotNull(secondId)
        val v1Clips = splitProj.videoTracks.first().clips
        assertEquals(2, v1Clips.size)
        assertEquals(1_500L, v1Clips[0].durationMs)
        assertEquals(1_500L, v1Clips[1].timelineStartMs)
        assertEquals(1_500L, v1Clips[1].sourceStartMs)
        assertEquals(2_500L, v1Clips[1].durationMs)

        // Magnetic snap near playhead (2050ms -> snaps cleanly to 2000ms playhead)
        proj = com.example.frameforge.model.NleTimelineEngine.addVideoTrack(splitProj)
        val v2Id = proj.videoTracks[1].id
        proj = com.example.frameforge.model.NleTimelineEngine.appendClip(
            proj,
            v2Id,
            com.example.frameforge.model.NleVisualClip(
                id = "st_snap",
                kind = com.example.frameforge.model.VisualClipKind.DRAWING_STICKER,
                title = "Sticker",
                timelineStartMs = 500L,
                durationMs = 1_000L
            )
        )
        val (movedProj, guideMs) = com.example.frameforge.model.NleTimelineEngine.moveClip(
            project = proj,
            clipId = "st_snap",
            targetTrackId = v2Id,
            requestedStartMs = 2_080L,
            magneticSnap = true,
            playheadMs = 2_000L,
            snapThresholdMs = 150L
        )
        assertEquals(2_000L, guideMs)
        assertEquals(2_000L, movedProj.videoTracks[1].clips.first().timelineStartMs)

        // Trim In + Speed 2.0x
        val trimmed = com.example.frameforge.model.NleTimelineEngine.trimClipIn(movedProj, "clip1", 400L)
        val clip1Trimmed = trimmed.videoTracks[0].clips.first { it.id == "clip1" }
        assertEquals(400L, clip1Trimmed.timelineStartMs)
        assertEquals(400L, clip1Trimmed.sourceStartMs)
        assertEquals(1_100L, clip1Trimmed.durationMs)

        val sped = com.example.frameforge.model.NleTimelineEngine.setClipSpeed(trimmed, "clip1", 2.0f)
        val clip1Sped = sped.videoTracks[0].clips.first { it.id == "clip1" }
        assertEquals(2.0f, clip1Sped.speed, 0.01f)
        assertEquals(550L, clip1Sped.durationMs)
    }

    @Test
    fun testTransformedStickerParityMathAndTimedOverlayWindow() {
        val sticker = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.TRANSPARENT)
            val c = android.graphics.Canvas(this)
            val p = android.graphics.Paint().apply { color = android.graphics.Color.RED }
            c.drawRect(0f, 0f, 100f, 100f, p) // Left half RED, right half TRANSPARENT
        }
        val transform = com.example.frameforge.model.NleTransform(
            xPct = 0.75f,
            yPct = 0.25f,
            scaleX = 0.5f,
            scaleY = 0.5f,
            rotationDeg = 0f,
            opacity = 0.8f,
            flipH = true,
            flipV = false
        )
        val bounds = com.example.frameforge.media.Media3ExportEngine.computeTransformedStickerBounds(
            stickerWidth = 200,
            stickerHeight = 100,
            outWidth = 1920,
            outHeight = 1080,
            transform = transform
        )
        assertEquals(1920f * 0.75f, bounds.centerX(), 1.5f)
        assertEquals(1080f * 0.25f, bounds.centerY(), 1.5f)
        assertEquals(1920f * 0.5f, bounds.width(), 2.0f)

        val rendered = com.example.frameforge.media.Media3ExportEngine.prepareTransformedStickerOverlayBitmap(
            sticker = sticker,
            outWidth = 640,
            outHeight = 360,
            transform = transform
        )
        assertEquals(640, rendered.width)
        assertEquals(360, rendered.height)

        // Verify exact Matrix mapping (flipH maps left-half source pixel (25, 50) to right of center cx=480)
        val matrix = com.example.frameforge.media.Media3ExportEngine.computeStickerTransformMatrix(
            stickerWidth = 200,
            stickerHeight = 100,
            outWidth = 640,
            outHeight = 360,
            transform = transform
        )
        val pts = floatArrayOf(25f, 50f, 175f, 50f)
        matrix.mapPoints(pts)
        assertTrue("Expected flipH to map left source (25,50) right of cx=480, got ${pts[0]}", pts[0] > 480f)
        assertTrue("Expected flipH to map right source (175,50) left of cx=480, got ${pts[2]}", pts[2] < 480f)
        assertEquals(90f, pts[1], 0.5f)

        val timedOverlay = com.example.frameforge.media.TimedStickerBitmapOverlay(
            overlayBitmap = rendered,
            startUs = 1_000_000L,
            endUs = 2_500_000L
        )
        assertEquals(0f, timedOverlay.getOverlaySettings(500_000L).alphaScale, 0.001f)
        assertEquals(1f, timedOverlay.getOverlaySettings(1_500_000L).alphaScale, 0.001f)
        assertEquals(0f, timedOverlay.getOverlaySettings(3_000_000L).alphaScale, 0.001f)

        // MultiTrackPreviewController decoder cap & source time mapping
        val controller = com.example.frameforge.media.MultiTrackPreviewController(maxDecodersOverride = 2)
        assertEquals(2, controller.resolvedDecoderCap())
        val vClip = com.example.frameforge.model.NleVisualClip(
            timelineStartMs = 1_000L,
            durationMs = 2_000L,
            sourceStartMs = 500L,
            sourceDurationMs = 5_000L,
            speed = 2.0f
        )
        assertEquals(1_500L, com.example.frameforge.media.MultiTrackPreviewController.computeSourceTimeMs(vClip, 1_500L))
    }

    @Test
    fun testViewModelCreatesV3VideoProjectAndNleMutations() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.frameforge.viewmodel.StudioViewModel(app)
        vm.createNewProject(
            name = "Pro Video Cut",
            width = 1920,
            height = 1080,
            fps = 30,
            totalFrames = 90,
            projectType = com.example.frameforge.model.ProjectType.VIDEO
        )
        val created = vm.project.value
        assertEquals(3, created.schemaVersion)
        assertEquals(com.example.frameforge.model.ProjectType.VIDEO, created.projectType)
        assertEquals(1, created.videoTracks.size)
        assertEquals("V1", created.videoTracks.first().name)

        vm.addNleVideoTrack()
        assertEquals(2, vm.project.value.videoTracks.size)
        assertEquals("V2", vm.project.value.videoTracks[1].name)

        vm.setTimelinePositionMs(1_500L)
        assertEquals(1_500L, vm.timelinePositionMs.value)
        assertEquals(45, vm.currentFrame.value)
    }

    @Test
    fun testV3AudioTrackSerializationAndRoundTrip() {
        val peaks = listOf(0.05f, 0.42f, 0.88f, 0.25f)
        val audioClip = com.example.frameforge.model.NleAudioClip(
            id = "aud_1",
            title = "voice_take_1.wav",
            audioUri = "file:///tmp/voice_take_1.wav",
            timelineStartMs = 500L,
            durationMs = 2_000L,
            sourceStartMs = 100L,
            sourceDurationMs = 2_400L,
            speed = 1.25f,
            gain = 1.4f,
            fadeInMs = 250L,
            fadeOutMs = 300L,
            isVoiceover = true,
            waveformPeaks = peaks
        )
        val project = com.example.frameforge.model.AnimationProject(
            id = "proj_audio_v3",
            name = "Audio RoundTrip",
            projectType = com.example.frameforge.model.ProjectType.VIDEO,
            schemaVersion = 3,
            fps = 30,
            totalFrames = 90,
            audioTracks = listOf(
                com.example.frameforge.model.NleAudioTrack(
                    id = "track_a1",
                    name = "A1",
                    isMuted = false,
                    isSolo = true,
                    volume = 1.15f,
                    pan = -0.35f,
                    clips = listOf(audioClip)
                )
            )
        )

        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val storage = com.example.frameforge.export.ProjectStorage(ctx)
        val json = storage.serializeProject(project)
        val decoded = storage.deserializeProject(json)

        assertEquals(3, decoded.schemaVersion)
        assertEquals(1, decoded.audioTracks.size)
        val track = decoded.audioTracks.first()
        assertEquals("A1", track.name)
        assertTrue(track.isSolo)
        assertFalse(track.isMuted)
        assertEquals(1.15f, track.volume, 0.001f)
        assertEquals(-0.35f, track.pan, 0.001f)
        assertEquals(1, track.clips.size)
        val c = track.clips.first()
        assertEquals("aud_1", c.id)
        assertEquals(500L, c.timelineStartMs)
        assertEquals(2_000L, c.durationMs)
        assertEquals(1.25f, c.speed, 0.001f)
        assertEquals(1.4f, c.gain, 0.001f)
        assertEquals(250L, c.fadeInMs)
        assertEquals(300L, c.fadeOutMs)
        assertTrue(c.isVoiceover)
        assertEquals(peaks.size, c.waveformPeaks.size)
        assertEquals(0.88f, c.waveformPeaks[2], 0.001f)
    }

    @Test
    fun testNleAudioTimelineSplitTrimMagneticSnapAndSoloMute() {
        var proj = com.example.frameforge.model.AnimationProject(
            projectType = com.example.frameforge.model.ProjectType.VIDEO,
            schemaVersion = 3,
            fps = 30,
            totalFrames = 90,
            videoTracks = listOf(
                com.example.frameforge.model.NleVideoTrack(
                    id = "track_v1",
                    name = "V1",
                    clips = listOf(
                        com.example.frameforge.model.NleVisualClip(
                            id = "vid_anchor",
                            timelineStartMs = 3_000L,
                            durationMs = 1_000L,
                            sourceDurationMs = 1_000L
                        )
                    )
                )
            ),
            audioTracks = listOf(
                com.example.frameforge.model.NleAudioTrack(id = "track_a1", name = "A1", volume = 0.8f)
            )
        )

        proj = com.example.frameforge.model.NleTimelineEngine.addAudioTrack(proj)
        assertEquals(2, proj.audioTracks.size)
        assertEquals("A2", proj.audioTracks[1].name)

        val clip = com.example.frameforge.model.NleAudioClip(
            id = "aud_main",
            title = "score.mp3",
            audioUri = "file:///tmp/score.mp3",
            timelineStartMs = 0L,
            durationMs = 2_000L,
            sourceStartMs = 0L,
            sourceDurationMs = 2_000L
        )
        proj = com.example.frameforge.model.NleTimelineEngine.appendAudioClip(proj, "track_a1", clip)

        // Split at 800 ms
        val (splitProj, secondId) = com.example.frameforge.model.NleTimelineEngine.splitAudioClipAt(proj, "aud_main", 800L)
        assertNotNull(secondId)
        val a1AfterSplit = splitProj.audioTracks.first().clips
        assertEquals(2, a1AfterSplit.size)
        assertEquals(800L, a1AfterSplit[0].durationMs)
        assertEquals(800L, a1AfterSplit[1].timelineStartMs)
        assertEquals(1_200L, a1AfterSplit[1].durationMs)
        assertEquals(800L, a1AfterSplit[1].sourceStartMs)

        // Trim second clip in to 1_000 ms, then move onto A2 near video anchor (3_000 ms) with magnetic snap
        val trimmed = com.example.frameforge.model.NleTimelineEngine.trimAudioClipIn(splitProj, secondId!!, 1_000L)
        val a1Trimmed = trimmed.audioTracks.first().clips[1]
        assertEquals(1_000L, a1Trimmed.timelineStartMs)
        assertEquals(1_000L, a1Trimmed.durationMs)
        assertEquals(1_000L, a1Trimmed.sourceStartMs)

        val a2Id = trimmed.audioTracks[1].id
        val (movedProj, guideMs) = com.example.frameforge.model.NleTimelineEngine.moveAudioClip(
            project = trimmed,
            clipId = secondId,
            targetTrackId = a2Id,
            requestedStartMs = 2_910L,
            magneticSnap = true,
            playheadMs = 0L
        )
        assertEquals(3_000L, guideMs)
        assertEquals(3_000L, movedProj.audioTracks[1].clips.first().timelineStartMs)

        // Solo & Mute gain evaluation
        val mutedProj = com.example.frameforge.model.NleTimelineEngine.toggleAudioTrackMute(movedProj, "track_a1")
        assertEquals(
            0f,
            com.example.frameforge.model.NleTimelineEngine.effectiveAudioTrackGain(
                mutedProj.audioTracks[0],
                mutedProj.audioTracks
            ),
            0.001f
        )
        val soloA2 = com.example.frameforge.model.NleTimelineEngine.toggleAudioTrackSolo(mutedProj, a2Id)
        assertEquals(
            1.0f,
            com.example.frameforge.model.NleTimelineEngine.effectiveAudioTrackGain(
                soloA2.audioTracks[1],
                soloA2.audioTracks
            ),
            0.001f
        )
    }

    @Test
    fun testAudioDspWavHeaderWaveformGainFadeAndMeterBallistics() {
        val tempWav = java.io.File.createTempFile("ff_silence_", ".wav")
        try {
            com.example.frameforge.audio.WavHeader.writeSilenceWav(
                targetFile = tempWav,
                durationMs = 500L,
                sampleRate = 44100,
                channels = 2
            )
            // Verify RIFF/WAVE header + size patching
            val raf = java.io.RandomAccessFile(tempWav, "rw")
            raf.use { f ->
                val hdr = ByteArray(com.example.frameforge.audio.WavHeader.HEADER_BYTES)
                f.readFully(hdr)
                assertEquals("RIFF", String(hdr, 0, 4))
                assertEquals("WAVE", String(hdr, 8, 4))
                val expectedDataBytes = 22050 * 2 * 2
                assertEquals(44L + expectedDataBytes, tempWav.length())
                com.example.frameforge.audio.WavHeader.patchSizes(f, 1234)
                f.seek(4)
                val b = ByteArray(4)
                f.readFully(b)
                val riffSize = (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8) or
                    ((b[2].toInt() and 0xFF) shl 16) or ((b[3].toInt() and 0xFF) shl 24)
                assertEquals(36 + 1234, riffSize)
            }
        } finally {
            tempWav.delete()
        }

        // WaveformPeaks.fromPcm
        val pcm = ShortArray(40) { idx ->
            when {
                idx < 10 -> 0
                idx < 20 -> 16384
                idx < 30 -> (-32768).toShort()
                else -> 8192
            }
        }
        val peaks = com.example.frameforge.audio.WaveformPeaks.fromPcm(pcm, channels = 1, count = 4)
        assertEquals(4, peaks.size)
        assertEquals(0f, peaks[0], 0.001f)
        assertEquals(0.5f, peaks[1], 0.01f)
        assertEquals(1.0f, peaks[2], 0.001f)
        assertEquals(0.25f, peaks[3], 0.01f)

        // GainFadeAudioProcessor constant-power curve & queueInput scaling
        val envStart = com.example.frameforge.audio.GainFadeAudioProcessor.computeEnvelopeGain(0L, 1_000L, 200L, 200L)
        val envMidFade = com.example.frameforge.audio.GainFadeAudioProcessor.computeEnvelopeGain(100L, 1_000L, 200L, 200L)
        val envFlat = com.example.frameforge.audio.GainFadeAudioProcessor.computeEnvelopeGain(500L, 1_000L, 200L, 200L)
        val envEnd = com.example.frameforge.audio.GainFadeAudioProcessor.computeEnvelopeGain(1_000L, 1_000L, 200L, 200L)
        assertEquals(0f, envStart, 0.001f)
        assertEquals(kotlin.math.sin(kotlin.math.PI / 4.0).toFloat(), envMidFade, 0.01f)
        assertEquals(1.0f, envFlat, 0.001f)
        assertEquals(0f, envEnd, 0.001f)

        val proc = com.example.frameforge.audio.GainFadeAudioProcessor(
            clipDurationMs = 1_000L,
            clipGain = 0.5f,
            trackVolume = 1.0f,
            fadeInMs = 0L,
            fadeOutMs = 0L,
            pan = 0.0f
        )
        val fmt = androidx.media3.common.audio.AudioProcessor.AudioFormat(44100, 2, androidx.media3.common.C.ENCODING_PCM_16BIT)
        proc.configure(fmt)
        proc.flush()
        val inBuf = java.nio.ByteBuffer.allocateDirect(8).order(java.nio.ByteOrder.nativeOrder())
        inBuf.putShort(20000)
        inBuf.putShort(-10000)
        inBuf.putShort(12000)
        inBuf.putShort(0)
        inBuf.flip()
        proc.queueInput(inBuf)
        val outBuf = proc.output.order(java.nio.ByteOrder.nativeOrder())
        assertEquals(10000, outBuf.short.toInt())
        assertEquals(-5000, outBuf.short.toInt())

        // MeterBallistics attack, hold, release, and clip lamp
        val meter = com.example.frameforge.audio.MeterBallistics()
        meter.update(peak = 1.0f, dtSec = 0.016)
        assertTrue(meter.clipped)
        assertEquals(0.0, meter.db, 0.2)
        meter.update(peak = 0.0f, dtSec = 0.5)
        assertTrue(meter.db < -10.0)
        assertEquals(0.0, meter.holdDb, 0.2) // 1.5s hold still active
        assertTrue(meter.clipped) // 2.0s clip lamp still active
        meter.update(peak = 0.0f, dtSec = 2.0)
        assertFalse(meter.clipped)
    }

    @Test
    fun testViewModelAudioActionsAndExportRouterAudioRouting() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.frameforge.viewmodel.StudioViewModel(app)
        vm.createNewProject(
            name = "Audio Timeline Edit",
            width = 1920,
            height = 1080,
            fps = 30,
            totalFrames = 90,
            projectType = com.example.frameforge.model.ProjectType.VIDEO
        )
        assertEquals(1, vm.project.value.audioTracks.size)
        assertEquals("A1", vm.project.value.audioTracks.first().name)

        vm.addNleAudioTrack()
        assertEquals(2, vm.project.value.audioTracks.size)
        val a2 = vm.project.value.audioTracks[1]
        vm.setAudioTrackVolume(a2.id, 1.35f)
        vm.setAudioTrackPan(a2.id, -0.45f)
        vm.toggleAudioSolo(a2.id)
        val updatedA2 = vm.project.value.audioTracks[1]
        assertEquals(1.35f, updatedA2.volume, 0.01f)
        assertEquals(-0.45f, updatedA2.pan, 0.01f)
        assertTrue(updatedA2.isSolo)

        val clip = com.example.frameforge.model.NleAudioClip(
            id = "aud_test_1",
            title = "Voiceover.wav",
            audioUri = "file:///tmp/vo.wav",
            timelineStartMs = 250L,
            durationMs = 2_000L,
            sourceStartMs = 100L,
            sourceDurationMs = 3_000L,
            speed = 1.5f,
            fadeInMs = 150L,
            fadeOutMs = 200L,
            isVoiceover = true
        )
        assertEquals(
            1_000L,
            com.example.frameforge.media.MultiTrackPreviewController.computeAudioSourceTimeMs(clip, 850L)
        )

        val withClip = com.example.frameforge.model.NleTimelineEngine.appendAudioClip(vm.project.value, a2.id, clip)
        assertTrue(
            com.example.frameforge.media.ExportRouter.shouldUseMedia3VideoExport(
                project = withClip,
                useMedia3Export = true
            )
        )
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun testScanlineFillEngineAndCloseGapBridging() {
        val w = 120
        val h = 120
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)
        val canvas = android.graphics.Canvas(bmp)
        val ink = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            strokeWidth = 3f
            style = android.graphics.Paint.Style.STROKE
            isAntiAlias = false
        }
        // Draw box from (30,30) to (90,90) with a 3px pinhole gap on the right wall at y=58..60
        canvas.drawLine(30f, 30f, 90f, 30f, ink)
        canvas.drawLine(30f, 90f, 90f, 90f, ink)
        canvas.drawLine(30f, 30f, 30f, 90f, ink)
        canvas.drawLine(90f, 30f, 90f, 57f, ink)
        canvas.drawLine(90f, 61f, 90f, 90f, ink)

        // Without Close-Gap (0px), fill leaks outside the box into (10,10)
        val leakedRects = com.example.frameforge.painting.ScanlineFillEngine.computeFillRects(
            referenceBitmap = bmp,
            seedX = 60,
            seedY = 60,
            fillColor = android.graphics.Color.RED,
            tolerance = 24,
            closeGapPx = 0
        )
        assertTrue(leakedRects.any { it.left <= 10 && it.top <= 10 })

        // With Close-Gap = 3px, fill stays strictly bounded inside [30..90] and never touches (10,10)
        val sealedRects = com.example.frameforge.painting.ScanlineFillEngine.computeFillRects(
            referenceBitmap = bmp,
            seedX = 60,
            seedY = 60,
            fillColor = android.graphics.Color.RED,
            tolerance = 24,
            closeGapPx = 3
        )
        assertTrue("Close-Gap fill should produce non-empty FillRects", sealedRects.isNotEmpty())
        assertTrue(sealedRects.all { it.left >= 29 && it.right <= 92 && it.top >= 29 && it.bottom <= 92 })
        bmp.recycle()
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun testLayerIsolationPreventsEraserBleedAndHonorsAlphaLock() {
        val layer0 = AnimationLayer(id = "l0", name = "Base", isVisible = true)
        val layer1 = AnimationLayer(id = "l1", name = "Top", isVisible = true, isAlphaLocked = true)

        val baseFill = DrawingStroke(
            points = listOf(StrokePoint(0f, 0f)),
            colorArgb = android.graphics.Color.BLUE,
            toolType = ToolType.FILL,
            size = 1f,
            fillRects = listOf(com.example.frameforge.model.FillRect(0, 0, 100, 100))
        )
        val topPaint = DrawingStroke(
            points = listOf(StrokePoint(20f, 50f), StrokePoint(80f, 50f)),
            colorArgb = android.graphics.Color.RED,
            toolType = ToolType.PEN,
            size = 20f
        )
        val topEraseCenter = DrawingStroke(
            points = listOf(StrokePoint(50f, 40f), StrokePoint(50f, 60f)),
            colorArgb = android.graphics.Color.TRANSPARENT,
            toolType = ToolType.ERASER,
            size = 12f
        )
        // Alpha-clipped stroke spanning across the entire top layer (0..100, y=50)
        val clippedGreen = DrawingStroke(
            points = listOf(StrokePoint(5f, 50f), StrokePoint(95f, 50f)),
            colorArgb = android.graphics.Color.GREEN,
            toolType = ToolType.PEN,
            size = 10f,
            isAlphaClipped = true
        )

        val out = DrawingEngine.compositeFrame(
            width = 100,
            height = 100,
            frameIndex = 0,
            layers = listOf(layer0, layer1),
            cels = listOf(
                DrawingCel(frameIndex = 0, layerId = "l0", strokes = listOf(baseFill)),
                DrawingCel(frameIndex = 0, layerId = "l1", strokes = listOf(topPaint, topEraseCenter, clippedGreen))
            ),
            backgroundColor = android.graphics.Color.WHITE
        )

        // Erased spot on Layer 1 at (50,50) MUST reveal Layer 0 BLUE — NOT punch a black/white hole!
        assertEquals(android.graphics.Color.BLUE, out.getPixel(50, 50))
        // Alpha-clipped Green stroke painted on Layer 1 MUST land on Red pixels (e.g. (30,50))
        assertEquals(android.graphics.Color.GREEN, out.getPixel(30, 50))
        // Alpha-clipped Green stroke MUST NOT spill outside Layer 1's alpha at (8,50) — Layer 0 BLUE remains!
        assertEquals(android.graphics.Color.BLUE, out.getPixel(8, 50))
        out.recycle()
    }

    @Test
    fun testSandwichPolicyAndLayerSandwichCacheInvalidation() {
        val l0 = AnimationLayer(id = "l0", name = "L0", blendMode = BlendModeType.NORMAL)
        val l1 = AnimationLayer(id = "l1", name = "L1", blendMode = BlendModeType.NORMAL)
        val l2 = AnimationLayer(id = "l2", name = "L2", blendMode = BlendModeType.MULTIPLY)

        assertTrue(com.example.frameforge.painting.SandwichPolicy.aboveIsCacheable(listOf(l0, l1, l2.copy(blendMode = BlendModeType.NORMAL)), 0))
        assertFalse(com.example.frameforge.painting.SandwichPolicy.aboveIsCacheable(listOf(l0, l1, l2), 0))

        assertEquals(
            com.example.frameforge.painting.SandwichPolicy.Stale.NEITHER,
            com.example.frameforge.painting.SandwichPolicy.stale(
                com.example.frameforge.painting.SandwichPolicy.Op.StrokeCommit,
                activeIndex = 1
            )
        )
        assertEquals(
            com.example.frameforge.painting.SandwichPolicy.Stale.BELOW,
            com.example.frameforge.painting.SandwichPolicy.stale(
                com.example.frameforge.painting.SandwichPolicy.Op.Add,
                activeIndex = 1
            )
        )
        assertEquals(
            com.example.frameforge.painting.SandwichPolicy.Stale.BOTH,
            com.example.frameforge.painting.SandwichPolicy.stale(
                com.example.frameforge.painting.SandwichPolicy.Op.Select(2),
                activeIndex = 1
            )
        )
    }

    @Test
    fun testStylusToolPolicyAndRotationSnapHysteresis() {
        assertEquals(
            com.example.frameforge.engine.TemporaryToolTarget.ERASER,
            com.example.frameforge.engine.StylusToolPolicy.resolve(
                toolType = android.view.MotionEvent.TOOL_TYPE_ERASER,
                buttonState = android.view.MotionEvent.BUTTON_STYLUS_PRIMARY,
                penButtonAction = com.example.frameforge.engine.PenButtonAction.EYEDROPPER
            )
        )
        assertEquals(
            com.example.frameforge.engine.TemporaryToolTarget.EYEDROPPER,
            com.example.frameforge.engine.StylusToolPolicy.resolve(
                toolType = android.view.MotionEvent.TOOL_TYPE_STYLUS,
                buttonState = android.view.MotionEvent.BUTTON_STYLUS_PRIMARY,
                penButtonAction = com.example.frameforge.engine.PenButtonAction.EYEDROPPER
            )
        )
        assertNull(
            com.example.frameforge.engine.StylusToolPolicy.resolve(
                toolType = android.view.MotionEvent.TOOL_TYPE_FINGER,
                buttonState = android.view.MotionEvent.BUTTON_STYLUS_PRIMARY,
                penButtonAction = com.example.frameforge.engine.PenButtonAction.ERASER
            )
        )

        val snap = com.example.frameforge.engine.RotationSnap(snapRightAngles = true)
        assertEquals(0f, snap.update(2.4f), 0.001f)
        assertTrue(snap.justEntered)
        assertTrue(snap.isSnapped)
        // Within 5° exit band: remains snapped without re-triggering entry haptic
        assertEquals(0f, snap.update(4.3f), 0.001f)
        assertFalse(snap.justEntered)
        assertTrue(snap.isSnapped)
        // Beyond 5°: releases cleanly
        assertEquals(6.2f, snap.update(6.2f), 0.001f)
        assertFalse(snap.isSnapped)
        // 90° snap
        assertEquals(90f, snap.update(88.5f), 0.001f)
    }

    @Test
    fun testSymmetryMathCelUndoAndFillSerializationRoundTrip() {
        val base = DrawingStroke(
            id = "s1",
            points = listOf(StrokePoint(100f, 200f), StrokePoint(150f, 250f)),
            colorArgb = android.graphics.Color.MAGENTA,
            toolType = ToolType.PEN,
            size = 8f,
            isAlphaClipped = true,
            fillRects = listOf(com.example.frameforge.model.FillRect(10, 20, 40, 60))
        )

        val quad = com.example.frameforge.painting.SymmetryMath.generateMirroredStrokes(
            base = base,
            docWidth = 1000,
            docHeight = 1000,
            mode = com.example.frameforge.model.SymmetryMode.QUADRANT
        )
        assertEquals(4, quad.size)
        assertEquals(900f, quad[1].points[0].x, 0.01f)
        assertEquals(800f, quad[2].points[0].y, 0.01f)

        val radial = com.example.frameforge.painting.SymmetryMath.generateMirroredStrokes(
            base = base,
            docWidth = 1000,
            docHeight = 1000,
            mode = com.example.frameforge.model.SymmetryMode.RADIAL_6
        )
        assertEquals(6, radial.size)

        // Cel-scoped Undo/Redo + Storage Round-trip
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.frameforge.viewmodel.StudioViewModel(app)
        vm.createNewProject("Paint Roundtrip", 1280, 720, 24, 12, ProjectType.DRAW)
        vm.setSymmetryMode(com.example.frameforge.model.SymmetryMode.VERTICAL)
        vm.startStroke(100f, 100f, 0.8f)
        vm.updateStroke(180f, 160f, 0.9f)
        vm.finishStroke()

        val layerId = vm.activeLayerId.value
        val celAfterStroke = vm.project.value.cels.find { it.frameIndex == 0 && it.layerId == layerId }
        assertEquals(2, celAfterStroke?.strokes?.size)
        assertTrue(vm.canUndoFlow.value)

        vm.undo()
        val celAfterUndo = vm.project.value.cels.find { it.frameIndex == 0 && it.layerId == layerId }
        assertEquals(0, celAfterUndo?.strokes?.size ?: 0)
        assertTrue(vm.canRedoFlow.value)

        vm.redo()
        assertEquals(2, vm.project.value.cels.find { it.frameIndex == 0 && it.layerId == layerId }?.strokes?.size)

        // Persist FillRect + isAlphaClipped round-trip
        val storage = ProjectStorage(app)
        val fillProj = vm.project.value.copy(
            cels = listOf(DrawingCel(frameIndex = 0, layerId = layerId, strokes = listOf(base)))
        )
        val json = storage.serializeProject(fillProj)
        val loaded = storage.deserializeProject(json)
        val loadedStroke = loaded.cels.first().strokes.first()
        assertTrue(loadedStroke.isAlphaClipped)
        assertEquals(1, loadedStroke.fillRects.size)
        assertEquals(com.example.frameforge.model.FillRect(10, 20, 40, 60), loadedStroke.fillRects.first())
    }

    @Test
    fun testColorMathHsvHexAndHarmonies() {
        val coral = androidx.compose.ui.graphics.Color(0xFFE87148)
        val hex = com.example.frameforge.ui.components.ColorMath.formatHex(coral)
        assertEquals("#E87148", hex)
        val parsed = com.example.frameforge.ui.components.ColorMath.parseHex(hex)
        assertNotNull(parsed)
        assertEquals(coral.toArgb(), parsed!!.toArgb())

        val hsv = com.example.frameforge.ui.components.ColorMath.toHsv(coral)
        val roundTrip = com.example.frameforge.ui.components.ColorMath.fromHsv(hsv.hue, hsv.saturation, hsv.value)
        assertEquals(coral.toArgb(), roundTrip.toArgb())

        val triadic = com.example.frameforge.ui.components.ColorMath.computeHarmony(
            coral,
            com.example.frameforge.ui.components.ColorMath.HarmonyRule.TRIADIC
        )
        assertEquals(3, triadic.size)
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun testLayerSandwichCacheBufferModeMaxAndEyedropper() {
        val lBelow = AnimationLayer(id = "l0", name = "Below", isVisible = true)
        val lActive = AnimationLayer(id = "l1", name = "Active", isVisible = true)
        val lAbove = AnimationLayer(id = "l2", name = "Above", isVisible = true)

        val proj = com.example.frameforge.model.AnimationProject(
            canvasWidth = 100,
            canvasHeight = 100,
            backgroundPreset = com.example.frameforge.model.CanvasBackgroundPreset.PURE_WHITE,
            backgroundColorArgb = 0xFFFFFFFFL,
            layers = listOf(lBelow, lActive, lAbove),
            cels = listOf(
                DrawingCel(
                    frameIndex = 0,
                    layerId = "l0",
                    strokes = listOf(
                        DrawingStroke(
                            points = listOf(StrokePoint(0f, 0f)),
                            colorArgb = android.graphics.Color.BLUE,
                            toolType = ToolType.FILL,
                            size = 1f,
                            fillRects = listOf(com.example.frameforge.model.FillRect(0, 0, 100, 100))
                        )
                    )
                ),
                DrawingCel(
                    frameIndex = 0,
                    layerId = "l1",
                    strokes = listOf(
                        DrawingStroke(
                            points = listOf(StrokePoint(20f, 50f), StrokePoint(80f, 50f)),
                            colorArgb = android.graphics.Color.RED,
                            toolType = ToolType.PEN,
                            size = 24f
                        )
                    )
                )
            )
        )

        val cache = com.example.frameforge.painting.LayerSandwichCache(maxCacheLongEdge = 256)
        try {
            // Live eraser stroke over active layer must reveal BLUE below, never punch black hole
            val liveEraser = DrawingStroke(
                points = listOf(StrokePoint(50f, 40f), StrokePoint(50f, 60f)),
                colorArgb = android.graphics.Color.TRANSPARENT,
                toolType = ToolType.ERASER,
                size = 12f
            )
            val out = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            cache.drawCompositedLayers(
                targetCanvas = canvas,
                project = proj,
                currentFrame = 0,
                activeLayerId = "l1",
                liveStrokes = listOf(liveEraser),
                backgroundFillArgb = android.graphics.Color.WHITE
            )
            assertEquals(android.graphics.Color.BLUE, out.getPixel(50, 50))
            assertEquals(android.graphics.Color.RED, out.getPixel(30, 50))

            // Eyedropper composite color sampling
            val sampledRed = cache.sampleCompositeColor(proj, 0, "l1", 30f, 50f, android.graphics.Color.WHITE)
            assertEquals(android.graphics.Color.RED, sampledRed)
            out.recycle()
        } finally {
            cache.release()
        }
    }
}

