package com.example.frameforge.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.model.ColorPickerTab
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin color math utilities shared by the Studio Color Disc, Home Wizard, and Video Editor.
 */
object ColorMath {

    data class Hsv(val hue: Float, val saturation: Float, val value: Float, val alpha: Float = 1f)

    enum class HarmonyRule(val label: String) {
        COMPLEMENTARY("Complementary"),
        SPLIT_COMPLEMENTARY("Split Comp"),
        TRIADIC("Triadic"),
        ANALOGOUS("Analogous")
    }

    fun toHsv(color: Color): Hsv {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(color.toArgb(), hsv)
        return Hsv(
            hue = ((hsv[0] % 360f) + 360f) % 360f,
            saturation = hsv[1].coerceIn(0f, 1f),
            value = hsv[2].coerceIn(0f, 1f),
            alpha = color.alpha.coerceIn(0f, 1f)
        )
    }

    fun fromHsv(hue: Float, saturation: Float, value: Float, alpha: Float = 1f): Color {
        val normHue = ((hue % 360f) + 360f) % 360f
        val argb = AndroidColor.HSVToColor(
            (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
            floatArrayOf(normHue, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
        )
        return Color(argb)
    }

    fun formatHex(color: Color, includeAlpha: Boolean = false): String {
        val argb = color.toArgb()
        return if (includeAlpha) {
            "#%08X".format(argb)
        } else {
            "#%06X".format(argb and 0x00FFFFFF)
        }
    }

    fun parseHex(input: String): Color? {
        val cleaned = input.trim().removePrefix("#")
        if (cleaned.length != 6 && cleaned.length != 8) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        val argb = if (cleaned.length == 6) {
            (0xFF000000L or parsed).toInt()
        } else {
            parsed.toInt()
        }
        return Color(argb)
    }

    fun computeHarmony(base: Color, rule: HarmonyRule): List<Color> {
        val hsv = toHsv(base)
        val s = hsv.saturation.coerceAtLeast(0.25f)
        val v = hsv.value.coerceAtLeast(0.25f)
        val offsets = when (rule) {
            HarmonyRule.COMPLEMENTARY -> listOf(0f, 180f)
            HarmonyRule.SPLIT_COMPLEMENTARY -> listOf(0f, 150f, 210f)
            HarmonyRule.TRIADIC -> listOf(0f, 120f, 240f)
            HarmonyRule.ANALOGOUS -> listOf(-30f, 0f, 30f, 60f)
        }
        return offsets.map { delta ->
            fromHsv(hsv.hue + delta, s, v, hsv.alpha)
        }
    }

    val studioPalettes: Map<String, List<Color>> = mapOf(
        "Ink & Paper" to listOf(
            Color(0xFF0D0F14), Color(0xFF1E293B), Color(0xFF475569),
            Color(0xFF94A3B8), Color(0xFFF2F2F5), Color(0xFFFFFFFF)
        ),
        "Anime Skin" to listOf(
            Color(0xFFFFE0BD), Color(0xFFFFCD94), Color(0xFFEAC086),
            Color(0xFFC68642), Color(0xFF8D5524), Color(0xFFE87148)
        ),
        "Vibrant FX" to listOf(
            Color(0xFFE87148), Color(0xFF6C7BFF), Color(0xFF38BDF8),
            Color(0xFF34D399), Color(0xFFF59E0B), Color(0xFFEC4899)
        ),
        "Ghibli Wash" to listOf(
            Color(0xFF2B4C7E), Color(0xFF567EBB), Color(0xFF609966),
            Color(0xFF9DC08B), Color(0xFFEAE0CC), Color(0xFFD97757)
        )
    )
}

/**
 * Shared Pro Obsidian Color Disc & Harmony Panel.
 * Used across PaintingStudioScreen, NewProjectWizardDialog custom paper, and Day 5 vector tools.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioColorDiscPanel(
    selectedColor: Color,
    previousColor: Color = selectedColor,
    recentColors: List<Color> = emptyList(),
    customPalette: List<Color> = emptyList(),
    activeTab: ColorPickerTab = ColorPickerTab.DISC,
    onTabChange: ((ColorPickerTab) -> Unit)? = null,
    onColorSelected: (Color) -> Unit,
    onAddCustomSwatch: ((Color) -> Unit)? = null,
    onRemoveCustomSwatch: ((Color) -> Unit)? = null,
    onActivateEyedropper: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    showAlphaChannel: Boolean = false,
    modifier: Modifier = Modifier
) {
    var localTab by remember(activeTab) { mutableStateOf(activeTab) }
    val initialHsv = remember(selectedColor) { ColorMath.toHsv(selectedColor) }
    var hue by remember(selectedColor) { mutableFloatStateOf(initialHsv.hue) }
    var sat by remember(selectedColor) { mutableFloatStateOf(initialHsv.saturation) }
    var value by remember(selectedColor) { mutableFloatStateOf(initialHsv.value) }
    var alpha by remember(selectedColor) { mutableFloatStateOf(initialHsv.alpha) }
    var hexText by remember(selectedColor) { mutableStateOf(ColorMath.formatHex(selectedColor, showAlphaChannel)) }
    var harmonyRule by remember { mutableStateOf(ColorMath.HarmonyRule.TRIADIC) }

    val currentColor = ColorMath.fromHsv(hue, sat, value, if (showAlphaChannel) alpha else 1f)

    fun emitHsv(h: Float = hue, s: Float = sat, v: Float = value, a: Float = alpha) {
        hue = ((h % 360f) + 360f) % 360f
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        alpha = a.coerceIn(0f, 1f)
        val c = ColorMath.fromHsv(hue, sat, value, if (showAlphaChannel) alpha else 1f)
        hexText = ColorMath.formatHex(c, showAlphaChannel)
        onColorSelected(c)
    }

    Surface(
        modifier = modifier
            .width(300.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(18.dp)),
        color = StudioTheme.PanelSurface.copy(alpha = 0.96f),
        tonalElevation = 18.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Previous vs New Swatch + Eyedropper + Hex + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .size(width = 48.dp, height = 24.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(8.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(previousColor)
                                .clickable { onColorSelected(previousColor) }
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(currentColor)
                        )
                    }
                    Text(
                        text = ColorMath.formatHex(currentColor, showAlphaChannel),
                        color = StudioTheme.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onActivateEyedropper != null) {
                        IconButton(
                            onClick = onActivateEyedropper,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Colorize,
                                contentDescription = "Eyedropper",
                                tint = StudioTheme.AudioCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (onClose != null) {
                        IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Color Disc",
                                tint = StudioTheme.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Tabs: Disc | Classic | Harmony | Palettes
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioTheme.ObsidianBg)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf(
                    ColorPickerTab.DISC,
                    ColorPickerTab.CLASSIC,
                    ColorPickerTab.HARMONY,
                    ColorPickerTab.PALETTES
                ).forEach { tab ->
                    val sel = localTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioTheme.PanelElevated else Color.Transparent)
                            .clickable {
                                localTab = tab
                                onTabChange?.invoke(tab)
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.title,
                            color = if (sel) StudioTheme.CoralAccent else StudioTheme.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            when (localTab) {
                ColorPickerTab.DISC -> {
                    HsvDiscWheel(
                        hue = hue,
                        saturation = sat,
                        value = value,
                        onUpdate = { h, s, v -> emitHsv(h = h, s = s, v = v) },
                        modifier = Modifier
                            .size(196.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                }

                ColorPickerTab.CLASSIC -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HsvSliderRow("Hue", "${hue.roundToInt()}°", hue / 360f, StudioTheme.CoralAccent) {
                            emitHsv(h = it * 360f)
                        }
                        HsvSliderRow("Sat", "${(sat * 100).roundToInt()}%", sat, StudioTheme.VideoIndigo) {
                            emitHsv(s = it)
                        }
                        HsvSliderRow("Val", "${(value * 100).roundToInt()}%", value, StudioTheme.AudioCyan) {
                            emitHsv(v = it)
                        }
                        if (showAlphaChannel) {
                            HsvSliderRow("Alpha", "${(alpha * 100).roundToInt()}%", alpha, StudioTheme.AudioEmerald) {
                                emitHsv(a = it)
                            }
                        }
                        OutlinedTextField(
                            value = hexText,
                            onValueChange = { next ->
                                hexText = next
                                ColorMath.parseHex(next)?.let { parsed ->
                                    val pHsv = ColorMath.toHsv(parsed)
                                    emitHsv(pHsv.hue, pHsv.saturation, pHsv.value, pHsv.alpha)
                                }
                            },
                            label = { Text("Hex Color", fontSize = 10.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = StudioTheme.TextPrimary,
                                unfocusedTextColor = StudioTheme.TextPrimary,
                                focusedBorderColor = StudioTheme.CoralAccent,
                                unfocusedBorderColor = StudioTheme.HairlineBright
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                ColorPickerTab.HARMONY -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ColorMath.HarmonyRule.entries.forEach { rule ->
                                val sel = harmonyRule == rule
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) StudioTheme.CoralAccent.copy(alpha = 0.2f) else StudioTheme.FieldSurface)
                                        .border(
                                            1.dp,
                                            if (sel) StudioTheme.CoralAccent else Color.Transparent,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { harmonyRule = rule }
                                        .padding(vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = rule.label.take(6),
                                        color = if (sel) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        val harmonySwatches = ColorMath.computeHarmony(currentColor, harmonyRule)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            harmonySwatches.forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(swatch)
                                        .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(8.dp))
                                        .clickable {
                                            val h = ColorMath.toHsv(swatch)
                                            emitHsv(h.hue, h.saturation, h.value, alpha)
                                        }
                                )
                            }
                        }
                        HsvDiscWheel(
                            hue = hue,
                            saturation = sat,
                            value = value,
                            onUpdate = { h, s, v -> emitHsv(h = h, s = s, v = v) },
                            modifier = Modifier
                                .size(134.dp)
                                .align(Alignment.CenterHorizontally)
                        )
                    }
                }

                ColorPickerTab.PALETTES, ColorPickerTab.VALUE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (customPalette.isNotEmpty() || onAddCustomSwatch != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Saved Swatches", color = StudioTheme.TextSecondary, fontSize = 10.sp)
                                if (onAddCustomSwatch != null) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(StudioTheme.FieldSurface)
                                            .clickable { onAddCustomSwatch(currentColor) }
                                            .padding(horizontal = 6.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Save Swatch", tint = StudioTheme.CoralAccent, modifier = Modifier.size(12.dp))
                                        Text("Save", color = StudioTheme.TextPrimary, fontSize = 9.5.sp)
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                customPalette.forEach { swatch ->
                                    SwatchDot(
                                        color = swatch,
                                        selected = swatch == currentColor,
                                        onClick = { onColorSelected(swatch) },
                                        onLongClick = { onRemoveCustomSwatch?.invoke(swatch) }
                                    )
                                }
                            }
                        }
                        ColorMath.studioPalettes.forEach { (title, list) ->
                            Text(title, color = StudioTheme.TextMuted, fontSize = 9.5.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                list.forEach { swatch ->
                                    SwatchDot(
                                        color = swatch,
                                        selected = swatch == currentColor,
                                        onClick = { onColorSelected(swatch) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recent colors quick strip
            if (recentColors.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent", color = StudioTheme.TextMuted, fontSize = 9.5.sp)
                    recentColors.take(7).forEach { swatch ->
                        SwatchDot(
                            color = swatch,
                            selected = swatch == currentColor,
                            onClick = { onColorSelected(swatch) },
                            sizeDp = 20
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwatchDot(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    sizeDp: Int = 24
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Color.White else StudioTheme.HairlineBright,
                shape = CircleShape
            )
            .pointerInput(color) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongClick?.invoke() }
                )
            }
    )
}

@Composable
private fun HsvSliderRow(
    label: String,
    valueText: String,
    fraction: Float,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, color = StudioTheme.TextSecondary, fontSize = 10.sp, modifier = Modifier.width(34.dp))
        Slider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = onChange,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accent,
                inactiveTrackColor = StudioTheme.FieldSurface
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
        )
        Text(
            text = valueText,
            color = StudioTheme.TextPrimary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun HsvDiscWheel(
    hue: Float,
    saturation: Float,
    value: Float,
    onUpdate: (Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var boxSizePx by remember { mutableStateOf(0f) }
    var dragZone by remember { mutableStateOf(0) } // 1 = ring, 2 = inner square

    val hueGradientColors = remember {
        (0..360 step 30).map { ColorMath.fromHsv(it.toFloat(), 1f, 1f) }
    }

    fun handleOffset(pos: Offset, isStart: Boolean) {
        if (boxSizePx <= 4f) return
        val cx = boxSizePx / 2f
        val cy = boxSizePx / 2f
        val outerR = cx * 0.96f
        val innerR = cx * 0.72f
        val sqHalf = innerR * 0.66f
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy)

        if (isStart) {
            dragZone = if (dist >= innerR) 1 else 2
        }
        if (dragZone == 1) {
            val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            onUpdate(((angleDeg % 360f) + 360f) % 360f, saturation, value)
        } else if (dragZone == 2) {
            val sx = ((pos.x - (cx - sqHalf)) / (sqHalf * 2f)).coerceIn(0f, 1f)
            val vy = (1f - (pos.y - (cy - sqHalf)) / (sqHalf * 2f)).coerceIn(0f, 1f)
            onUpdate(hue, sx, vy)
        }
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { boxSizePx = min(it.width, it.height).toFloat() }
            .pointerInput(hue, saturation, value) {
                detectTapGestures { offset -> handleOffset(offset, true) }
            }
            .pointerInput(hue, saturation, value) {
                detectDragGestures(
                    onDragStart = { offset -> handleOffset(offset, true) },
                    onDrag = { change, _ ->
                        change.consume()
                        handleOffset(change.position, false)
                    },
                    onDragEnd = { dragZone = 0 },
                    onDragCancel = { dragZone = 0 }
                )
            }
    ) {
        val side = min(size.width, size.height)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = (side / 2f) * 0.96f
        val innerR = (side / 2f) * 0.72f
        val ringWidth = outerR - innerR

        // Hue sweep ring
        drawCircle(
            brush = Brush.sweepGradient(hueGradientColors, center = Offset(cx, cy)),
            radius = (outerR + innerR) / 2f,
            center = Offset(cx, cy),
            style = Stroke(width = ringWidth)
        )

        // Hue thumb
        val hueRad = Math.toRadians(hue.toDouble())
        val midR = (outerR + innerR) / 2f
        val hx = cx + (midR * cos(hueRad)).toFloat()
        val hy = cy + (midR * sin(hueRad)).toFloat()
        drawCircle(Color.White, radius = ringWidth * 0.42f, center = Offset(hx, hy), style = Stroke(2.5.dp.toPx()))

        // Inner SV Square
        val sqHalf = innerR * 0.66f
        val left = cx - sqHalf
        val top = cy - sqHalf
        val sqSize = sqHalf * 2f
        val pureHueColor = ColorMath.fromHsv(hue, 1f, 1f)

        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.White, pureHueColor),
                startX = left,
                endX = left + sqSize
            ),
            topLeft = Offset(left, top),
            size = Size(sqSize, sqSize)
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = top,
                endY = top + sqSize
            ),
            topLeft = Offset(left, top),
            size = Size(sqSize, sqSize)
        )
        drawRect(
            color = StudioTheme.HairlineBright,
            topLeft = Offset(left, top),
            size = Size(sqSize, sqSize),
            style = Stroke(1.dp.toPx())
        )

        // SV thumb
        val svX = left + saturation.coerceIn(0f, 1f) * sqSize
        val svY = top + (1f - value.coerceIn(0f, 1f)) * sqSize
        drawCircle(
            color = if (value > 0.55f && saturation < 0.4f) Color.Black else Color.White,
            radius = 6.dp.toPx(),
            center = Offset(svX, svY),
            style = Stroke(2.dp.toPx())
        )
    }
}

/**
 * ToonCraft / Procreate-inspired Eyedropper Pipette Loupe Overlay.
 * Displays previous color (bottom arc) vs sampled color (top arc) around a center crosshair.
 */
@Composable
fun PipetteLoupeOverlay(
    isVisible: Boolean,
    screenPosition: Offset,
    previousColor: Color,
    sampledColor: Color,
    modifier: Modifier = Modifier
) {
    if (!isVisible) return
    val density = LocalDensity.current
    Canvas(modifier = modifier.fillMaxSize()) {
        val u = density.density
        val radius = 44f * u
        val ringStroke = 10f * u
        // Offset loupe slightly above pointer so finger/stylus never hides sampled target
        val cx = screenPosition.x.coerceIn(radius + 12f * u, (size.width - radius - 12f * u).coerceAtLeast(radius + 12f * u))
        val cy = (screenPosition.y - 68f * u).coerceIn(radius + 12f * u, (size.height - radius - 12f * u).coerceAtLeast(radius + 12f * u))
        val center = Offset(cx, cy)

        drawCircle(Color(0xFFF3F5FA), radius + 3f * u, center, style = Stroke(3f * u))
        drawCircle(Color(0xFF0D0F14), radius, center, style = Stroke(2f * u))

        val ringR = radius - ringStroke / 2f - 1.5f * u
        drawCircle(previousColor, ringR, center, style = Stroke(ringStroke))
        clipRect(cx - radius, cy - radius, cx + radius, cy) {
            drawCircle(sampledColor, ringR, center, style = Stroke(ringStroke))
        }

        // Crosshair over actual sample point
        val p = screenPosition
        drawCircle(Color.White, 8f * u, p, style = Stroke(1.5f * u))
        drawCircle(Color.Black, 9.5f * u, p, style = Stroke(1f * u))
    }
}
