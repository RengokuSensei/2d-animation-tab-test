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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.frameforge.model.AspectRatioPreset
import com.example.frameforge.model.CanvasBackgroundPreset
import com.example.frameforge.model.ProjectType
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import com.example.frameforge.preflight.HardwareProfile
import com.example.frameforge.ui.a2.A2Theme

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
    hardwareProfile: HardwareProfile? = null,
    onDismiss: () -> Unit,
    onCreate: (NewProjectConfig) -> Unit
) {
    val safeDefaults = remember(hardwareProfile) {
        HardwareDiagnosticsBridge.applyHardwareSafeDefaults(hardwareProfile)
    }
    var selectedMode by remember { mutableStateOf(ProjectType.DRAW) }
    var projectName by remember { mutableStateOf("") }
    var selectedRatio by remember { mutableStateOf(AspectRatioPreset.RATIO_16_9) }
    var customWidthText by remember(safeDefaults) { mutableStateOf(safeDefaults.first.toString()) }
    var customHeightText by remember(safeDefaults) {
        mutableStateOf(if (safeDefaults.first == 1280) "720" else "1080")
    }
    var selectedFps by remember(safeDefaults) { mutableIntStateOf(safeDefaults.second) }
    var selectedFramesText by remember { mutableStateOf("24") }
    var selectedBgPreset by remember { mutableStateOf(CanvasBackgroundPreset.STUDIO_PAPER) }
    var customBgArgb by remember { mutableLongStateOf(0xFF1E293BL) }

    val customSwatches = listOf(
        0xFF1E293BL,
        0xFF064E3BL,
        0xFF311042L,
        0xFF451A03L,
        0xFFFDF6E3L
    )

    val resolvedWidth = customWidthText.toIntOrNull()?.coerceIn(320, 3840) ?: selectedRatio.defaultWidth
    val resolvedHeight = customHeightText.toIntOrNull()?.coerceIn(240, 3840) ?: selectedRatio.defaultHeight
    val resolvedFrames = selectedFramesText.toIntOrNull()?.coerceIn(1, 7200) ?: 24
    val durationSec = resolvedFrames.toFloat() / selectedFps.coerceAtLeast(1).toFloat()
    val riskWarning = hardwareProfile?.wizardRiskWarning(resolvedWidth, resolvedHeight, selectedFps)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(24.dp)),
            color = Color(0xFF131722),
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
                    Column {
                        Text(
                            text = "New Project",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Choose Drawing Studio or Video Editor workspace and canvas specs",
                            color = A2Theme.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Wizard",
                            tint = A2Theme.TextSecondary
                        )
                    }
                }

                // 1. Mode Fork Selector
                Text("1. Studio Workspace Mode", color = A2Theme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModeForkCard(
                        title = "Drawing & 2D Cel",
                        subtitle = "Stylus ink, layers, onion skin, video underlay",
                        icon = Icons.Default.Brush,
                        accent = A2Theme.Accent,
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
                        title = "Video Editor",
                        subtitle = "Dedicated NLE tracks, trim/split, stickers & export",
                        icon = Icons.Default.MovieCreation,
                        accent = A2Theme.Mint,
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
                    label = { Text("Project Name", color = A2Theme.TextSecondary, fontSize = 11.sp) },
                    placeholder = {
                        Text(
                            if (selectedMode == ProjectType.VIDEO) "Video Edit 01" else "Animation Sequence 01",
                            color = A2Theme.TextMuted
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = A2Theme.Accent,
                        unfocusedBorderColor = A2Theme.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // 3. Aspect Ratio & Dimensions
                Text("2. Ratio & Resolution ($resolvedWidth × $resolvedHeight)", color = A2Theme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AspectRatioPreset.entries.forEach { preset ->
                        val isSel = selectedRatio == preset
                        WizardChip(
                            label = preset.label,
                            selected = isSel,
                            accent = A2Theme.Accent
                        ) {
                            selectedRatio = preset
                            if (preset != AspectRatioPreset.CUSTOM) {
                                customWidthText = preset.defaultWidth.toString()
                                customHeightText = preset.defaultHeight.toString()
                            }
                        }
                    }
                    WizardChip(label = "720p", selected = resolvedWidth == 1280 && resolvedHeight == 720, accent = A2Theme.Teal) {
                        selectedRatio = AspectRatioPreset.RATIO_16_9
                        customWidthText = "1280"
                        customHeightText = "720"
                    }
                    WizardChip(label = "4K", selected = resolvedWidth == 3840 && resolvedHeight == 2160, accent = A2Theme.Amber) {
                        selectedRatio = AspectRatioPreset.RATIO_16_9
                        customWidthText = "3840"
                        customHeightText = "2160"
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
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = A2Theme.Accent,
                                unfocusedBorderColor = A2Theme.GlassBorder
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
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = A2Theme.Accent,
                                unfocusedBorderColor = A2Theme.GlassBorder
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 4. Frame Rate & Timeline Length
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("3. Frame Rate", color = A2Theme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(12, 24, 30, 60).forEach { fps ->
                                WizardChip(
                                    label = "${fps}fps",
                                    selected = selectedFps == fps,
                                    accent = A2Theme.Mint
                                ) {
                                    selectedFps = fps
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "4. Frames ($resolvedFrames frames · ${"%.1f".format(durationSec)}s)",
                            color = A2Theme.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(24, 48, 96, 180).forEach { fCount ->
                                WizardChip(
                                    label = "${fCount}f",
                                    selected = selectedFramesText == fCount.toString(),
                                    accent = A2Theme.Amber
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
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = A2Theme.Amber,
                                    unfocusedBorderColor = A2Theme.GlassBorder
                                ),
                                modifier = Modifier.width(84.dp)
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
                            text = "⚠ $riskWarning — still selectable if you want to override.",
                            color = Color(0xFFFCD34D),
                            fontSize = 10.5.sp
                        )
                    }
                }

                // 5. Canvas Background
                Text("5. Background", color = A2Theme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CanvasBackgroundPreset.entries.forEach { bg ->
                        WizardChip(
                            label = bg.label,
                            selected = selectedBgPreset == bg,
                            accent = A2Theme.Accent
                        ) {
                            selectedBgPreset = bg
                        }
                    }
                }
                if (selectedBgPreset == CanvasBackgroundPreset.CUSTOM) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Pick color:", color = A2Theme.TextMuted, fontSize = 10.sp)
                        customSwatches.forEach { swatchArgb ->
                            val isSel = customBgArgb == swatchArgb
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(swatchArgb.toInt()))
                                    .border(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) Color.White else A2Theme.GlassBorder,
                                        shape = CircleShape
                                    )
                                    .clickable { customBgArgb = swatchArgb }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f))
                    ) {
                        Text("Cancel", color = A2Theme.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedMode == ProjectType.VIDEO) A2Theme.Mint else A2Theme.Accent
                        )
                    ) {
                        Text(
                            text = if (selectedMode == ProjectType.VIDEO) "Create Video Project" else "Create Drawing Project",
                            color = A2Theme.Ink950,
                            fontWeight = FontWeight.Bold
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
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else A2Theme.GlassBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = icon, contentDescription = title, tint = accent, modifier = Modifier.size(18.dp))
            Text(text = title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Text(text = subtitle, color = A2Theme.TextMuted, fontSize = 10.sp)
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
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (selected) accent else A2Theme.GlassBorder,
                RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else A2Theme.TextSecondary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
