package com.example.frameforge.ui.videoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.frameforge.media.MultiTrackPreviewController
import com.example.frameforge.media.TrackRenderSlotState
import com.example.frameforge.media.VideoFilmstripCache
import com.example.frameforge.media.computeFittedSize
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleTransitionKind
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.motion.MotionKeyframeEngine
import com.example.frameforge.motion.TransitionEngine
import com.example.frameforge.ui.theme.CheckerboardSwatchCanvas
import com.example.frameforge.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun VideoPreviewStage(
    project: AnimationProject,
    timelineMs: Long,
    selectedClipId: String?,
    previewController: MultiTrackPreviewController,
    showGrid: Boolean,
    showTransformBox: Boolean,
    stageZoom: Float,
    stagePan: Offset,
    onStageZoomPanChange: (Float, Offset) -> Unit,
    onSelectClip: (String) -> Unit,
    onBeginTransformEdit: () -> Unit,
    onUpdateClipTransform: (String, NleTransform) -> Unit,
    modifier: Modifier = Modifier
) {
    val slotStates by previewController.slotStates.collectAsState()
    val decoderWarning by previewController.decoderWarning.collectAsState()

    val resolvedTracks = remember(project.videoTracks, project.videoTrack) {
        NleTimelineEngine.expandGroupedTracksForRendering(project.resolvedVideoTracks())
    }
    val activeStickers = remember(resolvedTracks, timelineMs) {
        resolvedTracks
            .filter { it.isVisible }
            .sortedBy { it.zOrder }
            .flatMap { track ->
                track.clips
                    .filter {
                        ((it.kind == VisualClipKind.DRAWING_STICKER && !it.sourceUri.isNullOrBlank()) ||
                            (it.kind == VisualClipKind.TEXT && it.textStyle != null)) &&
                            timelineMs in it.timelineStartMs until it.timelineEndMs
                    }
                    .map { track to it }
            }
    }
    val selectedMatch = remember(resolvedTracks, selectedClipId) {
        NleTimelineEngine.findClip(project, selectedClipId)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF090B10))
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextZoom = (stageZoom * zoom).coerceIn(0.4f, 4.0f)
                    onStageZoomPanChange(nextZoom, stagePan + pan)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val availWpx = with(density) { (maxWidth - 20.dp).toPx() }.coerceAtLeast(120f)
        val availHpx = with(density) { (maxHeight - 20.dp).toPx() }.coerceAtLeast(120f)
        val (fitWpx, fitHpx) = computeFittedSize(
            srcWidth = project.canvasWidth,
            srcHeight = project.canvasHeight,
            boundsWidth = availWpx.roundToInt(),
            boundsHeight = availHpx.roundToInt()
        )
        val stageWdp = with(density) { fitWpx.toDp() }
        val stageHdp = with(density) { fitHpx.toDp() }

        Box(
            modifier = Modifier
                .size(stageWdp, stageHdp)
                .graphicsLayer {
                    scaleX = stageZoom
                    scaleY = stageZoom
                    translationX = stagePan.x
                    translationY = stagePan.y
                    transformOrigin = TransformOrigin.Center
                }
                .border(1.dp, StudioTheme.HairlineBright)
                .clipToBounds()
        ) {
            // 1. Canvas Background (Checkerboard for transparent or solid color)
            if (project.backgroundPreset.isTransparent) {
                CheckerboardSwatchCanvas(modifier = Modifier.fillMaxSize())
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(project.resolvedBackgroundColorInt()))
                )
            }

            // 2. Active VIDEO tracks from V1 ascending by zOrder
            val visibleVideoTracks = resolvedTracks
                .filter { it.isVisible }
                .sortedBy { it.zOrder }
            visibleVideoTracks.forEach { track ->
                val slot = slotStates[track.id]
                if (slot?.activeClip != null) {
                    VideoTrackSurfaceItem(
                        track = track,
                        slot = slot,
                        timelineMs = timelineMs,
                        stageWidthPx = fitWpx,
                        stageHeightPx = fitHpx,
                        previewController = previewController
                    )
                }
            }

            // 3. Active persisted transformed Drawing Stickers (exact export math)
            activeStickers.forEach { (track, clip) ->
                StickerStageLayer(
                    track = track,
                    clip = clip,
                    timelineMs = timelineMs,
                    stageWidthPx = fitWpx,
                    stageHeightPx = fitHpx,
                    isSelected = clip.id == selectedClipId,
                    showTransformBox = showTransformBox,
                    onSelect = { onSelectClip(clip.id) },
                    onBeginTransform = onBeginTransformEdit,
                    onTransformChange = { next -> onUpdateClipTransform(clip.id, next) }
                )
            }

            // 4. Optional Rule-of-Thirds + 90% Action Safe overlay
            if (showGrid) {
                StageGridOverlay(modifier = Modifier.fillMaxSize())
            }
        }

        // Bottom stage status chip (Resolution + Zoom + active transform readout)
        val activeSelectedClip = selectedMatch?.second
        val statusText = buildString {
            append("${(stageZoom * 100).roundToInt()}%")
            append(" · ${project.canvasWidth}×${project.canvasHeight}")
            if (activeSelectedClip != null) {
                val activeTr = MotionKeyframeEngine.evaluateTransformAt(activeSelectedClip, timelineMs)
                if (activeSelectedClip.transformKeyframes.isNotEmpty()) {
                    append(" · ◆${activeSelectedClip.transformKeyframes.size}")
                }
                if (activeSelectedClip.kind == VisualClipKind.DRAWING_STICKER) {
                    append(" · Sticker ${activeTr.rotationDeg.roundToInt()}°")
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(StudioTheme.SidebarSurface.copy(alpha = 0.85f))
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = statusText,
                color = StudioTheme.TextSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // Graceful non-crashing decoder cap / fallback warning pill
        decoderWarning?.let { warn ->
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioTheme.WarnAmber.copy(alpha = 0.18f))
                    .border(1.dp, StudioTheme.WarnAmber.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = StudioTheme.WarnAmber,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = warn,
                    color = StudioTheme.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun VideoTrackSurfaceItem(
    track: NleVideoTrack,
    slot: TrackRenderSlotState,
    timelineMs: Long,
    stageWidthPx: Int,
    stageHeightPx: Int,
    previewController: MultiTrackPreviewController
) {
    val clip = slot.activeClip ?: return
    val tr = MotionKeyframeEngine.evaluateTransformAt(clip, timelineMs)
    val effectiveAlpha = (tr.opacity * track.opacity).coerceIn(0f, 1f)
    val backupBmp = slot.frozenBitmap?.takeIf { !it.isRecycled }
    val natW = (slot.videoSize?.first ?: backupBmp?.width ?: stageWidthPx).coerceAtLeast(1)
    val natH = (slot.videoSize?.second ?: backupBmp?.height ?: stageHeightPx).coerceAtLeast(1)
    val (fitW, fitH) = computeFittedSize(natW, natH, stageWidthPx, stageHeightPx)
    val showLiveTexture = !slot.isFrozenFallback && slot.renderedFirstFrame && slot.videoSize != null

    val cutTransition = TransitionEngine.evaluateTrackCutTransition(track, timelineMs)
    val partnerBmp = cutTransition?.let { eval ->
        val isOutgoing = clip.id == eval.outgoingClip.id
        val partnerClip = if (isOutgoing) eval.incomingClip else eval.outgoingClip
        val partnerUri = partnerClip.sourceUri?.takeIf { it.isNotBlank() }
        if (partnerUri != null) {
            val sampleTimeMs = if (isOutgoing) {
                partnerClip.timelineStartMs
            } else {
                (partnerClip.timelineEndMs - 50L).coerceAtLeast(partnerClip.timelineStartMs)
            }
            val srcUs = MultiTrackPreviewController.computeSourceTimeMs(partnerClip, sampleTimeMs) * 1_000L
            VideoFilmstripCache.peekOrRequest(partnerUri, srcUs)?.takeIf { !it.isRecycled }
        } else null
    }

    var activeAlphaMul = 1f
    var activeTx = 0f
    var activeTy = 0f
    var activeScaleMul = 1f
    var activeClipShape: Shape = RectangleShape
    var partnerAlphaMul = 0f
    var partnerTx = 0f
    var partnerTy = 0f
    var partnerScaleMul = 1f

    if (cutTransition != null) {
        val p = cutTransition.progress
        val isOutgoing = clip.id == cutTransition.outgoingClip.id
        val k = cutTransition.transition.kind
        when (k) {
            NleTransitionKind.DIP_BLACK -> {
                activeAlphaMul = (kotlin.math.abs(p - 0.5f) * 2f).coerceIn(0f, 1f)
            }
            NleTransitionKind.CROSS_DISSOLVE -> {
                if (partnerBmp != null) {
                    activeAlphaMul = if (isOutgoing) (1f - p) else p
                    partnerAlphaMul = if (isOutgoing) p else (1f - p)
                } else {
                    activeAlphaMul = (1f - kotlin.math.sin(p * PI).toFloat() * 0.65f).coerceIn(0.2f, 1f)
                }
            }
            NleTransitionKind.ZOOM_BLUR -> {
                val bell = kotlin.math.sin(p * PI).toFloat().coerceIn(0f, 1f)
                activeScaleMul = 1f + bell * 0.25f
                partnerScaleMul = 1f + bell * 0.25f
                if (partnerBmp != null) {
                    activeAlphaMul = if (isOutgoing) (1f - p) else p
                    partnerAlphaMul = if (isOutgoing) p else (1f - p)
                }
            }
            NleTransitionKind.SLIDE_LEFT, NleTransitionKind.SLIDE_RIGHT,
            NleTransitionKind.SLIDE_UP, NleTransitionKind.SLIDE_DOWN,
            NleTransitionKind.PUSH_LEFT, NleTransitionKind.PUSH_RIGHT -> {
                val isPush = k == NleTransitionKind.PUSH_LEFT || k == NleTransitionKind.PUSH_RIGHT
                val dx = when (k) {
                    NleTransitionKind.SLIDE_LEFT, NleTransitionKind.PUSH_LEFT -> -1f
                    NleTransitionKind.SLIDE_RIGHT, NleTransitionKind.PUSH_RIGHT -> 1f
                    else -> 0f
                }
                val dy = when (k) {
                    NleTransitionKind.SLIDE_UP -> -1f
                    NleTransitionKind.SLIDE_DOWN -> 1f
                    else -> 0f
                }
                if (isOutgoing) {
                    val outFactor = if (isPush) p else p * 0.3f
                    activeTx = dx * stageWidthPx * outFactor
                    activeTy = dy * stageHeightPx * outFactor
                    activeAlphaMul = if (isPush) 1f else (1f - p * 0.65f)
                    if (partnerBmp != null) {
                        partnerAlphaMul = 1f
                        partnerTx = -dx * stageWidthPx * (1f - p)
                        partnerTy = -dy * stageHeightPx * (1f - p)
                    }
                } else {
                    activeTx = -dx * stageWidthPx * (1f - p)
                    activeTy = -dy * stageHeightPx * (1f - p)
                    if (partnerBmp != null) {
                        val outFactor = if (isPush) p else p * 0.3f
                        partnerTx = dx * stageWidthPx * outFactor
                        partnerTy = dy * stageHeightPx * outFactor
                        partnerAlphaMul = if (isPush) 1f else (1f - p * 0.65f)
                    }
                }
            }
            NleTransitionKind.WIPE_LEFT, NleTransitionKind.WIPE_RIGHT,
            NleTransitionKind.WIPE_UP, NleTransitionKind.WIPE_DOWN -> {
                partnerAlphaMul = if (partnerBmp != null) 1f else 0f
                activeClipShape = GenericShape { size, _ ->
                    val frac = if (isOutgoing) (1f - p) else p
                    val rect = when (k) {
                        NleTransitionKind.WIPE_LEFT -> Rect(0f, 0f, size.width * frac, size.height)
                        NleTransitionKind.WIPE_RIGHT -> Rect(size.width * (1f - frac), 0f, size.width, size.height)
                        NleTransitionKind.WIPE_UP -> Rect(0f, 0f, size.width, size.height * frac)
                        else -> Rect(0f, size.height * (1f - frac), size.width, size.height)
                    }
                    addRect(rect)
                }
            }
            NleTransitionKind.CLOCK_WIPE -> {
                partnerAlphaMul = if (partnerBmp != null) 1f else 0f
                activeClipShape = GenericShape { size, _ ->
                    val sweepDeg = if (isOutgoing) -(1f - p) * 360f else p * 360f
                    val startDeg = if (isOutgoing) -90f else -90f
                    val radius = hypot(size.width, size.height)
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    moveTo(cx, cy)
                    arcTo(
                        rect = Rect(cx - radius, cy - radius, cx + radius, cy + radius),
                        startAngleDegrees = startDeg,
                        sweepAngleDegrees = sweepDeg.coerceIn(-359.5f, 359.5f),
                        forceMoveTo = false
                    )
                    close()
                }
            }
            NleTransitionKind.CONSTANT_POWER -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Partner frame layered beneath when previewing a transition across the cut
        if (partnerBmp != null && partnerAlphaMul > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = (effectiveAlpha * partnerAlphaMul).coerceIn(0f, 1f)
                        translationX = ((tr.xPct - 0.5f) * stageWidthPx) + partnerTx
                        translationY = ((tr.yPct - 0.5f) * stageHeightPx) + partnerTy
                        scaleX = tr.scaleX * partnerScaleMul
                        scaleY = tr.scaleY * partnerScaleMul
                        rotationZ = tr.rotationDeg
                        transformOrigin = TransformOrigin.Center
                    },
                contentAlignment = Alignment.Center
            ) {
                val (pFitW, pFitH) = computeFittedSize(partnerBmp.width, partnerBmp.height, stageWidthPx, stageHeightPx)
                val pDensity = LocalDensity.current
                Image(
                    bitmap = partnerBmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(with(pDensity) { pFitW.toDp() }, with(pDensity) { pFitH.toDp() })
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (effectiveAlpha * activeAlphaMul).coerceIn(0f, 1f)
                    translationX = ((tr.xPct - 0.5f) * stageWidthPx) + activeTx
                    translationY = ((tr.yPct - 0.5f) * stageHeightPx) + activeTy
                    scaleX = tr.scaleX * activeScaleMul * (if (tr.flipH) -1f else 1f)
                    scaleY = tr.scaleY * activeScaleMul * (if (tr.flipV) -1f else 1f)
                    rotationZ = tr.rotationDeg
                    this.clip = activeClipShape !== RectangleShape
                    shape = activeClipShape
                    transformOrigin = TransformOrigin.Center
                },
            contentAlignment = Alignment.Center
        ) {
            Layout(
            content = {
                Box(modifier = Modifier.fillMaxSize()) {
                    if ((!showLiveTexture || slot.isFrozenFallback) && backupBmp != null) {
                        Image(
                            bitmap = backupBmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (!slot.isFrozenFallback) {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    isOpaque = false
                                    previewController.attachTextureView(track.id, this)
                                }
                            },
                            update = { tv ->
                                previewController.attachTextureView(track.id, tv)
                            },
                            onRelease = { tv ->
                                previewController.detachTextureView(track.id, tv)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        ) { measurables, _ ->
            val placeable = measurables.first().measure(
                androidx.compose.ui.unit.Constraints.fixed(fitW, fitH)
            )
            layout(fitW, fitH) {
                placeable.place(0, 0)
            }
        }
        }
    }
}

@Composable
private fun StickerStageLayer(
    track: NleVideoTrack,
    clip: NleVisualClip,
    timelineMs: Long,
    stageWidthPx: Int,
    stageHeightPx: Int,
    isSelected: Boolean,
    showTransformBox: Boolean,
    onSelect: () -> Unit,
    onBeginTransform: () -> Unit,
    onTransformChange: (NleTransform) -> Unit
) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(
        initialValue = null,
        key1 = clip.sourceUri,
        key2 = clip.textStyle,
        key3 = com.example.frameforge.text.FontLibrary.fontEpoch
    ) {
        value = if (clip.kind == VisualClipKind.TEXT && clip.textStyle != null) {
            com.example.frameforge.text.TextRenderer.renderTextBitmapCached(
                context = context,
                style = clip.textStyle,
                maxWidthPx = 1080
            )
        } else {
            withContext(Dispatchers.IO) {
                clip.sourceUri?.let { path ->
                    val f = File(path)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                }
            }
        }
    }
    val stickerBmp = bmp ?: return
    val tr = MotionKeyframeEngine.evaluateTransformAt(clip, timelineMs)
    val (baseW, baseH) = computeFittedSize(stickerBmp.width, stickerBmp.height, stageWidthPx, stageHeightPx)
    val drawW = (baseW * tr.scaleX).coerceAtLeast(24f)
    val drawH = (baseH * tr.scaleY).coerceAtLeast(24f)
    val cx = tr.xPct * stageWidthPx
    val cy = tr.yPct * stageHeightPx
    val density = LocalDensity.current

    val drawWdp = with(density) { drawW.toDp() }
    val drawHdp = with(density) { drawH.toDp() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Rendered Sticker matching Media3ExportEngine.prepareTransformedStickerOverlayBitmap 1:1
        Box(
            modifier = Modifier
                .offset {
                    IntOffset((cx - baseW / 2f).roundToInt(), (cy - baseH / 2f).roundToInt())
                }
                .size(with(density) { baseW.toDp() }, with(density) { baseH.toDp() })
                .graphicsLayer {
                    scaleX = tr.scaleX * (if (tr.flipH) -1f else 1f)
                    scaleY = tr.scaleY * (if (tr.flipV) -1f else 1f)
                    rotationZ = tr.rotationDeg
                    alpha = (tr.opacity * track.opacity).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin.Center
                }
        ) {
            Image(
                bitmap = stickerBmp.asImageBitmap(),
                contentDescription = clip.title,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Interactive Transform Bounding Box (drag move, corner resize, top rotation knob)
        if (showTransformBox && isSelected) {
            var liveTransform by remember(clip.id, tr) { mutableStateOf(tr) }
            LaunchedEffect(tr) { liveTransform = tr }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset((cx - drawW / 2f).roundToInt(), (cy - drawH / 2f).roundToInt())
                    }
                    .size(drawWdp, drawHdp)
                    .graphicsLayer {
                        rotationZ = liveTransform.rotationDeg
                        transformOrigin = TransformOrigin.Center
                    }
                    .border(1.5.dp, StudioTheme.VideoIndigo)
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = {
                                onSelect()
                                onBeginTransform()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                // Rotate local drag delta into stage coordinates
                                val rad = (liveTransform.rotationDeg * PI / 180.0)
                                val cosR = cos(rad).toFloat()
                                val sinR = sin(rad).toFloat()
                                val dxStage = dragAmount.x * cosR - dragAmount.y * sinR
                                val dyStage = dragAmount.x * sinR + dragAmount.y * cosR
                                val updated = liveTransform.copy(
                                    xPct = (liveTransform.xPct + dxStage / stageWidthPx).coerceIn(-0.4f, 1.4f),
                                    yPct = (liveTransform.yPct + dyStage / stageHeightPx).coerceIn(-0.4f, 1.4f)
                                )
                                liveTransform = updated
                                onTransformChange(updated)
                            }
                        )
                    }
            ) {
                // 4 Corner Scale Handles
                val corners = listOf(
                    Alignment.TopStart,
                    Alignment.TopEnd,
                    Alignment.BottomStart,
                    Alignment.BottomEnd
                )
                corners.forEach { cornerAlign ->
                    Box(
                        modifier = Modifier
                            .align(cornerAlign)
                            .size(16.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White)
                            .border(1.5.dp, StudioTheme.CoralAccent, RoundedCornerShape(3.dp))
                            .pointerInput(clip.id, cornerAlign) {
                                detectDragGestures(
                                    onDragStart = { onBeginTransform() },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        val signX = if (cornerAlign == Alignment.TopStart || cornerAlign == Alignment.BottomStart) -1f else 1f
                                        val signY = if (cornerAlign == Alignment.TopStart || cornerAlign == Alignment.TopEnd) -1f else 1f
                                        val deltaPx = (drag.x * signX + drag.y * signY) * 0.5f
                                        val ratio = ((drawW + deltaPx * 2f) / baseW.toFloat()).coerceIn(0.15f, 4.5f)
                                        val updated = liveTransform.copy(scaleX = ratio, scaleY = ratio)
                                        liveTransform = updated
                                        onTransformChange(updated)
                                    }
                                )
                            }
                    )
                }

                // Top Rotation Knob
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-26).dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(StudioTheme.CoralAccent)
                        .border(1.5.dp, Color.White, CircleShape)
                        .pointerInput(clip.id) {
                            var accumDeg = liveTransform.rotationDeg
                            detectDragGestures(
                                onDragStart = {
                                    accumDeg = liveTransform.rotationDeg
                                    onBeginTransform()
                                },
                                onDrag = { change, drag ->
                                    change.consume()
                                    val degDelta = (drag.x / (drawW.coerceAtLeast(100f) * 0.5f)) * 45f
                                    accumDeg = (accumDeg + degDelta) % 360f
                                    val updated = liveTransform.copy(rotationDeg = accumDeg)
                                    liveTransform = updated
                                    onTransformChange(updated)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.RotateRight,
                        contentDescription = "Rotate Sticker",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        } else {
            // Tapping an unselected sticker selects it
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset((cx - drawW / 2f).roundToInt(), (cy - drawH / 2f).roundToInt())
                    }
                    .size(drawWdp, drawHdp)
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = {
                                onSelect()
                                onBeginTransform()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val updated = tr.copy(
                                    xPct = (tr.xPct + dragAmount.x / stageWidthPx).coerceIn(-0.4f, 1.4f),
                                    yPct = (tr.yPct + dragAmount.y / stageHeightPx).coerceIn(-0.4f, 1.4f)
                                )
                                onTransformChange(updated)
                            }
                        )
                    }
            )
        }
    }
}

@Composable
private fun StageGridOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gridColor = Color.White.copy(alpha = 0.20f)
        val safeColor = StudioTheme.VideoIndigo.copy(alpha = 0.45f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

        // Rule of thirds
        for (i in 1..2) {
            val x = w * i / 3f
            val y = h * i / 3f
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        // Center cross
        drawLine(gridColor, Offset(w / 2f - 12f, h / 2f), Offset(w / 2f + 12f, h / 2f), strokeWidth = 1.5f)
        drawLine(gridColor, Offset(w / 2f, h / 2f - 12f), Offset(w / 2f, h / 2f + 12f), strokeWidth = 1.5f)

        // 90% Action-safe dashed frame
        val insetX = w * 0.05f
        val insetY = h * 0.05f
        drawRect(
            color = safeColor,
            topLeft = Offset(insetX, insetY),
            size = Size(w - insetX * 2f, h - insetY * 2f),
            style = Stroke(width = 1.2f, pathEffect = dash)
        )
    }
}
