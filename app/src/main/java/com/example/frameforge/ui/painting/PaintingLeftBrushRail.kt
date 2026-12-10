package com.example.frameforge.ui.painting

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.model.BrushCategory
import com.example.frameforge.model.BrushDefinition
import com.example.frameforge.model.SymmetryMode
import com.example.frameforge.model.ToolType
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Concept Board #4 Left Edge Translucent Brush Pill:
 * Vertical Size & Opacity sliders (with live HUD preview bubble), Color Disc button,
 * Brush Studio preset picker with live nib curve preview, Eyedropper, Symmetry, and Close-Gap Fill tuning.
 */
@Composable
fun PaintingLeftBrushRail(
    brushSize: Float,
    brushOpacity: Float,
    brushColor: Color,
    currentTool: ToolType,
    symmetryMode: SymmetryMode,
    isColorDiscOpen: Boolean,
    isBrushStudioOpen: Boolean,
    onBrushSizeChange: (Float) -> Unit,
    onBrushOpacityChange: (Float) -> Unit,
    onToggleColorDisc: () -> Unit,
    onToggleBrushStudio: () -> Unit,
    onActivateEyedropper: () -> Unit,
    onCycleSymmetry: () -> Unit,
    onToggleFillTuning: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draggingSize by remember { mutableStateOf(false) }
    var draggingOpacity by remember { mutableStateOf(false) }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .width(56.dp)
                .systemGestureExclusion()
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, StudioTheme.HairlineBright.copy(alpha = 0.7f), RoundedCornerShape(22.dp)),
            color = StudioTheme.PanelSurface.copy(alpha = 0.88f),
            tonalElevation = 14.dp
        ) {
            Column(
                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Active Color Disc Swatch
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(brushColor)
                        .border(
                            width = if (isColorDiscOpen) 2.5.dp else 1.5.dp,
                            color = if (isColorDiscOpen) StudioTheme.CoralAccent else Color.White.copy(alpha = 0.85f),
                            shape = CircleShape
                        )
                        .clickable { onToggleColorDisc() }
                )

                // Brush Preset Library Button
                RailQuickButton(
                    icon = Icons.Default.Brush,
                    label = "Brush",
                    active = isBrushStudioOpen,
                    accent = StudioTheme.CoralAccent,
                    onClick = onToggleBrushStudio
                )

                StudioHairlineHorizontal(modifier = Modifier.padding(horizontal = 6.dp))

                // Vertical Size Track (1..150 px)
                Text("${brushSize.roundToInt()}px", color = StudioTheme.TextSecondary, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                VerticalPillSlider(
                    fraction = ((brushSize - 1f) / 149f).coerceIn(0f, 1f),
                    accent = StudioTheme.CoralAccent,
                    onDragStart = { draggingSize = true },
                    onDragEnd = { draggingSize = false },
                    onFractionChange = { f -> onBrushSizeChange(1f + f * 149f) },
                    modifier = Modifier
                        .width(36.dp)
                        .height(104.dp)
                )

                // Vertical Opacity Track (5..100%)
                Text("${(brushOpacity * 100).roundToInt()}%", color = StudioTheme.TextSecondary, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                VerticalPillSlider(
                    fraction = ((brushOpacity - 0.05f) / 0.95f).coerceIn(0f, 1f),
                    accent = StudioTheme.VideoIndigo,
                    onDragStart = { draggingOpacity = true },
                    onDragEnd = { draggingOpacity = false },
                    onFractionChange = { f -> onBrushOpacityChange(0.05f + f * 0.95f) },
                    modifier = Modifier
                        .width(36.dp)
                        .height(88.dp)
                )

                StudioHairlineHorizontal(modifier = Modifier.padding(horizontal = 6.dp))

                // Eyedropper Quick Toggle
                RailQuickButton(
                    icon = Icons.Default.Colorize,
                    label = "Pick",
                    active = currentTool == ToolType.EYEDROPPER,
                    accent = StudioTheme.AudioCyan,
                    onClick = onActivateEyedropper
                )

                // Symmetry Cycle Badge
                RailQuickButton(
                    icon = Icons.Default.Flip,
                    label = if (symmetryMode == SymmetryMode.NONE) "Sym" else symmetryMode.label.take(4),
                    active = symmetryMode != SymmetryMode.NONE,
                    accent = StudioTheme.AudioCyan,
                    onClick = onCycleSymmetry
                )

                // Close-Gap Fill tuning trigger when Fill is selected
                if (currentTool == ToolType.FILL) {
                    RailQuickButton(
                        icon = Icons.Default.FormatColorFill,
                        label = "Gap",
                        active = true,
                        accent = StudioTheme.AudioEmerald,
                        onClick = onToggleFillTuning
                    )
                }
            }
        }

        // Live Brush Size / Opacity Preview Bubble while dragging
        if (draggingSize || draggingOpacity) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = StudioTheme.PanelSurface.copy(alpha = 0.94f),
                modifier = Modifier.border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val previewR = (brushSize * 0.25f).coerceIn(2f, 18f)
                        Canvas(modifier = Modifier.size(38.dp)) {
                            drawCircle(
                                color = brushColor.copy(alpha = brushOpacity),
                                radius = previewR.dp.toPx().coerceAtMost(size.minDimension / 2f)
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.65f),
                                radius = previewR.dp.toPx().coerceAtMost(size.minDimension / 2f),
                                style = Stroke(1.dp.toPx())
                            )
                        }
                    }
                    Column {
                        Text(
                            text = if (draggingSize) "Size ${brushSize.roundToInt()} px" else "Opacity ${(brushOpacity * 100).roundToInt()}%",
                            color = StudioTheme.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "${brushSize.roundToInt()}px · ${(brushOpacity * 100).roundToInt()}%",
                            color = StudioTheme.TextMuted,
                            fontSize = 9.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RailQuickButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .size(width = 44.dp, height = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.2f) else Color.Transparent)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) accent else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else StudioTheme.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = if (active) StudioTheme.TextPrimary else StudioTheme.TextMuted,
            fontSize = 8.5.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun VerticalPillSlider(
    fraction: Float,
    accent: Color,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(StudioTheme.ObsidianBg.copy(alpha = 0.85f))
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        onDragStart()
                        val f = 1f - (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onFractionChange(f)
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val f = 1f - (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onFractionChange(f)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd
                )
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val clamped = fraction.coerceIn(0f, 1f)
            val fillH = size.height * clamped
            drawRect(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(0f, size.height - fillH),
                size = androidx.compose.ui.geometry.Size(size.width, fillH)
            )
            val thumbY = (size.height - fillH).coerceIn(4.dp.toPx(), size.height - 4.dp.toPx())
            drawLine(
                color = Color.White,
                start = Offset(4.dp.toPx(), thumbY),
                end = Offset(size.width - 4.dp.toPx(), thumbY),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Floating Brush Studio Library Popover with category tabs & real rendered stroke previews.
 */
@Composable
fun PaintingBrushStudioPopover(
    activeBrush: BrushDefinition,
    activeCategory: BrushCategory,
    brushColor: Color,
    brushSmoothing: Float,
    onSelectCategory: (BrushCategory) -> Unit,
    onSelectBrush: (BrushDefinition) -> Unit,
    onSmoothingChange: (Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val brushes = remember(activeCategory) {
        BrushDefinition.defaultBrushes().filter { it.category == activeCategory }
    }
    Surface(
        modifier = modifier
            .width(310.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(18.dp)),
        color = StudioTheme.PanelSurface.copy(alpha = 0.96f),
        tonalElevation = 18.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Brush Studio", color = StudioTheme.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Done",
                    color = StudioTheme.CoralAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onClose() }
                )
            }

            // Categories Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BrushCategory.entries.forEach { cat ->
                    val sel = cat == activeCategory
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioTheme.CoralAccent.copy(alpha = 0.22f) else StudioTheme.FieldSurface)
                            .border(
                                1.dp,
                                if (sel) StudioTheme.CoralAccent else Color.Transparent,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectCategory(cat) }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = cat.title,
                            color = if (sel) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            // Streamline / Stabilization slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Streamline", color = StudioTheme.TextSecondary, fontSize = 10.sp)
                Slider(
                    value = brushSmoothing,
                    onValueChange = onSmoothingChange,
                    valueRange = 0f..0.95f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = StudioTheme.CoralAccent,
                        inactiveTrackColor = StudioTheme.FieldSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                )
                Text("${(brushSmoothing * 100).roundToInt()}%", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }

            // Brush list with live stroke curve preview
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(brushes, key = { it.id }) { brush ->
                    val sel = brush.id == activeBrush.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) StudioTheme.PanelElevated else StudioTheme.ObsidianBg.copy(alpha = 0.7f))
                            .border(
                                1.dp,
                                if (sel) StudioTheme.CoralAccent else StudioTheme.Hairline,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectBrush(brush) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = brush.name,
                                color = StudioTheme.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${brush.defaultSize.roundToInt()}px · ${(brush.defaultOpacity * 100).roundToInt()}%",
                                color = StudioTheme.TextMuted,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                        ) {
                            val path = Path().apply {
                                moveTo(6f, size.height * 0.65f)
                                val steps = 28
                                for (i in 1..steps) {
                                    val t = i / steps.toFloat()
                                    val x = 6f + t * (size.width - 12f)
                                    val y = size.height * 0.5f + sin(t * Math.PI * 2.0).toFloat() * (size.height * 0.28f)
                                    lineTo(x, y)
                                }
                            }
                            drawPath(
                                path = path,
                                color = brushColor.copy(alpha = brush.defaultOpacity.coerceIn(0.35f, 1f)),
                                style = Stroke(
                                    width = (brush.defaultSize * 0.28f).coerceIn(2f, 11f),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Close-Gap & Tolerance Popover for Scanline Flood Fill (`ToolType.FILL`).
 */
@Composable
fun PaintingFillTuningPopover(
    tolerance: Int,
    closeGapPx: Int,
    sampleAllLayers: Boolean,
    onToleranceChange: (Int) -> Unit,
    onCloseGapChange: (Int) -> Unit,
    onSampleAllChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(268.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(16.dp)),
        color = StudioTheme.PanelSurface.copy(alpha = 0.96f),
        tonalElevation = 16.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ColorDrop Fill", color = StudioTheme.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Text("Done", color = StudioTheme.AudioEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onClose() })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Close Gap", color = StudioTheme.TextSecondary, fontSize = 10.sp, modifier = Modifier.width(62.dp))
                Slider(
                    value = closeGapPx.toFloat(),
                    onValueChange = { onCloseGapChange(it.roundToInt()) },
                    valueRange = 0f..6f,
                    steps = 5,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = StudioTheme.AudioEmerald, inactiveTrackColor = StudioTheme.FieldSurface),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${closeGapPx}px", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Tolerance", color = StudioTheme.TextSecondary, fontSize = 10.sp, modifier = Modifier.width(62.dp))
                Slider(
                    value = tolerance.toFloat(),
                    onValueChange = { onToleranceChange(it.roundToInt()) },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = StudioTheme.CoralAccent, inactiveTrackColor = StudioTheme.FieldSurface),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("$tolerance", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sample All Visible Layers", color = StudioTheme.TextSecondary, fontSize = 10.5.sp)
                Switch(
                    checked = sampleAllLayers,
                    onCheckedChange = onSampleAllChange,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = StudioTheme.AudioEmerald)
                )
            }
        }
    }
}
