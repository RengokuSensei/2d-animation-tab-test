package com.example.frameforge.ui.painting

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.cinema.ColorGradingState
import com.example.frameforge.cinema.ShiftAndTraceState
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.engine.PenButtonAction
import com.example.frameforge.engine.RotationSnap
import com.example.frameforge.engine.StylusPalmFilter
import com.example.frameforge.engine.StylusToolPolicy
import com.example.frameforge.engine.TemporaryToolTarget
import com.example.frameforge.engine.VideoFrameCache
import com.example.frameforge.media.ExoPlayerVideoRenderer
import com.example.frameforge.media.IVideoRenderer
import com.example.frameforge.media.Media3VideoSurfaceLayer
import com.example.frameforge.media.VideoPrepareState
import com.example.frameforge.media.VideoStageSurfaceParams
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.CanvasBackgroundPreset
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.OnionSkinConfig
import com.example.frameforge.model.PalmRejectionMode
import com.example.frameforge.model.PressureCurve
import com.example.frameforge.model.StrokePoint
import com.example.frameforge.model.SymmetryMode
import com.example.frameforge.model.ToolType
import com.example.frameforge.painting.LayerSandwichCache
import com.example.frameforge.painting.SymmetryMath
import com.example.frameforge.ui.a2.CanvasPaperPreset
import com.example.frameforge.ui.a2.FingerTouchMode
import com.example.frameforge.ui.a2.GridType
import com.example.frameforge.ui.a2.GuideType
import com.example.frameforge.ui.components.PipetteLoupeOverlay
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Full-bleed hardware-accelerated 2D Painting & Cel Canvas for Milestone UI-3.
 * Backed by [LayerSandwichCache] (O(1) 3-blit live rendering, isolated Eraser/Alpha-Lock,
 * BufferMode.Max live stroke buffering) + StylusToolPolicy + RotationSnap + Multi-Touch Undo/Redo
 * + PipetteLoupeOverlay + Symmetry Mirror axes.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PaintingCanvasView(
    project: AnimationProject,
    currentFrame: Int,
    activeLayerId: String,
    isPlaying: Boolean,
    videoRenderer: IVideoRenderer = ExoPlayerVideoRenderer.shared,
    currentTool: ToolType,
    currentColor: Color,
    currentStroke: DrawingStroke?,
    onionSkinConfig: OnionSkinConfig,
    symmetryMode: SymmetryMode,
    isCanvasLocked: Boolean,
    paperPreset: CanvasPaperPreset,
    isGridEnabled: Boolean,
    gridType: GridType,
    isGuideEnabled: Boolean,
    guideType: GuideType,
    isMeasureEnabled: Boolean,
    palmRejectionMode: PalmRejectionMode,
    fingerTouchMode: FingerTouchMode,
    pressureCurve: PressureCurve,
    penButtonAction: PenButtonAction,
    snapRightAngles: Boolean,
    colorGradingState: ColorGradingState = ColorGradingState(),
    shiftAndTraceState: ShiftAndTraceState = ShiftAndTraceState(),
    stagedPhotoBitmap: Bitmap? = null,
    photoOpacity: Float = 0.85f,
    photoFlipH: Boolean = false,
    photoFlipV: Boolean = false,
    resetViewportSignal: Int = 0,
    onStartStroke: (x: Float, y: Float, pressure: Float, overrideTool: ToolType?) -> Unit,
    onUpdateStrokeBatch: (List<StrokePoint>) -> Unit,
    onFinishStroke: () -> Unit,
    onCancelStroke: () -> Unit,
    onFloodFill: (x: Float, y: Float) -> Unit,
    onPickEyedropperColor: (Color) -> Unit,
    onTwoFingerUndo: () -> Unit,
    onThreeFingerRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current

    var scale by remember { mutableFloatStateOf(1.0f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var rotationAngle by remember { mutableFloatStateOf(0f) }

    val rotationSnap = remember { RotationSnap(snapRightAngles = snapRightAngles) }
    LaunchedEffect(snapRightAngles) {
        rotationSnap.snapRightAngles = snapRightAngles
    }

    val sandwichCache = remember { LayerSandwichCache(maxCacheLongEdge = 1920) }
    DisposableEffect(Unit) {
        onDispose { sandwichCache.release() }
    }

    var isPinching by remember { mutableStateOf(false) }
    var initialDist by remember { mutableFloatStateOf(0f) }
    var initialScale by remember { mutableFloatStateOf(1f) }
    var initialAngleDeg by remember { mutableFloatStateOf(0f) }
    var initialRotationBase by remember { mutableFloatStateOf(0f) }
    var prevMidX by remember { mutableFloatStateOf(0f) }
    var prevMidY by remember { mutableFloatStateOf(0f) }

    var isFingerPanning by remember { mutableStateOf(false) }
    var prevPanX by remember { mutableFloatStateOf(0f) }
    var prevPanY by remember { mutableFloatStateOf(0f) }

    var isStylusStrokeInProgress by remember { mutableStateOf(false) }
    var isStylusHovering by remember { mutableStateOf(false) }
    var lastStylusHoverMs by remember { mutableLongStateOf(0L) }

    // Multi-finger quick tap tracking (2-finger Undo / 3-finger Redo)
    var multiTapMaxPointers by remember { mutableIntStateOf(0) }
    var multiTapStartMs by remember { mutableLongStateOf(0L) }
    var multiTapMovedBeyondThreshold by remember { mutableStateOf(false) }
    var multiTapStartMidX by remember { mutableFloatStateOf(0f) }
    var multiTapStartMidY by remember { mutableFloatStateOf(0f) }

    // Eyedropper / long-press Pipette Loupe state
    var isPipetteActive by remember { mutableStateOf(false) }
    var pipetteScreenPos by remember { mutableStateOf(Offset.Zero) }
    var pipetteSampledColor by remember { mutableStateOf(currentColor) }
    var pipettePreviousColor by remember { mutableStateOf(currentColor) }
    val longPressHandler = remember { Handler(Looper.getMainLooper()) }
    var pendingLongPressRunnable by remember { mutableStateOf<Runnable?>(null) }

    fun cancelLongPressCheck() {
        pendingLongPressRunnable?.let { longPressHandler.removeCallbacks(it) }
        pendingLongPressRunnable = null
    }

    fun mapPressure(raw: Float): Float {
        val p = raw.coerceIn(0.05f, 1.0f)
        return when (pressureCurve) {
            PressureCurve.LINEAR -> p
            PressureCurve.SOFT -> kotlin.math.sqrt(p)
            PressureCurve.HARD -> p * p
            PressureCurve.EXPONENTIAL -> 3f * p * p - 2f * p * p * p
        }
    }

    LaunchedEffect(resetViewportSignal) {
        if (resetViewportSignal > 0) {
            scale = 1.0f
            offsetX = 0f
            offsetY = 0f
            rotationAngle = 0f
            rotationSnap.reset()
        }
    }

    val videoDecodeRevision by VideoFrameCache.decodeRevision.collectAsState()
    val prepareState by videoRenderer.prepareState.collectAsState()
    val gpuDecodeRevision by videoRenderer.frameRevision.collectAsState()
    val activeVideoClip = remember(project.videoTrack, currentFrame, project.totalFrames) {
        videoRenderer.resolveActiveClip(currentFrame, project.totalFrames, project.videoTrack)
    }
    val isUnderlayVideo = project.videoTrack.isUnderlay && project.videoTrack.pipTransform.isUnderlayMode
    val useGpuSurfacePreview = activeVideoClip != null &&
        videoRenderer is ExoPlayerVideoRenderer &&
        prepareState != VideoPrepareState.ERROR

    LaunchedEffect(
        activeVideoClip,
        currentFrame,
        project.totalFrames,
        project.fps,
        project.videoTrack.isEnabled,
        project.videoTrack.pipTransform.isVisible,
        isPlaying
    ) {
        videoRenderer.syncTimelineState(
            context = context,
            track = project.videoTrack,
            frameIndex = currentFrame,
            totalFrames = project.totalFrames,
            fps = project.fps,
            isPlaying = isPlaying
        )
    }

    DisposableEffect(videoRenderer) {
        onDispose { videoRenderer.release() }
    }

    val gpuVideoLayer = remember(videoRenderer) {
        movableContentOf<VideoStageSurfaceParams> { params ->
            (videoRenderer as? ExoPlayerVideoRenderer)?.let { exoRenderer ->
                Media3VideoSurfaceLayer(renderer = exoRenderer, params = params)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(StudioTheme.ObsidianBg)
            .testTag("painting_canvas_viewport")
    ) {
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }

        fun screenToDoc(screenX: Float, screenY: Float): Offset {
            val cx = containerWidthPx / 2f + offsetX
            val cy = containerHeightPx / 2f + offsetY
            val dx = screenX - cx
            val dy = screenY - cy
            val rad = Math.toRadians(-rotationAngle.toDouble())
            val rx = (dx * cos(rad) - dy * sin(rad)).toFloat()
            val ry = (dx * sin(rad) + dy * cos(rad)).toFloat()
            val docX = rx / scale + project.canvasWidth / 2f
            val docY = ry / scale + project.canvasHeight / 2f
            return Offset(docX, docY)
        }

        val resolvedPaperArgb: Int? = remember(
            project.backgroundPreset,
            project.backgroundColorArgb,
            paperPreset,
            useGpuSurfacePreview,
            isUnderlayVideo
        ) {
            if (useGpuSurfacePreview && isUnderlayVideo) null
            else if (project.backgroundPreset == CanvasBackgroundPreset.TRANSPARENT) null
            else if (paperPreset != CanvasPaperPreset.HEAVYWEIGHT) {
                android.graphics.Color.argb(
                    (paperPreset.color.alpha * 255).roundToInt(),
                    (paperPreset.color.red * 255).roundToInt(),
                    (paperPreset.color.green * 255).roundToInt(),
                    (paperPreset.color.blue * 255).roundToInt()
                )
            } else {
                project.backgroundColorArgb.toInt()
            }
        }

        fun sampleAtScreen(screenX: Float, screenY: Float) {
            val docPt = screenToDoc(screenX, screenY)
            val sampled = sandwichCache.sampleCompositeColor(
                project = project,
                currentFrame = currentFrame,
                activeLayerId = activeLayerId,
                docX = docPt.x,
                docY = docPt.y,
                backgroundFillArgb = resolvedPaperArgb
            )
            if (sampled != null) {
                pipetteSampledColor = Color(sampled)
            }
        }

        if (useGpuSurfacePreview && activeVideoClip != null) {
            gpuVideoLayer(
                VideoStageSurfaceParams(
                    activeClip = activeVideoClip,
                    track = project.videoTrack,
                    docWidth = project.canvasWidth,
                    docHeight = project.canvasHeight,
                    containerWidthPx = containerWidthPx,
                    containerHeightPx = containerHeightPx,
                    scale = scale,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    rotationAngle = rotationAngle,
                    isUnderlay = isUnderlayVideo
                )
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val stylusPresent = event.changes.any {
                                it.type == PointerType.Stylus || it.type == PointerType.Eraser
                            }
                            if (stylusPresent) {
                                lastStylusHoverMs = System.currentTimeMillis()
                                isStylusHovering = event.type != PointerEventType.Exit
                            }
                        }
                    }
                }
                .pointerInteropFilter { motionEvent ->
                    val sinceHoverMs = if (lastStylusHoverMs > 0L) {
                        System.currentTimeMillis() - lastStylusHoverMs
                    } else Long.MAX_VALUE

                    val decision = StylusPalmFilter.evaluateMotionEvent(
                        motionEvent = motionEvent,
                        palmRejectionMode = palmRejectionMode,
                        fingerTouchMode = fingerTouchMode,
                        isStylusStrokeInProgress = isStylusStrokeInProgress,
                        isStylusHovering = isStylusHovering,
                        millisSinceLastStylusHover = sinceHoverMs
                    )
                    val activeIdx = decision.activePointerIndex
                        .coerceIn(0, (motionEvent.pointerCount - 1).coerceAtLeast(0))
                    val activePtrTool = motionEvent.getToolType(activeIdx)
                    val isStylus = decision.isStylus
                    val reject = decision.shouldRejectDraw
                    val activeX = motionEvent.getX(activeIdx)
                    val activeY = motionEvent.getY(activeIdx)
                    val activePressure = motionEvent.getPressure(activeIdx)

                    // Check Stylus Tail Eraser or Barrel Button override (BangniDraw StylusToolPolicy)
                    val tempStylusOverride = StylusToolPolicy.resolve(
                        toolType = activePtrTool,
                        buttonState = motionEvent.buttonState,
                        penButtonAction = penButtonAction
                    )

                    // Handle Active Pipette Loupe drag/release
                    if (isPipetteActive) {
                        when (motionEvent.actionMasked) {
                            MotionEvent.ACTION_MOVE -> {
                                pipetteScreenPos = Offset(activeX, activeY)
                                sampleAtScreen(activeX, activeY)
                                return@pointerInteropFilter true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                                if (motionEvent.actionMasked != MotionEvent.ACTION_CANCEL) {
                                    onPickEyedropperColor(pipetteSampledColor)
                                }
                                isPipetteActive = false
                                isStylusStrokeInProgress = false
                                return@pointerInteropFilter true
                            }
                        }
                    }

                    // Multi-Finger Gestures (Pinch + Rotate + Pan + 2/3-finger Tap Undo/Redo)
                    if (decision.allowTwoFingerPinch) {
                        cancelLongPressCheck()
                        if (isStylusStrokeInProgress) {
                            onCancelStroke()
                            isStylusStrokeInProgress = false
                        }
                        val p0x = motionEvent.getX(0)
                        val p0y = motionEvent.getY(0)
                        val p1x = motionEvent.getX(1)
                        val p1y = motionEvent.getY(1)
                        val dist = hypot(p1x - p0x, p1y - p0y)
                        val midX = (p0x + p1x) / 2f
                        val midY = (p0y + p1y) / 2f
                        val angleDeg = Math.toDegrees(atan2((p1y - p0y).toDouble(), (p1x - p0x).toDouble())).toFloat()

                        if (motionEvent.actionMasked == MotionEvent.ACTION_POINTER_DOWN || !isPinching) {
                            isPinching = true
                            initialDist = dist
                            initialScale = scale
                            initialAngleDeg = angleDeg
                            initialRotationBase = rotationAngle
                            prevMidX = midX
                            prevMidY = midY

                            if (multiTapMaxPointers == 0) {
                                multiTapStartMs = System.currentTimeMillis()
                                multiTapStartMidX = midX
                                multiTapStartMidY = midY
                                multiTapMovedBeyondThreshold = false
                            }
                            multiTapMaxPointers = maxOf(multiTapMaxPointers, motionEvent.pointerCount)
                        } else if (motionEvent.actionMasked == MotionEvent.ACTION_MOVE) {
                            if (hypot(midX - multiTapStartMidX, midY - multiTapStartMidY) > 18f ||
                                kotlin.math.abs(dist - initialDist) > 18f
                            ) {
                                multiTapMovedBeyondThreshold = true
                            }
                            if (!isCanvasLocked && multiTapMovedBeyondThreshold) {
                                if (initialDist > 12f && dist > 12f) {
                                    scale = (initialScale * (dist / initialDist)).coerceIn(0.15f, 12.0f)
                                }
                                val deltaDeg = angleDeg - initialAngleDeg
                                val snapped = rotationSnap.update(initialRotationBase + deltaDeg)
                                if (rotationSnap.justEntered) {
                                    hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                rotationAngle = snapped
                                offsetX += (midX - prevMidX)
                                offsetY += (midY - prevMidY)
                            }
                            prevMidX = midX
                            prevMidY = midY
                        }
                        if (motionEvent.actionMasked == MotionEvent.ACTION_POINTER_UP ||
                            motionEvent.actionMasked == MotionEvent.ACTION_UP
                        ) {
                            if (motionEvent.pointerCount <= 2) {
                                val elapsed = System.currentTimeMillis() - multiTapStartMs
                                if (!multiTapMovedBeyondThreshold && elapsed < 260L) {
                                    if (multiTapMaxPointers >= 3) {
                                        onThreeFingerRedo()
                                    } else if (multiTapMaxPointers == 2) {
                                        onTwoFingerUndo()
                                    }
                                }
                                multiTapMaxPointers = 0
                                isPinching = false
                            }
                        }
                        return@pointerInteropFilter true
                    }

                    isPinching = false
                    if (motionEvent.pointerCount == 1 && motionEvent.actionMasked == MotionEvent.ACTION_UP) {
                        multiTapMaxPointers = 0
                    }

                    // Single-Finger Pan Mode
                    val isFingerPan = !isStylus &&
                        !decision.isStylusNearby &&
                        !decision.hasAnyPalmContact &&
                        fingerTouchMode == FingerTouchMode.PAN
                    if (isFingerPan && motionEvent.pointerCount == 1) {
                        when (motionEvent.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                isFingerPanning = true
                                prevPanX = activeX
                                prevPanY = activeY
                                return@pointerInteropFilter true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (isFingerPanning && !isCanvasLocked) {
                                    offsetX += (activeX - prevPanX)
                                    offsetY += (activeY - prevPanY)
                                    prevPanX = activeX
                                    prevPanY = activeY
                                }
                                return@pointerInteropFilter true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                isFingerPanning = false
                                return@pointerInteropFilter true
                            }
                        }
                    }

                    // Active Drawing / Eyedropper / Close-Gap Fill / Long-Press Pipette
                    when (motionEvent.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                            val canStart = !reject && (motionEvent.pointerCount == 1 || isStylus)
                            if (canStart) {
                                val docPt = screenToDoc(activeX, activeY)
                                val effectiveTargetTool = when (tempStylusOverride) {
                                    TemporaryToolTarget.ERASER -> ToolType.ERASER
                                    TemporaryToolTarget.EYEDROPPER -> ToolType.EYEDROPPER
                                    null -> currentTool
                                }

                                if (effectiveTargetTool == ToolType.EYEDROPPER) {
                                    pipettePreviousColor = currentColor
                                    pipetteScreenPos = Offset(activeX, activeY)
                                    sampleAtScreen(activeX, activeY)
                                    isPipetteActive = true
                                    return@pointerInteropFilter true
                                }

                                if (effectiveTargetTool == ToolType.FILL) {
                                    onFloodFill(docPt.x, docPt.y)
                                    return@pointerInteropFilter true
                                }

                                if (isStylus) isStylusStrokeInProgress = true

                                // Arm subtle 420ms stationary hold -> Pipette Loupe if user pauses before moving
                                cancelLongPressCheck()
                                val downScreen = Offset(activeX, activeY)
                                val runnable = Runnable {
                                    onCancelStroke()
                                    isStylusStrokeInProgress = false
                                    pipettePreviousColor = currentColor
                                    pipetteScreenPos = downScreen
                                    sampleAtScreen(downScreen.x, downScreen.y)
                                    isPipetteActive = true
                                    hostView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                }
                                pendingLongPressRunnable = runnable
                                longPressHandler.postDelayed(runnable, 420L)

                                val overrideForStroke = if (tempStylusOverride == TemporaryToolTarget.ERASER) {
                                    ToolType.ERASER
                                } else null
                                onStartStroke(docPt.x, docPt.y, mapPressure(activePressure), overrideForStroke)
                            }
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!reject && (motionEvent.pointerCount == 1 || isStylus)) {
                                if (currentStroke != null && currentStroke.points.isNotEmpty()) {
                                    val firstPt = currentStroke.points.first()
                                    val docPt = screenToDoc(activeX, activeY)
                                    if (hypot(docPt.x - firstPt.x, docPt.y - firstPt.y) > 8f / scale) {
                                        cancelLongPressCheck()
                                    }
                                    val tiltRad = motionEvent.getAxisValue(MotionEvent.AXIS_TILT, activeIdx)
                                    val tiltDeg = Math.toDegrees(tiltRad.toDouble()).toFloat()
                                    val batch = ArrayList<StrokePoint>(motionEvent.historySize + 1)
                                    for (h in 0 until motionEvent.historySize) {
                                        val hPt = screenToDoc(
                                            motionEvent.getHistoricalX(activeIdx, h),
                                            motionEvent.getHistoricalY(activeIdx, h)
                                        )
                                        val hPress = mapPressure(motionEvent.getHistoricalPressure(activeIdx, h))
                                        batch.add(StrokePoint(hPt.x, hPt.y, hPress, tiltDeg = tiltDeg))
                                    }
                                    batch.add(StrokePoint(docPt.x, docPt.y, mapPressure(activePressure), tiltDeg = tiltDeg))
                                    onUpdateStrokeBatch(batch)
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_POINTER_UP -> {
                            cancelLongPressCheck()
                            val actionTool = motionEvent.getToolType(
                                motionEvent.actionIndex.coerceIn(0, (motionEvent.pointerCount - 1).coerceAtLeast(0))
                            )
                            if (StylusPalmFilter.isStylusToolType(actionTool)) {
                                onFinishStroke()
                                isStylusStrokeInProgress = false
                            }
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            cancelLongPressCheck()
                            if (!reject || isStylusStrokeInProgress) {
                                onFinishStroke()
                            }
                            isStylusStrokeInProgress = false
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            cancelLongPressCheck()
                            onCancelStroke()
                            isStylusStrokeInProgress = false
                            true
                        }
                        else -> false
                    }
                }
        ) {
            @Suppress("UNUSED_VARIABLE")
            val decodeTick = videoDecodeRevision + gpuDecodeRevision

            val cx = size.width / 2f + offsetX
            val cy = size.height / 2f + offsetY
            val docWidth = project.canvasWidth * scale
            val docHeight = project.canvasHeight * scale
            val docLeft = cx - docWidth / 2f
            val docTop = cy - docHeight / 2f

            withTransform({
                if (rotationAngle != 0f) {
                    rotate(degrees = rotationAngle, pivot = Offset(cx, cy))
                }
            }) {
                // Canvas shadow & checkerboard (when transparent)
                val skipOpaqueFill = useGpuSurfacePreview && isUnderlayVideo
                if (!skipOpaqueFill) {
                    drawRect(
                        color = Color(0x88000000),
                        topLeft = Offset(docLeft + 5f * scale, docTop + 8f * scale),
                        size = Size(docWidth, docHeight)
                    )
                    if (project.backgroundPreset == CanvasBackgroundPreset.TRANSPARENT) {
                        drawRect(Color(0xFF1E222B), Offset(docLeft, docTop), Size(docWidth, docHeight))
                        val cellPx = (28f * scale).coerceAtLeast(10f)
                        val cols = (docWidth / cellPx).toInt() + 1
                        val rows = (docHeight / cellPx).toInt() + 1
                        for (r in 0 until rows) {
                            for (c in 0 until cols) {
                                if ((r + c) % 2 == 0) {
                                    val x = docLeft + c * cellPx
                                    val y = docTop + r * cellPx
                                    val w = minOf(cellPx, docLeft + docWidth - x)
                                    val h = minOf(cellPx, docTop + docHeight - y)
                                    if (w > 0f && h > 0f) {
                                        drawRect(Color(0xFF2B303D), Offset(x, y), Size(w, h))
                                    }
                                }
                            }
                        }
                    }
                }

                // Hairline canvas border
                drawRect(
                    color = StudioTheme.HairlineBright,
                    topLeft = Offset(docLeft, docTop),
                    size = Size(docWidth, docHeight),
                    style = Stroke(width = 1.5f)
                )

                val liveMirrored = if (currentStroke != null) {
                    SymmetryMath.generateMirroredStrokes(
                        base = currentStroke,
                        docWidth = project.canvasWidth,
                        docHeight = project.canvasHeight,
                        mode = symmetryMode
                    )
                } else emptyList()

                drawIntoCanvas { composeCanvas ->
                    val nativeCanvas = composeCanvas.nativeCanvas
                    nativeCanvas.save()
                    nativeCanvas.clipRect(docLeft, docTop, docLeft + docWidth, docTop + docHeight)
                    nativeCanvas.translate(docLeft, docTop)
                    nativeCanvas.scale(scale, scale)

                    // 1. O(1) 3-Tier Sandwich Layer Composite (Below -> Active ⊕ LiveStroke -> Above)
                    sandwichCache.drawCompositedLayers(
                        targetCanvas = nativeCanvas,
                        project = project,
                        currentFrame = currentFrame,
                        activeLayerId = activeLayerId,
                        liveStrokes = liveMirrored,
                        stagedPhotoBitmap = stagedPhotoBitmap,
                        photoOpacity = photoOpacity,
                        photoFlipH = photoFlipH,
                        photoFlipV = photoFlipV,
                        useGpuSurfacePreview = useGpuSurfacePreview,
                        context = context,
                        backgroundFillArgb = resolvedPaperArgb
                    )

                    // 2. Grid Overlay
                    if (isGridEnabled) {
                        DrawingEngine.renderGrid(
                            canvas = nativeCanvas,
                            docWidth = project.canvasWidth.toFloat(),
                            docHeight = project.canvasHeight.toFloat(),
                            gridType = gridType,
                            paperPreset = paperPreset
                        )
                    }

                    // 3. Onion Skins
                    if (onionSkinConfig.enabled && !isPlaying) {
                        DrawingEngine.renderOnionSkins(
                            canvas = nativeCanvas,
                            width = project.canvasWidth,
                            height = project.canvasHeight,
                            currentFrame = currentFrame,
                            totalFrames = project.totalFrames,
                            layers = project.layers,
                            cels = project.cels,
                            config = onionSkinConfig,
                            shiftAndTrace = shiftAndTraceState
                        )
                    }

                    // 4. PDF Overlay (when Paint Directly on PDF / Overlay mode enabled)
                    if (project.pdfTrack.isEnabled && !project.pdfTrack.isUnderlay) {
                        DrawingEngine.renderPdfTrackFrame(
                            canvas = nativeCanvas,
                            docWidth = project.canvasWidth,
                            docHeight = project.canvasHeight,
                            frameIndex = currentFrame,
                            totalFrames = project.totalFrames,
                            track = project.pdfTrack
                        )
                    }

                    // 5. Interactive Guide & Live Measurement Tag
                    if (isGuideEnabled) {
                        DrawingEngine.renderGuideOverlay(
                            canvas = nativeCanvas,
                            docWidth = project.canvasWidth.toFloat(),
                            docHeight = project.canvasHeight.toFloat(),
                            guideType = guideType
                        )
                    }
                    if (isMeasureEnabled && currentStroke != null) {
                        DrawingEngine.renderMeasureTag(nativeCanvas, currentStroke)
                    }

                    nativeCanvas.restore()
                }

                // 6. Symmetry Guide Axes
                if (symmetryMode != SymmetryMode.NONE) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val symColor = StudioTheme.AudioCyan.copy(alpha = 0.6f)
                    val docCx = docLeft + docWidth / 2f
                    val docCy = docTop + docHeight / 2f
                    when (symmetryMode) {
                        SymmetryMode.VERTICAL -> {
                            drawLine(symColor, Offset(docCx, docTop), Offset(docCx, docTop + docHeight), 1.8f, pathEffect = dash)
                        }
                        SymmetryMode.HORIZONTAL -> {
                            drawLine(symColor, Offset(docLeft, docCy), Offset(docLeft + docWidth, docCy), 1.8f, pathEffect = dash)
                        }
                        SymmetryMode.QUADRANT -> {
                            drawLine(symColor, Offset(docCx, docTop), Offset(docCx, docTop + docHeight), 1.8f, pathEffect = dash)
                            drawLine(symColor, Offset(docLeft, docCy), Offset(docLeft + docWidth, docCy), 1.8f, pathEffect = dash)
                        }
                        SymmetryMode.RADIAL_6 -> {
                            val r = hypot(docWidth, docHeight) / 2f
                            for (k in 0 until 6) {
                                val rad = k * (PI / 3.0)
                                drawLine(
                                    symColor,
                                    Offset(docCx, docCy),
                                    Offset(docCx + (r * cos(rad)).toFloat(), docCy + (r * sin(rad)).toFloat()),
                                    1.6f,
                                    pathEffect = dash
                                )
                            }
                        }
                        SymmetryMode.NONE -> Unit
                    }
                }
            }
        }

        // ToonCraft-style Eyedropper Pipette Loupe Overlay
        PipetteLoupeOverlay(
            isVisible = isPipetteActive,
            screenPosition = pipetteScreenPos,
            previousColor = pipettePreviousColor,
            sampledColor = pipetteSampledColor
        )

        // Compact Reset Viewport Pill (only visible when zoomed/panned/rotated)
        if (kotlin.math.abs(scale - 1f) > 0.02f ||
            kotlin.math.abs(offsetX) > 4f ||
            kotlin.math.abs(offsetY) > 4f ||
            kotlin.math.abs(rotationAngle) > 0.5f
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 108.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioTheme.PanelSurface.copy(alpha = 0.88f))
                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(12.dp))
                    .clickable {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                        rotationAngle = 0f
                        rotationSnap.reset()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CenterFocusStrong,
                    contentDescription = "Reset View",
                    tint = StudioTheme.CoralAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${(scale * 100).roundToInt()}% · ${rotationAngle.roundToInt()}°",
                    color = StudioTheme.TextPrimary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
