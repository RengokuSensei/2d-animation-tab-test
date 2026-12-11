// FrameForge (AGPL-3.0-only).
// Adaptive Portrait Video Editor docks & shared vertical meter strip.
// Portrait ergonomics inspired by Klipp (GPL-3.0-only, Shell.kt) and
// AbsentMotion (Apache-2.0, shared/kotlin/app/absentmotion/ui/editor/).

package com.example.frameforge.ui.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.audio.StereoLevelMeterBar
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.abs

private val SPEED_STEPS = listOf(0.5f, 1.0f, 1.5f, 2.0f)

private fun nextSpeedValue(current: Float): Float {
    val idx = SPEED_STEPS.indexOfFirst { abs(it - current) < 0.08f }
    return if (idx >= 0) SPEED_STEPS[(idx + 1) % SPEED_STEPS.size] else 1.0f
}

/**
 * Shared slim vertical Stereo L/R dBFS meter & quick voiceover record button.
 * Placed on left of stage in Landscape and right of stage in Portrait.
 */
@Composable
fun VerticalStereoMeterStrip(
    isPlaying: Boolean,
    micLevel: Float,
    isRecordingVoiceover: Boolean,
    onToggleVoiceoverRecording: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(28.dp)
            .fillMaxHeight()
            .background(StudioTheme.SidebarSurface)
            .padding(vertical = 8.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (isRecordingVoiceover) StudioTheme.ErrorRed else StudioTheme.PanelElevated)
                .border(
                    1.dp,
                    if (isRecordingVoiceover) StudioTheme.ErrorRed else StudioTheme.HairlineBright,
                    RoundedCornerShape(6.dp)
                )
                .clickable(onClick = onToggleVoiceoverRecording)
                .testTag("quick_voiceover_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isRecordingVoiceover) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = if (isRecordingVoiceover) "Stop Voiceover" else "Record Voiceover",
                tint = if (isRecordingVoiceover) Color.White else StudioTheme.AudioEmerald,
                modifier = Modifier.size(13.dp)
            )
        }
        StereoLevelMeterBar(
            playing = isPlaying,
            recordingLevel = micLevel,
            isRecording = isRecordingVoiceover,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
        Text("L R", color = StudioTheme.TextMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Compact Portrait editing & stage tool strip (wired exclusively to real existing handlers).
 */
@Composable
fun PortraitEditorToolStrip(
    activeTool: VideoLeftTool,
    magneticSnap: Boolean,
    showGrid: Boolean,
    showTransformBox: Boolean,
    hasSelectedClip: Boolean,
    hasSelectedVisualClip: Boolean,
    hasKeyframeAtPlayhead: Boolean,
    onSelectTool: (VideoLeftTool) -> Unit,
    onToggleMagneticSnap: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleTransformBox: () -> Unit,
    onResetStageFit: () -> Unit,
    onSplitAtPlayhead: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onDeleteSelected: () -> Unit,
    onRippleDeleteSelected: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(StudioTheme.SidebarSurface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp)
            .testTag("portrait_tool_strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ToolChip(
            icon = Icons.Default.NearMe,
            label = "Select",
            active = activeTool == VideoLeftTool.SELECT,
            accent = StudioTheme.VideoIndigo,
            onClick = { onSelectTool(VideoLeftTool.SELECT) }
        )
        ToolChip(
            icon = Icons.Default.ContentCut,
            label = "Razor",
            active = activeTool == VideoLeftTool.RAZOR,
            accent = StudioTheme.CoralAccent,
            onClick = { onSelectTool(VideoLeftTool.RAZOR) }
        )
        ToolChip(
            icon = Icons.Default.Link,
            label = "Snap",
            active = magneticSnap,
            accent = StudioTheme.CoralAccent,
            onClick = onToggleMagneticSnap
        )
        ToolChip(
            icon = Icons.Default.GridOn,
            label = "Grid",
            active = showGrid,
            accent = StudioTheme.VideoIndigo,
            onClick = onToggleGrid
        )
        ToolChip(
            icon = Icons.Default.CropFree,
            label = "Box",
            active = showTransformBox,
            accent = StudioTheme.VideoIndigo,
            onClick = onToggleTransformBox
        )
        ToolChip(
            icon = Icons.Default.CenterFocusStrong,
            label = "Fit",
            active = false,
            accent = StudioTheme.TextSecondary,
            onClick = onResetStageFit
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(20.dp)
                .background(StudioTheme.HairlineBright)
        )
        ToolChip(
            icon = Icons.Default.ContentCut,
            label = "Split",
            active = false,
            accent = StudioTheme.TextPrimary,
            onClick = onSplitAtPlayhead
        )
        ToolChip(
            icon = Icons.Default.ContentCopy,
            label = "Dup",
            active = false,
            enabled = hasSelectedClip,
            accent = StudioTheme.AudioCyan,
            onClick = onDuplicateSelected
        )
        ToolChip(
            icon = Icons.Default.Diamond,
            label = "Key",
            active = hasKeyframeAtPlayhead,
            enabled = hasSelectedVisualClip,
            accent = StudioTheme.WarnAmber,
            onClick = onToggleKeyframeAtPlayhead
        )
        ToolChip(
            icon = Icons.Default.DeleteOutline,
            label = "Del",
            active = false,
            enabled = hasSelectedClip,
            accent = StudioTheme.ErrorRed,
            onClick = onDeleteSelected
        )
        ToolChip(
            icon = Icons.Default.Delete,
            label = "Ripple",
            active = false,
            enabled = hasSelectedClip,
            accent = StudioTheme.ErrorRed,
            onClick = onRippleDeleteSelected
        )
    }
}

/**
 * Context quick-action bar above the Portrait bottom dock when a visual or audio clip is selected.
 */
@Composable
fun PortraitClipQuickBar(
    selectedVisualClip: NleVisualClip?,
    selectedAudioClip: NleAudioClip?,
    hasKeyframeAtPlayhead: Boolean,
    canEditCutTransition: Boolean = false,
    onCycleVisualSpeed: (String, Float) -> Unit,
    onCycleAudioSpeed: (String, Float) -> Unit,
    onSplitSelected: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onUngroupClip: (String) -> Unit = {},
    onOpenTransitionPicker: (Boolean, String) -> Unit = { _, _ -> },
    onDeleteSelected: () -> Unit,
    onRippleDeleteSelected: () -> Unit,
    onOpenInspector: () -> Unit
) {
    val isVisual = selectedVisualClip != null
    val title = selectedVisualClip?.title ?: selectedAudioClip?.title ?: return
    val speedSupported = (selectedVisualClip?.kind == VisualClipKind.VIDEO) || (selectedAudioClip != null)
    val currentSpeed = selectedVisualClip?.speed ?: selectedAudioClip?.speed ?: 1.0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(StudioTheme.PanelSurface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp)
            .testTag("portrait_clip_quick_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            color = if (isVisual) StudioTheme.VideoIndigo else StudioTheme.AudioCyan,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 110.dp)
        )
        if (speedSupported) {
            ToolChip(
                icon = Icons.Default.Speed,
                label = "%.1fx".format(currentSpeed),
                active = abs(currentSpeed - 1.0f) > 0.05f,
                accent = StudioTheme.VideoIndigo,
                onClick = {
                    val next = nextSpeedValue(currentSpeed)
                    if (selectedVisualClip != null) {
                        onCycleVisualSpeed(selectedVisualClip.id, next)
                    } else if (selectedAudioClip != null) {
                        onCycleAudioSpeed(selectedAudioClip.id, next)
                    }
                }
            )
        }
        ToolChip(
            icon = Icons.Default.ContentCut,
            label = "Split",
            active = false,
            accent = StudioTheme.TextPrimary,
            onClick = onSplitSelected
        )
        ToolChip(
            icon = Icons.Default.ContentCopy,
            label = "Dup",
            active = false,
            accent = StudioTheme.AudioCyan,
            onClick = onDuplicateSelected
        )
        if (isVisual) {
            ToolChip(
                icon = Icons.Default.Diamond,
                label = "Key",
                active = hasKeyframeAtPlayhead,
                accent = StudioTheme.WarnAmber,
                onClick = onToggleKeyframeAtPlayhead
            )
            if (selectedVisualClip?.kind == VisualClipKind.GROUP) {
                ToolChip(
                    icon = Icons.Default.Layers,
                    label = "Ungroup",
                    active = false,
                    accent = StudioTheme.AudioEmerald,
                    onClick = { onUngroupClip(selectedVisualClip.id) }
                )
            }
        }
        if (canEditCutTransition ||
            selectedVisualClip?.inTransition != null ||
            selectedAudioClip?.inTransition != null
        ) {
            val activeTr = selectedVisualClip?.inTransition != null || selectedAudioClip?.inTransition != null
            val targetId = selectedVisualClip?.id ?: selectedAudioClip?.id
            if (targetId != null) {
                ToolChip(
                    icon = Icons.Default.AutoAwesome,
                    label = "Trans",
                    active = activeTr,
                    accent = if (isVisual) StudioTheme.CoralAccent else StudioTheme.AudioCyan,
                    onClick = { onOpenTransitionPicker(!isVisual, targetId) }
                )
            }
        }
        ToolChip(
            icon = Icons.Default.DeleteOutline,
            label = "Del",
            active = false,
            accent = StudioTheme.ErrorRed,
            onClick = onDeleteSelected
        )
        ToolChip(
            icon = Icons.Default.Delete,
            label = "Ripple",
            active = false,
            accent = StudioTheme.ErrorRed,
            onClick = onRippleDeleteSelected
        )
        ToolChip(
            icon = Icons.Default.Tune,
            label = "Inspect",
            active = false,
            accent = StudioTheme.CoralAccent,
            onClick = onOpenInspector
        )
    }
}

/**
 * Thumb-reachable bottom tab bar for Portrait mode.
 */
@Composable
fun PortraitBottomDock(
    activeTab: VideoDrawerTab?,
    onSelectTab: (VideoDrawerTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(StudioTheme.SidebarSurface)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("portrait_bottom_dock"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VideoDrawerTab.entries.forEach { tab ->
            val selected = activeTab == tab
            val accent = when (tab) {
                VideoDrawerTab.MEDIA -> StudioTheme.VideoIndigo
                VideoDrawerTab.AUDIO -> StudioTheme.AudioCyan
                VideoDrawerTab.TEXT -> Color(0xFF4CC9F0)
                VideoDrawerTab.STICKER -> StudioTheme.CoralAccent
                VideoDrawerTab.INSPECT -> StudioTheme.AudioEmerald
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) accent.copy(alpha = 0.22f) else StudioTheme.PanelSurface)
                    .border(
                        1.dp,
                        if (selected) accent else StudioTheme.Hairline,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectTab(tab) }
                    .testTag("portrait_dock_${tab.name.lowercase()}"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = if (selected) accent else StudioTheme.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = tab.label,
                    color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ToolChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else StudioTheme.PanelElevated)
            .border(
                1.dp,
                if (active) accent else StudioTheme.Hairline,
                RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else if (enabled) StudioTheme.TextPrimary else StudioTheme.TextMuted,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            color = if (active) accent else StudioTheme.TextPrimary,
            fontSize = 10.sp,
            fontFamily = if (label.endsWith("x")) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
