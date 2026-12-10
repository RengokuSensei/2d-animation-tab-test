package com.example.frameforge.ui.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.MotionEasingPreset
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.motion.MotionKeyframeEngine
import com.example.frameforge.motion.MotionKeyframeInspectorSection
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun VideoEditorTopBar(
    project: AnimationProject,
    headerMode: VideoHeaderMode,
    canUndo: Boolean,
    canRedo: Boolean,
    onNavigateHome: () -> Unit,
    onChangeMode: (VideoHeaderMode) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExport: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(StudioTheme.SidebarSurface)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Home + Project Badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(onClick = onNavigateHome, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Home",
                    tint = StudioTheme.TextPrimary
                )
            }
            Column(modifier = Modifier.widthIn(max = 180.dp)) {
                Text(
                    text = project.name,
                    color = StudioTheme.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.canvasWidth}×${project.canvasHeight} · ${project.fps} fps",
                    color = StudioTheme.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Center: Mode Switcher (wired Edit / Inspector)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.PanelSurface)
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            VideoHeaderMode.entries.forEach { mode ->
                val selected = headerMode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (selected) StudioTheme.PanelElevated else Color.Transparent)
                        .clickable { onChangeMode(mode) }
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        // Right: Undo/Redo, Save, Diagnostics, Coral Export
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (canUndo) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (canRedo) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onSave, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.Save,
                    contentDescription = "Save Project",
                    tint = StudioTheme.AudioEmerald,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Diagnostics",
                    tint = StudioTheme.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Button(
                onClick = onOpenExport,
                colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.CoralAccent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun VideoEditorLeftRail(
    activeTool: VideoLeftTool,
    showGrid: Boolean,
    magneticSnap: Boolean,
    showTransformBox: Boolean,
    onSelectTool: (VideoLeftTool) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleMagneticSnap: () -> Unit,
    onToggleTransformBox: () -> Unit,
    onResetStageFit: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(StudioTheme.SidebarSurface)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LeftRailToolButton(
                icon = Icons.Default.GridOn,
                label = "Grid",
                active = showGrid,
                activeColor = StudioTheme.VideoIndigo,
                onClick = onToggleGrid
            )
            LeftRailToolButton(
                icon = Icons.Default.Link,
                label = "Snap",
                active = magneticSnap,
                activeColor = StudioTheme.CoralAccent,
                onClick = onToggleMagneticSnap
            )
            LeftRailToolButton(
                icon = Icons.Default.NearMe,
                label = "Select",
                active = activeTool == VideoLeftTool.SELECT,
                activeColor = StudioTheme.VideoIndigo,
                onClick = { onSelectTool(VideoLeftTool.SELECT) }
            )
            LeftRailToolButton(
                icon = Icons.Default.ContentCut,
                label = "Razor",
                active = activeTool == VideoLeftTool.RAZOR,
                activeColor = StudioTheme.CoralAccent,
                onClick = { onSelectTool(VideoLeftTool.RAZOR) }
            )
            LeftRailToolButton(
                icon = Icons.Default.CropFree,
                label = "Box",
                active = showTransformBox,
                activeColor = StudioTheme.VideoIndigo,
                onClick = onToggleTransformBox
            )
            LeftRailToolButton(
                icon = Icons.Default.CenterFocusStrong,
                label = "Fit",
                active = false,
                activeColor = StudioTheme.VideoIndigo,
                onClick = onResetStageFit
            )
        }
    }
}

@Composable
private fun LeftRailToolButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) activeColor.copy(alpha = 0.22f) else StudioTheme.PanelSurface)
            .border(
                1.dp,
                if (active) activeColor else StudioTheme.Hairline,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) activeColor else StudioTheme.TextSecondary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
fun VideoEditorRightSide(
    activeTab: VideoDrawerTab?,
    project: AnimationProject,
    timelineMs: Long = 0L,
    selectedTrack: NleVideoTrack?,
    selectedClip: NleVisualClip?,
    selectedAudioTrack: NleAudioTrack?,
    selectedAudioClip: NleAudioClip?,
    isRecordingVoiceover: Boolean,
    micLevel: Float,
    micElapsedMs: Long,
    drawProjects: List<SavedProjectSummary>,
    onSelectTab: (VideoDrawerTab) -> Unit,
    onCloseDrawer: () -> Unit,
    onImportVideo: () -> Unit,
    onImportAudio: () -> Unit,
    onToggleVoiceoverRecording: () -> Unit,
    onImportDrawingStickerProject: (String) -> Unit,
    onImportImageSticker: () -> Unit,
    onSelectAndJumpToClip: (NleVisualClip) -> Unit,
    onSelectAndJumpToAudioClip: (NleAudioClip) -> Unit,
    onAddAudioTrack: () -> Unit,
    onToggleAudioMute: (String) -> Unit,
    onToggleAudioSolo: (String) -> Unit,
    onSetAudioTrackVolume: (String, Float) -> Unit,
    onSetAudioTrackPan: (String, Float) -> Unit,
    onDeleteEmptyAudioTrack: (String) -> Unit,
    onSplitClip: (String) -> Unit,
    onDuplicateClip: (String) -> Unit = {},
    onSetClipSpeed: (String, Float) -> Unit,
    onDeleteClip: (String) -> Unit,
    onRippleDeleteClip: (String) -> Unit = {},
    onMoveClipToTrack: (String, String) -> Unit = { _, _ -> },
    onBeginTransformEdit: () -> Unit,
    onUpdateClipTransform: (String, NleTransform) -> Unit,
    onSetTrackOpacity: (String, Float) -> Unit,
    onBeginAudioEdit: () -> Unit,
    onUpdateAudioClipParams: (String, Float?, Long?, Long?, Float?) -> Unit,
    onSplitAudioClip: (String) -> Unit,
    onDuplicateAudioClip: (String) -> Unit = {},
    onDeleteAudioClip: (String) -> Unit,
    onRippleDeleteAudioClip: (String) -> Unit = {},
    onMoveAudioClipToTrack: (String, String) -> Unit = { _, _ -> },
    onJumpToTimelineMs: (Long) -> Unit = {},
    onToggleKeyframeAtPlayhead: (String) -> Unit = {},
    onClearAllKeyframes: (String) -> Unit = {},
    onUpdateSegmentCurve: (String, Long, MotionEasingPreset, Float, Float, Float, Float) -> Unit = { _, _, _, _, _, _, _ -> },
    renderDrawer: Boolean = true,
    renderRail: Boolean = true
) {
    Row(modifier = Modifier.fillMaxHeight()) {
        if (renderDrawer && activeTab != null) {
            Column(
                modifier = Modifier
                    .width(276.dp)
                    .fillMaxHeight()
                    .background(StudioTheme.PanelSurface)
                    .border(1.dp, StudioTheme.Hairline)
            ) {
                // Drawer header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (activeTab) {
                            VideoDrawerTab.MEDIA -> "Media & Clips"
                            VideoDrawerTab.AUDIO -> "Audio & Voiceover"
                            VideoDrawerTab.STICKER -> "Drawing Stickers"
                            VideoDrawerTab.INSPECT -> "Transform & Inspector"
                        },
                        color = StudioTheme.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onCloseDrawer, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Drawer", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
                StudioHairlineHorizontal()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (activeTab) {
                        VideoDrawerTab.MEDIA -> MediaDrawerContent(
                            project = project,
                            selectedClipId = selectedClip?.id,
                            onImportVideo = onImportVideo,
                            onSelectAndJump = onSelectAndJumpToClip,
                            onSplitClip = onSplitClip,
                            onDuplicateClip = onDuplicateClip,
                            onDeleteClip = onDeleteClip,
                            onRippleDeleteClip = onRippleDeleteClip
                        )
                        VideoDrawerTab.AUDIO -> AudioDrawerContent(
                            project = project,
                            selectedAudioTrack = selectedAudioTrack,
                            selectedAudioClip = selectedAudioClip,
                            isRecordingVoiceover = isRecordingVoiceover,
                            micLevel = micLevel,
                            micElapsedMs = micElapsedMs,
                            onImportAudio = onImportAudio,
                            onToggleVoiceoverRecording = onToggleVoiceoverRecording,
                            onSelectAndJump = onSelectAndJumpToAudioClip,
                            onAddAudioTrack = onAddAudioTrack,
                            onToggleMute = onToggleAudioMute,
                            onToggleSolo = onToggleAudioSolo,
                            onSetTrackVolume = onSetAudioTrackVolume,
                            onSetTrackPan = onSetAudioTrackPan,
                            onDeleteEmptyTrack = onDeleteEmptyAudioTrack,
                            onBeginAudioEdit = onBeginAudioEdit,
                            onUpdateAudioClipParams = onUpdateAudioClipParams,
                            onSplitAudioClip = onSplitAudioClip,
                            onDuplicateAudioClip = onDuplicateAudioClip,
                            onDeleteAudioClip = onDeleteAudioClip,
                            onRippleDeleteAudioClip = onRippleDeleteAudioClip,
                            onMoveAudioClipToTrack = onMoveAudioClipToTrack
                        )
                        VideoDrawerTab.STICKER -> StickerDrawerContent(
                            drawProjects = drawProjects,
                            onImportDrawingProject = onImportDrawingStickerProject,
                            onImportImageSticker = onImportImageSticker
                        )
                        VideoDrawerTab.INSPECT -> InspectorDrawerContent(
                            project = project,
                            timelineMs = timelineMs,
                            selectedTrack = selectedTrack,
                            selectedClip = selectedClip,
                            selectedAudioTrack = selectedAudioTrack,
                            selectedAudioClip = selectedAudioClip,
                            onSetClipSpeed = onSetClipSpeed,
                            onBeginTransform = onBeginTransformEdit,
                            onUpdateTransform = onUpdateClipTransform,
                            onSetTrackOpacity = onSetTrackOpacity,
                            onDuplicateClip = onDuplicateClip,
                            onDeleteClip = onDeleteClip,
                            onRippleDeleteClip = onRippleDeleteClip,
                            onMoveClipToTrack = onMoveClipToTrack,
                            onBeginAudioEdit = onBeginAudioEdit,
                            onUpdateAudioClipParams = onUpdateAudioClipParams,
                            onSplitAudioClip = onSplitAudioClip,
                            onDuplicateAudioClip = onDuplicateAudioClip,
                            onDeleteAudioClip = onDeleteAudioClip,
                            onRippleDeleteAudioClip = onRippleDeleteAudioClip,
                            onMoveAudioClipToTrack = onMoveAudioClipToTrack,
                            onJumpToTimelineMs = onJumpToTimelineMs,
                            onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                            onClearAllKeyframes = onClearAllKeyframes,
                            onUpdateSegmentCurve = onUpdateSegmentCurve
                        )
                    }
                }
            }
        }

        // Far-right Vertical Rail
        if (renderRail) {
            Column(
                modifier = Modifier
                    .width(56.dp)
                    .fillMaxHeight()
                    .background(StudioTheme.SidebarSurface)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VideoDrawerTab.entries.forEach { tab ->
                    val isSelected = activeTab == tab
                    Column(
                        modifier = Modifier
                            .size(width = 46.dp, height = 52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) StudioTheme.VideoIndigo.copy(alpha = 0.22f) else StudioTheme.PanelSurface)
                            .border(
                                1.dp,
                                if (isSelected) StudioTheme.VideoIndigo else StudioTheme.Hairline,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectTab(tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) StudioTheme.VideoIndigo else StudioTheme.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tab.label,
                            color = if (isSelected) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                            fontSize = 8.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaDrawerContent(
    project: AnimationProject,
    selectedClipId: String?,
    onImportVideo: () -> Unit,
    onSelectAndJump: (NleVisualClip) -> Unit,
    onSplitClip: (String) -> Unit,
    onDuplicateClip: (String) -> Unit,
    onDeleteClip: (String) -> Unit,
    onRippleDeleteClip: (String) -> Unit
) {
    Button(
        onClick = onImportVideo,
        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.VideoIndigo),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Import Video (MP4)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }

    val allClips = project.resolvedVideoTracks().sortedBy { it.zOrder }.flatMap { track ->
        track.clips.map { track to it }
    }
    if (allClips.isEmpty()) {
        Text(
            text = "No clips yet. Tap 'Import Video (MP4)' to add footage to V1.",
            color = StudioTheme.TextMuted,
            fontSize = 11.sp
        )
    } else {
        Text("Timeline Clips (${allClips.size})", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        allClips.forEach { (track, clip) ->
            val isSel = clip.id == selectedClipId
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSel) StudioTheme.PanelElevated else StudioTheme.SidebarSurface)
                    .border(
                        1.dp,
                        if (isSel) StudioTheme.CoralAccent else StudioTheme.Hairline,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectAndJump(clip) }
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${track.name} · ${clip.title}",
                        color = StudioTheme.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "%.1fs".format(clip.durationMs / 1000f),
                        color = StudioTheme.TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                if (isSel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallActionPill("Split", StudioTheme.VideoIndigo) { onSplitClip(clip.id) }
                        SmallActionPill("Dup", StudioTheme.AudioCyan) { onDuplicateClip(clip.id) }
                        SmallActionPill("Delete", StudioTheme.ErrorRed) { onDeleteClip(clip.id) }
                        SmallActionPill("Ripple", StudioTheme.WarnAmber) { onRippleDeleteClip(clip.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickerDrawerContent(
    drawProjects: List<SavedProjectSummary>,
    onImportDrawingProject: (String) -> Unit,
    onImportImageSticker: () -> Unit
) {
    Button(
        onClick = onImportImageSticker,
        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.CoralAccent),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Import Image PNG / WebP", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }

    Text(
        text = "Saved 2D Drawing Projects",
        color = StudioTheme.TextSecondary,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold
    )
    if (drawProjects.isEmpty()) {
        Text(
            text = "No saved 2D Drawing projects yet. Create & save one from Home to stamp its artwork onto video.",
            color = StudioTheme.TextMuted,
            fontSize = 11.sp
        )
    } else {
        drawProjects.take(12).forEach { summary ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioTheme.SidebarSurface)
                    .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
                    .clickable { onImportDrawingProject(summary.id) }
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Brush, contentDescription = null, tint = StudioTheme.CoralAccent, modifier = Modifier.size(15.dp))
                    Column {
                        Text(summary.name, color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${summary.strokeCount} strokes", color = StudioTheme.TextMuted, fontSize = 9.5.sp)
                    }
                }
                Text("+ Add", color = StudioTheme.CoralAccent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AudioDrawerContent(
    project: AnimationProject,
    selectedAudioTrack: NleAudioTrack?,
    selectedAudioClip: NleAudioClip?,
    isRecordingVoiceover: Boolean,
    micLevel: Float,
    micElapsedMs: Long,
    onImportAudio: () -> Unit,
    onToggleVoiceoverRecording: () -> Unit,
    onSelectAndJump: (NleAudioClip) -> Unit,
    onAddAudioTrack: () -> Unit,
    onToggleMute: (String) -> Unit,
    onToggleSolo: (String) -> Unit,
    onSetTrackVolume: (String, Float) -> Unit,
    onSetTrackPan: (String, Float) -> Unit,
    onDeleteEmptyTrack: (String) -> Unit,
    onBeginAudioEdit: () -> Unit,
    onUpdateAudioClipParams: (String, Float?, Long?, Long?, Float?) -> Unit,
    onSplitAudioClip: (String) -> Unit,
    onDuplicateAudioClip: (String) -> Unit,
    onDeleteAudioClip: (String) -> Unit,
    onRippleDeleteAudioClip: (String) -> Unit,
    onMoveAudioClipToTrack: (String, String) -> Unit
) {
    Button(
        onClick = onImportAudio,
        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.AudioCyan),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().testTag("import_audio_btn")
    ) {
        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color(0xFF0A111A), modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Import Audio (MP3 / WAV)", color = Color(0xFF0A111A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }

    // Voiceover Recorder Card
    val elapsedSec = (micElapsedMs / 1000.0)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isRecordingVoiceover) StudioTheme.ErrorRed.copy(alpha = 0.14f) else StudioTheme.SidebarSurface)
            .border(
                1.dp,
                if (isRecordingVoiceover) StudioTheme.ErrorRed else StudioTheme.Hairline,
                RoundedCornerShape(10.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isRecordingVoiceover) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = null,
                    tint = if (isRecordingVoiceover) StudioTheme.ErrorRed else StudioTheme.AudioEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isRecordingVoiceover) "REC %.1fs".format(elapsedSec) else "Voiceover Mic",
                    color = if (isRecordingVoiceover) StudioTheme.ErrorRed else StudioTheme.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            SmallActionPill(
                text = if (isRecordingVoiceover) "Stop & Save" else "Record VO",
                color = if (isRecordingVoiceover) StudioTheme.ErrorRed else StudioTheme.AudioEmerald,
                onClick = onToggleVoiceoverRecording
            )
        }
        // Live RMS meter bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(StudioTheme.Hairline)
        ) {
            val frac = if (isRecordingVoiceover) micLevel.coerceIn(0.02f, 1f) else 0f
            if (frac > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(if (frac > 0.85f) StudioTheme.ErrorRed else StudioTheme.AudioEmerald)
                )
            }
        }
    }

    if (selectedAudioClip != null) {
        StudioHairlineHorizontal()
        AudioClipInspectorBlock(
            audioTracks = project.resolvedAudioTracks(),
            track = selectedAudioTrack,
            clip = selectedAudioClip,
            onBeginAudioEdit = onBeginAudioEdit,
            onUpdateAudioClipParams = onUpdateAudioClipParams,
            onSplitAudioClip = onSplitAudioClip,
            onDuplicateAudioClip = onDuplicateAudioClip,
            onDeleteAudioClip = onDeleteAudioClip,
            onRippleDeleteAudioClip = onRippleDeleteAudioClip,
            onMoveAudioClipToTrack = onMoveAudioClipToTrack
        )
    }

    StudioHairlineHorizontal()
    val audioTracks = project.resolvedAudioTracks()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Audio Tracks (${audioTracks.size})", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        if (audioTracks.size < NleTimelineEngine.MAX_AUDIO_TRACKS) {
            SmallActionPill(text = "+ Audio", color = StudioTheme.AudioCyan, onClick = onAddAudioTrack)
        }
    }

    audioTracks.forEach { track ->
        val effGain = NleTimelineEngine.effectiveAudioTrackGain(track, audioTracks)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.SidebarSurface)
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${track.name} · ${track.clips.size} clip(s)",
                    color = StudioTheme.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallActionPill(
                        text = "M",
                        color = if (track.isMuted) StudioTheme.ErrorRed else StudioTheme.TextSecondary,
                        onClick = { onToggleMute(track.id) }
                    )
                    SmallActionPill(
                        text = "S",
                        color = if (track.isSolo) StudioTheme.WarnAmber else StudioTheme.TextSecondary,
                        onClick = { onToggleSolo(track.id) }
                    )
                    if (audioTracks.size > 1 && track.clips.isEmpty()) {
                        IconButton(onClick = { onDeleteEmptyTrack(track.id) }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Track", tint = StudioTheme.ErrorRed, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            Column(modifier = Modifier.alpha(if (effGain <= 0.001f) 0.5f else 1f)) {
                InspectorSliderRow("Volume", "${(track.volume * 100).roundToInt()}%", track.volume, 0f..2f) { v ->
                    onSetTrackVolume(track.id, v)
                }
                val panStr = when {
                    abs(track.pan) < 0.05f -> "Center"
                    track.pan < 0f -> "L ${(abs(track.pan) * 100).roundToInt()}%"
                    else -> "R ${(track.pan * 100).roundToInt()}%"
                }
                InspectorSliderRow("Pan", panStr, track.pan, -1f..1f) { p ->
                    onSetTrackPan(track.id, p)
                }
            }

            track.clips.forEach { clip ->
                val isSel = clip.id == selectedAudioClip?.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSel) StudioTheme.PanelElevated else StudioTheme.PanelSurface)
                        .border(
                            1.dp,
                            if (isSel) StudioTheme.CoralAccent else StudioTheme.Hairline,
                            RoundedCornerShape(7.dp)
                        )
                        .clickable { onSelectAndJump(clip) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = clip.title,
                        color = if (clip.isVoiceover) StudioTheme.AudioEmerald else StudioTheme.AudioCyan,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "%.1fs".format(clip.durationMs / 1000f),
                        color = StudioTheme.TextMuted,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioClipInspectorBlock(
    audioTracks: List<NleAudioTrack>,
    track: NleAudioTrack?,
    clip: NleAudioClip,
    onBeginAudioEdit: () -> Unit,
    onUpdateAudioClipParams: (String, Float?, Long?, Long?, Float?) -> Unit,
    onSplitAudioClip: (String) -> Unit,
    onDuplicateAudioClip: (String) -> Unit,
    onDeleteAudioClip: (String) -> Unit,
    onRippleDeleteAudioClip: (String) -> Unit,
    onMoveAudioClipToTrack: (String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "${clip.title}${track?.let { " (${it.name})" } ?: ""}",
            color = if (clip.isVoiceover) StudioTheme.AudioEmerald else StudioTheme.AudioCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Start: %.2fs · Duration: %.2fs".format(clip.timelineStartMs / 1000f, clip.durationMs / 1000f),
            color = StudioTheme.TextSecondary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        TrackTransferChipRow(
            title = "Move to Track",
            tracks = audioTracks.map { Triple(it.id, it.name, false) },
            currentTrackId = track?.id,
            accentColor = StudioTheme.AudioCyan,
            onSelectTrack = { dstId -> onMoveAudioClipToTrack(clip.id, dstId) }
        )
        InspectorSliderRow("Clip Gain", "${(clip.gain * 100).roundToInt()}%", clip.gain, 0f..2f) { v ->
            onBeginAudioEdit()
            onUpdateAudioClipParams(clip.id, v, null, null, null)
        }
        val maxFade = (clip.durationMs / 2L).coerceIn(100L, 2_000L).toFloat()
        InspectorSliderRow("Fade In", "${clip.fadeInMs} ms", clip.fadeInMs.toFloat(), 0f..maxFade) { v ->
            onUpdateAudioClipParams(clip.id, null, v.roundToInt().toLong(), null, null)
        }
        InspectorSliderRow("Fade Out", "${clip.fadeOutMs} ms", clip.fadeOutMs.toFloat(), 0f..maxFade) { v ->
            onUpdateAudioClipParams(clip.id, null, null, v.roundToInt().toLong(), null)
        }
        InspectorSliderRow("Speed", "%.2fx".format(clip.speed), clip.speed, 0.5f..2.0f) { s ->
            onUpdateAudioClipParams(clip.id, null, null, null, s)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallActionPill("Split", StudioTheme.AudioCyan, Modifier.weight(1f)) {
                onSplitAudioClip(clip.id)
            }
            SmallActionPill("Duplicate", StudioTheme.VideoIndigo, Modifier.weight(1f)) {
                onDuplicateAudioClip(clip.id)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallActionPill("Delete", StudioTheme.ErrorRed, Modifier.weight(1f)) {
                onDeleteAudioClip(clip.id)
            }
            SmallActionPill("Ripple Del", StudioTheme.WarnAmber, Modifier.weight(1f)) {
                onRippleDeleteAudioClip(clip.id)
            }
        }
    }
}

@Composable
private fun InspectorDrawerContent(
    project: AnimationProject,
    timelineMs: Long = 0L,
    selectedTrack: NleVideoTrack?,
    selectedClip: NleVisualClip?,
    selectedAudioTrack: NleAudioTrack?,
    selectedAudioClip: NleAudioClip?,
    onSetClipSpeed: (String, Float) -> Unit,
    onBeginTransform: () -> Unit,
    onUpdateTransform: (String, NleTransform) -> Unit,
    onSetTrackOpacity: (String, Float) -> Unit,
    onDuplicateClip: (String) -> Unit,
    onDeleteClip: (String) -> Unit,
    onRippleDeleteClip: (String) -> Unit,
    onMoveClipToTrack: (String, String) -> Unit,
    onBeginAudioEdit: () -> Unit,
    onUpdateAudioClipParams: (String, Float?, Long?, Long?, Float?) -> Unit,
    onSplitAudioClip: (String) -> Unit,
    onDuplicateAudioClip: (String) -> Unit,
    onDeleteAudioClip: (String) -> Unit,
    onRippleDeleteAudioClip: (String) -> Unit,
    onMoveAudioClipToTrack: (String, String) -> Unit,
    onJumpToTimelineMs: (Long) -> Unit = {},
    onToggleKeyframeAtPlayhead: (String) -> Unit = {},
    onClearAllKeyframes: (String) -> Unit = {},
    onUpdateSegmentCurve: (String, Long, MotionEasingPreset, Float, Float, Float, Float) -> Unit = { _, _, _, _, _, _, _ -> }
) {
    if (selectedClip == null && selectedAudioClip != null) {
        AudioClipInspectorBlock(
            audioTracks = project.resolvedAudioTracks(),
            track = selectedAudioTrack,
            clip = selectedAudioClip,
            onBeginAudioEdit = onBeginAudioEdit,
            onUpdateAudioClipParams = onUpdateAudioClipParams,
            onSplitAudioClip = onSplitAudioClip,
            onDuplicateAudioClip = onDuplicateAudioClip,
            onDeleteAudioClip = onDeleteAudioClip,
            onRippleDeleteAudioClip = onRippleDeleteAudioClip,
            onMoveAudioClipToTrack = onMoveAudioClipToTrack
        )
        return
    }
    if (selectedClip == null) {
        Text(
            text = "Tap any video, sticker, or audio clip in the timeline to inspect its timing and mix.",
            color = StudioTheme.TextMuted,
            fontSize = 11.sp
        )
        return
    }

    Text(selectedClip.title, color = StudioTheme.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
    Text(
        text = "Start: %.2fs · Duration: %.2fs".format(selectedClip.timelineStartMs / 1000f, selectedClip.durationMs / 1000f),
        color = StudioTheme.TextSecondary,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace
    )
    val videoTracks = project.resolvedVideoTracks().sortedByDescending { it.zOrder }
    TrackTransferChipRow(
        title = "Move to Track",
        tracks = videoTracks.map { Triple(it.id, it.name, it.isLocked) },
        currentTrackId = selectedTrack?.id,
        accentColor = StudioTheme.CoralAccent,
        onSelectTrack = { dstId -> onMoveClipToTrack(selectedClip.id, dstId) }
    )

    if (selectedClip.kind == VisualClipKind.VIDEO) {
        Text("Playback Speed", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
                val isSel = abs(selectedClip.speed - spd) < 0.05f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSel) StudioTheme.VideoIndigo else StudioTheme.SidebarSurface)
                        .border(1.dp, if (isSel) StudioTheme.VideoIndigo else StudioTheme.Hairline, RoundedCornerShape(7.dp))
                        .clickable { onSetClipSpeed(selectedClip.id, spd) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${spd}x", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    MotionKeyframeInspectorSection(
        clip = selectedClip,
        timelineMs = timelineMs,
        onToggleKeyframeAtPlayhead = { onToggleKeyframeAtPlayhead(selectedClip.id) },
        onJumpToTimelineMs = onJumpToTimelineMs,
        onClearAllKeyframes = { onClearAllKeyframes(selectedClip.id) },
        onBeginCurveEdit = onBeginTransform,
        onUpdateSegmentCurve = { offsetMs, preset, x1, y1, x2, y2 ->
            onUpdateSegmentCurve(selectedClip.id, offsetMs, preset, x1, y1, x2, y2)
        }
    )

    val tr = MotionKeyframeEngine.evaluateTransformAt(selectedClip, timelineMs)
    InspectorSliderRow("Position X", "${(tr.xPct * 100).roundToInt()}%", tr.xPct, 0f..1f) { v ->
        onBeginTransform()
        onUpdateTransform(selectedClip.id, tr.copy(xPct = v))
    }
    InspectorSliderRow("Position Y", "${(tr.yPct * 100).roundToInt()}%", tr.yPct, 0f..1f) { v ->
        onBeginTransform()
        onUpdateTransform(selectedClip.id, tr.copy(yPct = v))
    }
    InspectorSliderRow("Scale", "${(tr.scaleX * 100).roundToInt()}%", tr.scaleX, 0.15f..3.0f) { v ->
        onBeginTransform()
        onUpdateTransform(selectedClip.id, tr.copy(scaleX = v, scaleY = v))
    }
    InspectorSliderRow("Rotation", "${tr.rotationDeg.roundToInt()}°", tr.rotationDeg, -180f..180f) { v ->
        onBeginTransform()
        onUpdateTransform(selectedClip.id, tr.copy(rotationDeg = v))
    }
    InspectorSliderRow("Opacity", "${(tr.opacity * 100).roundToInt()}%", tr.opacity, 0f..1f) { v ->
        onBeginTransform()
        onUpdateTransform(selectedClip.id, tr.copy(opacity = v))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SmallActionPill(
            text = if (tr.flipH) "Flip H: ON" else "Flip H",
            color = if (tr.flipH) StudioTheme.CoralAccent else StudioTheme.TextSecondary,
            modifier = Modifier.weight(1f)
        ) {
            onBeginTransform()
            onUpdateTransform(selectedClip.id, tr.copy(flipH = !tr.flipH))
        }
        SmallActionPill(
            text = if (tr.flipV) "Flip V: ON" else "Flip V",
            color = if (tr.flipV) StudioTheme.CoralAccent else StudioTheme.TextSecondary,
            modifier = Modifier.weight(1f)
        ) {
            onBeginTransform()
            onUpdateTransform(selectedClip.id, tr.copy(flipV = !tr.flipV))
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SmallActionPill(
            text = "Reset",
            color = StudioTheme.VideoIndigo,
            modifier = Modifier.weight(1f)
        ) {
            onBeginTransform()
            onUpdateTransform(selectedClip.id, NleTransform())
        }
        SmallActionPill(
            text = "Duplicate",
            color = StudioTheme.AudioCyan,
            modifier = Modifier.weight(1f)
        ) {
            onDuplicateClip(selectedClip.id)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SmallActionPill(
            text = "Delete",
            color = StudioTheme.ErrorRed,
            modifier = Modifier.weight(1f)
        ) {
            onDeleteClip(selectedClip.id)
        }
        SmallActionPill(
            text = "Ripple Del",
            color = StudioTheme.WarnAmber,
            modifier = Modifier.weight(1f)
        ) {
            onRippleDeleteClip(selectedClip.id)
        }
    }

    selectedTrack?.let { track ->
        StudioHairlineHorizontal()
        InspectorSliderRow("${track.name} Opacity", "${(track.opacity * 100).roundToInt()}%", track.opacity, 0f..1f) { v ->
            onSetTrackOpacity(track.id, v)
        }
    }
}

@Composable
private fun InspectorSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = StudioTheme.TextSecondary, fontSize = 10.sp)
            Text(valueText, color = StudioTheme.TextPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = StudioTheme.CoralAccent,
                activeTrackColor = StudioTheme.VideoIndigo,
                inactiveTrackColor = StudioTheme.Hairline
            ),
            modifier = Modifier.height(26.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackTransferChipRow(
    title: String,
    tracks: List<Triple<String, String, Boolean>>,
    currentTrackId: String?,
    accentColor: Color,
    onSelectTrack: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tracks.forEach { (id, name, locked) ->
                val isCurrent = id == currentTrackId
                val enabled = !locked && !isCurrent
                val bg = when {
                    isCurrent -> accentColor.copy(alpha = 0.28f)
                    locked -> StudioTheme.SidebarSurface.copy(alpha = 0.55f)
                    else -> StudioTheme.PanelElevated
                }
                val borderCol = when {
                    isCurrent -> accentColor
                    locked -> StudioTheme.Hairline
                    else -> StudioTheme.HairlineBright
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(bg)
                        .border(1.dp, borderCol, RoundedCornerShape(7.dp))
                        .clickable(enabled = enabled) { onSelectTrack(id) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (locked) "$name 🔒" else name,
                        color = when {
                            isCurrent -> accentColor
                            locked -> StudioTheme.TextMuted
                            else -> StudioTheme.TextPrimary
                        },
                        fontSize = 10.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallActionPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}
