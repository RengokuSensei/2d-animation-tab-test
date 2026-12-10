package com.example.frameforge.motion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.model.MotionEasingPreset
import com.example.frameforge.model.NleTransformKeyframe
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.hypot
import kotlin.math.roundToLong

/**
 * Interactive Keyframe Bar + Cubic-Bezier Value & Velocity Graph Editor for the Video Editor
 * Inspector panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MotionKeyframeInspectorSection(
    clip: NleVisualClip,
    timelineMs: Long,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onJumpToTimelineMs: (Long) -> Unit,
    onClearAllKeyframes: () -> Unit,
    onBeginCurveEdit: () -> Unit,
    onUpdateSegmentCurve: (Long, MotionEasingPreset, Float, Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyframes = remember(clip.transformKeyframes) {
        clip.transformKeyframes.sortedBy { it.timeOffsetMs }
    }
    val nearKf = remember(clip, timelineMs) {
        MotionKeyframeEngine.findKeyframeAtOrNear(clip, timelineMs)
    }
    val prevKfMs = remember(clip, timelineMs) {
        MotionKeyframeEngine.previousKeyframeTimelineMs(clip, timelineMs)
    }
    val nextKfMs = remember(clip, timelineMs) {
        MotionKeyframeEngine.nextKeyframeTimelineMs(clip, timelineMs)
    }
    val activeSegment = remember(clip, timelineMs) {
        MotionKeyframeEngine.activeSegmentAt(clip, timelineMs)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioTheme.SidebarSurface)
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Keyframe Transport & Diamond Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Keyframes (${keyframes.size})",
                color = StudioTheme.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { prevKfMs?.let(onJumpToTimelineMs) },
                    enabled = prevKfMs != null,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous Keyframe",
                        tint = if (prevKfMs != null) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (nearKf != null) StudioTheme.WarnAmber.copy(alpha = 0.22f)
                            else StudioTheme.PanelElevated
                        )
                        .border(
                            1.dp,
                            if (nearKf != null) StudioTheme.WarnAmber else StudioTheme.HairlineBright,
                            RoundedCornerShape(6.dp)
                        )
                        .clickable(onClick = onToggleKeyframeAtPlayhead)
                        .testTag("toggle_keyframe_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Diamond,
                        contentDescription = if (nearKf != null) "Remove Keyframe" else "Add Keyframe",
                        tint = if (nearKf != null) StudioTheme.WarnAmber else StudioTheme.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                IconButton(
                    onClick = { nextKfMs?.let(onJumpToTimelineMs) },
                    enabled = nextKfMs != null,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next Keyframe",
                        tint = if (nextKfMs != null) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (keyframes.isNotEmpty()) {
                    IconButton(onClick = onClearAllKeyframes, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear Keyframes",
                            tint = StudioTheme.ErrorRed,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }

        if (keyframes.isEmpty()) {
            Text(
                text = "Tap the amber ◆ diamond to set a keyframe at the playhead, then scrub and adjust X/Y, Scale, Rotation, or Opacity.",
                color = StudioTheme.TextMuted,
                fontSize = 10.sp
            )
            return
        }

        // Interactive Cubic-Bezier Curve Graph for the active segment
        val segmentKf = activeSegment?.first ?: keyframes.first()
        val nextSegKf = activeSegment?.second
        val localMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val segmentPlayheadFraction = if (nextSegKf != null && nextSegKf.timeOffsetMs > segmentKf.timeOffsetMs) {
            ((localMs - segmentKf.timeOffsetMs).toFloat() /
                (nextSegKf.timeOffsetMs - segmentKf.timeOffsetMs).toFloat()).coerceIn(0f, 1f)
        } else null

        var showVelocityOverlay by remember { mutableStateOf(true) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = nextSegKf?.let {
                    "Curve %.2fs → %.2fs".format(
                        segmentKf.timeOffsetMs / 1000f,
                        it.timeOffsetMs / 1000f
                    )
                } ?: "Hold Keyframe @ %.2fs".format(segmentKf.timeOffsetMs / 1000f),
                color = StudioTheme.TextSecondary,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = if (showVelocityOverlay) "Vel: ON" else "Vel: OFF",
                color = if (showVelocityOverlay) StudioTheme.AudioEmerald else StudioTheme.TextMuted,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { showVelocityOverlay = !showVelocityOverlay }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        BezierCurveGraphCanvas(
            kf = segmentKf,
            playheadFraction = segmentPlayheadFraction,
            showVelocityOverlay = showVelocityOverlay,
            onBeginEdit = onBeginCurveEdit,
            onUpdateCurve = { x1, y1, x2, y2 ->
                onUpdateSegmentCurve(segmentKf.timeOffsetMs, MotionEasingPreset.CUSTOM, x1, y1, x2, y2)
            }
        )

        Text(
            text = "cubic-bezier(%.2f, %.2f, %.2f, %.2f)".format(
                segmentKf.bezierX1, segmentKf.bezierY1, segmentKf.bezierX2, segmentKf.bezierY2
            ),
            color = StudioTheme.TextMuted,
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            MotionEasingPreset.entries.filter { it != MotionEasingPreset.CUSTOM }.forEach { preset ->
                val isSel = segmentKf.easing == preset
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSel) StudioTheme.VideoIndigo else StudioTheme.PanelElevated)
                        .border(
                            1.dp,
                            if (isSel) StudioTheme.VideoIndigo else StudioTheme.Hairline,
                            RoundedCornerShape(6.dp)
                        )
                        .clickable {
                            onBeginCurveEdit()
                            onUpdateSegmentCurve(
                                segmentKf.timeOffsetMs,
                                preset,
                                preset.cx1,
                                preset.cy1,
                                preset.cx2,
                                preset.cy2
                            )
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (isSel) Color.White else StudioTheme.TextSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Quick Keyframe Pills to scrub accurately
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            keyframes.forEach { kf ->
                val active = nearKf?.timeOffsetMs == kf.timeOffsetMs
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (active) StudioTheme.WarnAmber.copy(alpha = 0.24f) else StudioTheme.PanelElevated)
                        .border(
                            1.dp,
                            if (active) StudioTheme.WarnAmber else StudioTheme.Hairline,
                            RoundedCornerShape(5.dp)
                        )
                        .clickable { onJumpToTimelineMs(clip.timelineStartMs + kf.timeOffsetMs) }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "◆ %.2fs".format(kf.timeOffsetMs / 1000f),
                        color = if (active) StudioTheme.WarnAmber else StudioTheme.TextSecondary,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun BezierCurveGraphCanvas(
    kf: NleTransformKeyframe,
    playheadFraction: Float?,
    showVelocityOverlay: Boolean,
    onBeginEdit: () -> Unit,
    onUpdateCurve: (Float, Float, Float, Float) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize(200, 140)) }
    var activeHandle by remember { mutableIntStateOf(0) } // 1 = P1, 2 = P2

    val padPx = 28f
    val yMin = -0.35f
    val yMax = 1.55f
    val ySpan = yMax - yMin // 1.90f total vertical span so Overshoot P1 (1.45) clears top border
    fun graphToScreen(x: Float, y: Float, size: IntSize): Offset {
        val w = (size.width.toFloat() - padPx * 2f).coerceAtLeast(10f)
        val h = (size.height.toFloat() - padPx * 2f).coerceAtLeast(10f)
        val sy = ((yMax - y) / ySpan).coerceIn(0f, 1f)
        return Offset(padPx + x * w, padPx + sy * h)
    }

    fun screenToGraph(pos: Offset, size: IntSize): Pair<Float, Float> {
        val w = (size.width.toFloat() - padPx * 2f).coerceAtLeast(10f)
        val h = (size.height.toFloat() - padPx * 2f).coerceAtLeast(10f)
        val x = ((pos.x - padPx) / w).coerceIn(0f, 1f)
        val sy = (pos.y - padPx) / h
        val y = (yMax - sy * ySpan).coerceIn(yMin, yMax)
        return x to y
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(StudioTheme.ObsidianBg)
            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(8.dp))
            .onSizeChanged { boxSize = it }
            .pointerInput(kf.timeOffsetMs, kf.bezierX1, kf.bezierY1, kf.bezierX2, kf.bezierY2) {
                var curX1 = kf.bezierX1
                var curY1 = kf.bezierY1
                var curX2 = kf.bezierX2
                var curY2 = kf.bezierY2
                detectDragGestures(
                    onDragStart = { start ->
                        val p1Px = graphToScreen(kf.bezierX1, kf.bezierY1, boxSize)
                        val p2Px = graphToScreen(kf.bezierX2, kf.bezierY2, boxSize)
                        val d1 = hypot(start.x - p1Px.x, start.y - p1Px.y)
                        val d2 = hypot(start.x - p2Px.x, start.y - p2Px.y)
                        activeHandle = if (d1 <= d2 && d1 <= 68f) 1 else if (d2 <= 68f) 2 else 0
                        if (activeHandle != 0) {
                            onBeginEdit()
                            curX1 = kf.bezierX1
                            curY1 = kf.bezierY1
                            curX2 = kf.bezierX2
                            curY2 = kf.bezierY2
                        }
                    },
                    onDragEnd = { activeHandle = 0 },
                    onDragCancel = { activeHandle = 0 },
                    onDrag = { change, _ ->
                        if (activeHandle == 0) return@detectDragGestures
                        change.consume()
                        val (gx, gy) = screenToGraph(change.position, boxSize)
                        if (activeHandle == 1) {
                            curX1 = (gx * 100f).roundToLong() / 100f
                            curY1 = (gy * 100f).roundToLong() / 100f
                        } else {
                            curX2 = (gx * 100f).roundToLong() / 100f
                            curY2 = (gy * 100f).roundToLong() / 100f
                        }
                        onUpdateCurve(curX1, curY1, curX2, curY2)
                    }
                )
            }
            .testTag("motion_bezier_graph")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasSize = IntSize(size.width.toInt(), size.height.toInt())
            val p0 = graphToScreen(0f, 0f, canvasSize)
            val p3 = graphToScreen(1f, 1f, canvasSize)
            val p1 = graphToScreen(kf.bezierX1, kf.bezierY1, canvasSize)
            val p2 = graphToScreen(kf.bezierX2, kf.bezierY2, canvasSize)

            // Reference box (0..1 x 0..1)
            val topLeft = graphToScreen(0f, 1f, canvasSize)
            val botRight = graphToScreen(1f, 0f, canvasSize)
            val gridColor = Color(0xFF282D3D)
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            drawLine(gridColor, Offset(topLeft.x, topLeft.y), Offset(botRight.x, topLeft.y), strokeWidth = 1f)
            drawLine(gridColor, Offset(topLeft.x, botRight.y), Offset(botRight.x, botRight.y), strokeWidth = 1f)
            drawLine(gridColor, Offset(topLeft.x, topLeft.y), Offset(topLeft.x, botRight.y), strokeWidth = 1f)
            drawLine(gridColor, Offset(botRight.x, topLeft.y), Offset(botRight.x, botRight.y), strokeWidth = 1f)
            // Mid grid lines + linear diagonal reference
            drawLine(
                gridColor.copy(alpha = 0.6f),
                Offset((topLeft.x + botRight.x) * 0.5f, topLeft.y),
                Offset((topLeft.x + botRight.x) * 0.5f, botRight.y),
                strokeWidth = 1f,
                pathEffect = dash
            )
            drawLine(gridColor.copy(alpha = 0.5f), p0, p3, strokeWidth = 1f, pathEffect = dash)

            // Velocity overlay (normalized dy/dx)
            if (showVelocityOverlay) {
                val velSamples = CubicBezierSolver.sampleVelocityCurve(
                    kf.bezierX1, kf.bezierY1, kf.bezierX2, kf.bezierY2, steps = 40
                )
                val maxAbsVel = (velSamples.maxOfOrNull { kotlin.math.abs(it) } ?: 1f).coerceAtLeast(1.5f)
                val velPath = Path()
                velSamples.forEachIndexed { idx, v ->
                    val xFrac = idx.toFloat() / (velSamples.size - 1).toFloat()
                    val yNorm = (v / maxAbsVel).coerceIn(-0.2f, 1.15f)
                    val pt = graphToScreen(xFrac, yNorm, canvasSize)
                    if (idx == 0) velPath.moveTo(pt.x, pt.y) else velPath.lineTo(pt.x, pt.y)
                }
                drawPath(
                    path = velPath,
                    color = StudioTheme.AudioEmerald.copy(alpha = 0.45f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Sampled Value Curve (Y vs Time)
            val valPath = Path()
            val samples = CubicBezierSolver.sampleValueCurve(
                kf.bezierX1, kf.bezierY1, kf.bezierX2, kf.bezierY2, steps = 48
            )
            samples.forEachIndexed { idx, yVal ->
                val xFrac = idx.toFloat() / (samples.size - 1).toFloat()
                val pt = graphToScreen(xFrac, yVal, canvasSize)
                if (idx == 0) valPath.moveTo(pt.x, pt.y) else valPath.lineTo(pt.x, pt.y)
            }
            drawPath(
                path = valPath,
                color = StudioTheme.VideoIndigo,
                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
            )

            // Active Playhead marker across this segment
            playheadFraction?.let { ph ->
                val topPh = graphToScreen(ph, 1.15f, canvasSize)
                val botPh = graphToScreen(ph, -0.15f, canvasSize)
                drawLine(StudioTheme.WarnAmber.copy(alpha = 0.8f), topPh, botPh, strokeWidth = 1.5.dp.toPx())
                val valAtPh = CubicBezierSolver.evaluateValue(ph, kf.bezierX1, kf.bezierY1, kf.bezierX2, kf.bezierY2)
                drawCircle(StudioTheme.WarnAmber, radius = 4.dp.toPx(), center = graphToScreen(ph, valAtPh, canvasSize))
            }

            // Tangent arms + draggable handles P1 & P2
            drawLine(StudioTheme.CoralAccent.copy(alpha = 0.7f), p0, p1, strokeWidth = 1.5.dp.toPx())
            drawLine(StudioTheme.AudioCyan.copy(alpha = 0.7f), p3, p2, strokeWidth = 1.5.dp.toPx())

            drawCircle(StudioTheme.ObsidianBg, radius = 7.dp.toPx(), center = p1)
            drawCircle(StudioTheme.CoralAccent, radius = 6.dp.toPx(), center = p1, style = Stroke(width = 2.5.dp.toPx()))

            drawCircle(StudioTheme.ObsidianBg, radius = 7.dp.toPx(), center = p2)
            drawCircle(StudioTheme.AudioCyan, radius = 6.dp.toPx(), center = p2, style = Stroke(width = 2.5.dp.toPx()))
        }
    }
}
