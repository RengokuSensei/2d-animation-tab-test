package com.example.frameforge.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.frameforge.model.AspectRatioPreset
import com.example.frameforge.model.CanvasBackgroundPreset
import com.example.frameforge.model.ProjectType
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import com.example.frameforge.preflight.HardwareProfile
import com.example.frameforge.ui.theme.CheckerboardSwatchCanvas
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme

data class NewProjectConfig(
    val name: String,
    val projectType: ProjectType,
    val aspectRatioLabel: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val totalFrames: Int,
    val backgroundPreset: CanvasBackgroundPreset,
    val backgroundColorArgb: Long
)

@Composable
fun NewProjectWizardDialog(
    initialMode: ProjectType = ProjectType.DRAW,
    hardwareProfile: HardwareProfile? = null,
    onDismiss: () -> Unit,
    onCreate: (NewProjectConfig) -> Unit
) {
    val safeDefaults = remember(hardwareProfile) {
        HardwareDiagnosticsBridge.applyHardwareSafeDefaults(hardwareProfile)
    }
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var projectName by remember { mutableStateOf("") }
    var selectedRatio by remember { mutableStateOf(AspectRatioPreset.RATIO_16_9) }
    var customWidthText by remember(safeDefaults) { mutableStateOf(safeDefaults.first.toString()) }
    var customHeightText by remember(safeDefaults) {
        mutableStateOf(if (safeDefaults.first == 1280) "720" else "1080")
    }
    var selectedFps by remember(initialMode, safeDefaults) {
        mutableIntStateOf(
            if (initialMode == ProjectType.VIDEO) safeDefaults.second.coerceAtLeast(30).coerceAtMost(60)
            else safeDefaults.second
        )
    }
    var selectedFramesText by remember(initialMode) {
        mutableStateOf(if (initialMode == ProjectType.VIDEO) "150" else "24")
    }
    var selectedBgPreset by remember(initialMode) {
        mutableStateOf(
            if (initialMode == ProjectType.VIDEO) CanvasBackgroundPreset.PURE_BLACK
            else CanvasBackgroundPreset.STUDIO_PAPER
        )
    }
    var customBgArgb by remember { mutableLongStateOf(0xFF1E293BL) }
    var isCustomColorDiscOpen by remember { mutableStateOf(false) }

    val customSwatches = listOf(0xFF1E293BL, 0xFF064E3BL, 0xFF311042L, 0xFF451A03L, 0xFFFDF6E3L)

    val resolvedWidth = customWidthText.toIntOrNull()?.coerceIn(320, 3840) ?: selectedRatio.defaultWidth
    val resolvedHeight = customHeightText.toIntOrNull()?.coerceIn(240, 3840) ?: selectedRatio.defaultHeight
    val resolvedFrames = selectedFramesText.toIntOrNull()?.coerceIn(1, 7200) ?: 24
    val durationLabel = StudioTheme.formatDurationMmSs(resolvedFrames, selectedFps)
    val durationSec = resolvedFrames.toFloat() / selectedFps.coerceAtLeast(1).toFloat()
    val riskWarning = hardwareProfile?.wizardRiskWarning(resolvedWidth, resolvedHeight, selectedFps)

    val activeAccent = if (selectedMode == ProjectType.VIDEO) StudioTheme.VideoIndigo else StudioTheme.CoralAccent

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 660.dp)
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(20.dp)),
            color = StudioTheme.PanelSurface,
            tonalElevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "New Project Setup",
                            color = StudioTheme.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Configure studio workspace, aspect ratio, frame rate & background",
                            color = StudioTheme.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Wizard",
                            tint = StudioTheme.TextSecondary
                        )
                    }
                }

                StudioHairlineHorizontal()

                // 1. Mode Selector
                Text("Workspace Mode", color = StudioTheme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModeForkCard(
                        title = "2D Paint & Cel Animation",
                        subtitle = "Stylus layers, close-gap fill, onion skin & video underlay",
                        icon = Icons.Default.Brush,
                        accent = StudioTheme.CoralAccent,
                        selected = selectedMode == ProjectType.DRAW,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedMode = ProjectType.DRAW
                            if (selectedBgPreset == CanvasBackgroundPreset.PURE_BLACK) {
                                selectedBgPreset = CanvasBackgroundPreset.STUDIO_PAPER
                            }
                            if (selectedFps == 30 && selectedFramesText == "150") {
                                selectedFps = 24
                                selectedFramesText = "24"
                            }
                        }
                    )
                    ModeForkCard(
                        title = "Multi-Track Video Editor",
                        subtitle = "Stacked V/A tracks, audio mix, stickers, FX & Media3 export",
                        icon = Icons.Default.MovieCreation,
                        accent = StudioTheme.VideoIndigo,
                        selected = selectedMode == ProjectType.VIDEO,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedMode = ProjectType.VIDEO
                            if (selectedBgPreset == CanvasBackgroundPreset.STUDIO_PAPER) {
                                selectedBgPreset = CanvasBackgroundPreset.PURE_BLACK
                            }
                            if (selectedFps == 24 && selectedFramesText == "24") {
                                selectedFps = 30
                                selectedFramesText = "150"
                            }
                        }
                    )
                }

                // 2. Project Name
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    singleLine = true,
                    label = { Text("Project Title", color = StudioTheme.TextSecondary, fontSize = 11.sp) },
                    placeholder = {
                        Text(
                            if (selectedMode == ProjectType.VIDEO) "Video Edit 01" else "Animation Sequence 01",
                            color = StudioTheme.TextMuted
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = StudioTheme.TextPrimary,
                        unfocusedTextColor = StudioTheme.TextPrimary,
                        focusedBorderColor = activeAccent,
                        unfocusedBorderColor = StudioTheme.HairlineBright
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // 3. Aspect Ratio Cards + Quick Tier
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Aspect Ratio ($resolvedWidth × $resolvedHeight)",
                        color = StudioTheme.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WizardChip("720p", resolvedWidth == 1280 && resolvedHeight == 720, activeAccent) {
                            selectedRatio = AspectRatioPreset.RATIO_16_9
                            customWidthText = "1280"
                            customHeightText = "720"
                        }
                        WizardChip("1080p", resolvedWidth == 1920 && resolvedHeight == 1080, activeAccent) {
                            selectedRatio = AspectRatioPreset.RATIO_16_9
                            customWidthText = "1920"
                            customHeightText = "1080"
                        }
                        WizardChip("4K", resolvedWidth == 3840 && resolvedHeight == 2160, StudioTheme.WarnAmber) {
                            selectedRatio = AspectRatioPreset.RATIO_16_9
                            customWidthText = "3840"
                            customHeightText = "2160"
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AspectRatioPreset.entries.forEach { preset ->
                        AspectWireframeCard(
                            preset = preset,
                            selected = selectedRatio == preset,
                            accent = activeAccent
                        ) {
                            selectedRatio = preset
                            if (preset != AspectRatioPreset.CUSTOM) {
                                customWidthText = preset.defaultWidth.toString()
                                customHeightText = preset.defaultHeight.toString()
                            }
                        }
                    }
                }

                if (selectedRatio == AspectRatioPreset.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = customWidthText,
                            onValueChange = { customWidthText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Width (px)", fontSize = 10.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = StudioTheme.TextPrimary,
                                unfocusedTextColor = StudioTheme.TextPrimary,
                                focusedBorderColor = activeAccent,
                                unfocusedBorderColor = StudioTheme.HairlineBright
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customHeightText,
                            onValueChange = { customHeightText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Height (px)", fontSize = 10.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = StudioTheme.TextPrimary,
                                unfocusedTextColor = StudioTheme.TextPrimary,
                                focusedBorderColor = activeAccent,
                                unfocusedBorderColor = StudioTheme.HairlineBright
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 4. Frame Rate & Duration
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Frame Rate", color = StudioTheme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(12, 24, 30, 60).forEach { fps ->
                                WizardChip(
                                    label = "${fps} fps",
                                    selected = selectedFps == fps,
                                    accent = activeAccent
                                ) {
                                    selectedFps = fps
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Timeline Length ($durationLabel · ${"%.1f".format(durationSec)}s)",
                            color = StudioTheme.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(24, 48, 96, 150).forEach { fCount ->
                                WizardChip(
                                    label = "${fCount}f",
                                    selected = selectedFramesText == fCount.toString(),
                                    accent = activeAccent
                                ) {
                                    selectedFramesText = fCount.toString()
                                }
                            }
                            OutlinedTextField(
                                value = selectedFramesText,
                                onValueChange = { selectedFramesText = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = StudioTheme.TextPrimary,
                                    unfocusedTextColor = StudioTheme.TextPrimary,
                                    focusedBorderColor = activeAccent,
                                    unfocusedBorderColor = StudioTheme.HairlineBright
                                ),
                                modifier = Modifier.width(74.dp)
                            )
                        }
                    }
                }

                if (!riskWarning.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x26F59E0B))
                            .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "$riskWarning — selectable if you want to override.",
                            color = Color(0xFFFCD34D),
                            fontSize = 10.5.sp
                        )
                    }
                }

                // 5. Canvas Background Visual Tiles
                Text("Canvas Background", color = StudioTheme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CanvasBackgroundPreset.entries.forEach { bg ->
                        val isSel = selectedBgPreset == bg
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) activeAccent.copy(alpha = 0.2f) else StudioTheme.PanelElevated)
                                .border(
                                    1.dp,
                                    if (isSel) activeAccent else StudioTheme.Hairline,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedBgPreset = bg }
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(4.dp))
                            ) {
                                if (bg.isTransparent) {
                                    CheckerboardSwatchCanvas(modifier = Modifier.matchParentSize(), cellSize = 4.dp)
                                } else {
                                    val c = if (bg == CanvasBackgroundPreset.CUSTOM) Color(customBgArgb.toInt())
                                    else Color(bg.colorArgb.toInt())
                                    Box(modifier = Modifier.matchParentSize().background(c))
                                }
                            }
                            Text(
                                text = bg.label,
                                color = if (isSel) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                if (selectedBgPreset == CanvasBackgroundPreset.CUSTOM) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Custom swatch:", color = StudioTheme.TextMuted, fontSize = 10.sp)
                        customSwatches.forEach { swatchArgb ->
                            val isSel = customBgArgb == swatchArgb
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(swatchArgb.toInt()))
                                    .border(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) Color.White else StudioTheme.HairlineBright,
                                        shape = CircleShape
                                    )
                                    .clickable { customBgArgb = swatchArgb }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioTheme.PanelElevated)
                                .border(1.dp, activeAccent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .clickable { isCustomColorDiscOpen = !isCustomColorDiscOpen }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isCustomColorDiscOpen) "Hide Disc" else "Color Disc",
                                color = StudioTheme.TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (isCustomColorDiscOpen) {
                        com.example.frameforge.ui.components.StudioColorDiscPanel(
                            selectedColor = Color(customBgArgb.toInt()),
                            onColorSelected = { customBgArgb = it.toArgb().toLong() and 0xFFFFFFFFL },
                            onClose = { isCustomColorDiscOpen = false }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Footer Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.PanelElevated),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancel", color = StudioTheme.TextSecondary)
                    }
                    Button(
                        onClick = {
                            val chosenColor = if (selectedBgPreset == CanvasBackgroundPreset.CUSTOM) {
                                customBgArgb
                            } else {
                                selectedBgPreset.colorArgb
                            }
                            onCreate(
                                NewProjectConfig(
                                    name = projectName.trim().ifBlank {
                                        if (selectedMode == ProjectType.VIDEO) "Video Edit 01" else "Animation Sequence 01"
                                    },
                                    projectType = selectedMode,
                                    aspectRatioLabel = selectedRatio.label,
                                    width = resolvedWidth,
                                    height = resolvedHeight,
                                    fps = selectedFps,
                                    totalFrames = resolvedFrames,
                                    backgroundPreset = selectedBgPreset,
                                    backgroundColorArgb = chosenColor
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = activeAccent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (selectedMode == ProjectType.VIDEO) "Create Video Workspace" else "Create Drawing Workspace",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeForkCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else StudioTheme.PanelElevated)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else StudioTheme.Hairline,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = title, tint = accent, modifier = Modifier.size(20.dp))
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
        }
        Text(
            text = title,
            color = StudioTheme.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            color = StudioTheme.TextSecondary,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AspectWireframeCard(
    preset: AspectRatioPreset,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val frameW: Int
    val frameH: Int
    when (preset) {
        AspectRatioPreset.RATIO_16_9 -> { frameW = 28; frameH = 16 }
        AspectRatioPreset.RATIO_9_16 -> { frameW = 14; frameH = 24 }
        AspectRatioPreset.RATIO_1_1 -> { frameW = 20; frameH = 20 }
        AspectRatioPreset.RATIO_4_3 -> { frameW = 24; frameH = 18 }
        AspectRatioPreset.CUSTOM -> { frameW = 22; frameH = 16 }
    }
    Column(
        modifier = Modifier
            .width(92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else StudioTheme.PanelElevated)
            .border(
                1.dp,
                if (selected) accent else StudioTheme.Hairline,
                RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(width = frameW.dp, height = frameH.dp)
                    .border(
                        1.5.dp,
                        if (selected) accent else StudioTheme.TextSecondary,
                        RoundedCornerShape(3.dp)
                    )
            )
        }
        Text(
            text = preset.label.substringBefore(" "),
            color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun WizardChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else StudioTheme.PanelElevated)
            .border(
                1.dp,
                if (selected) accent else StudioTheme.Hairline,
                RoundedCornerShape(9.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
