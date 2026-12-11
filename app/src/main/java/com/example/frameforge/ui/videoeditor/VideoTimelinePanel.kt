package com.example.frameforge.ui.videoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitDragOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.media.MultiTrackPreviewController
import com.example.frameforge.media.VideoFilmstripCache
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioHairlineVertical
import com.example.frameforge.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private data class CrossTrackDragGhost(
    val isAudio: Boolean,
    val clipId: String,
    val sourceTrackId: String,
    val targetTrackId: String,
    val targetTrackName: String,
    val title: String,
    val durationMs: Long,
    val resolvedStartMs: Long,
    val isLockedTarget: Boolean
)

@Composable
fun VideoTransportBar(
    timelineMs: Long,
    totalDurationMs: Long,
    fps: Int,
    isPlaying: Boolean,
    isLooping: Boolean,
    hasSelectedClip: Boolean,
    onJumpStart: () -> Unit,
    onStepBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onStepForward: () -> Unit,
    onJumpEnd: () -> Unit,
    onSplitAtPlayhead: () -> Unit,
    onDuplicateSelected: () -> Unit = {},
    onDeleteSelected: () -> Unit,
    onRippleDeleteSelected: () -> Unit = {},
    onToggleLoop: () -> Unit,
    hasSelectedVisualClip: Boolean = false,
    hasKeyframeAtPlayhead: Boolean = false,
    onToggleKeyframeAtPlayhead: () -> Unit = {},
    compactPortrait: Boolean = false,
    modifier: Modifier = Modifier
) {
    val currentFrameIdx = ((timelineMs * fps.coerceAtLeast(1)) / 1_000L).toInt()
    val totalFramesIdx = ((totalDurationMs * fps.coerceAtLeast(1)) / 1_000L).toInt()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(StudioTheme.PanelSurface)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val scrollableNeeded = !compactPortrait && maxWidth < 720.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrollableNeeded) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (scrollableNeeded) Arrangement.spacedBy(12.dp) else Arrangement.SpaceBetween
        ) {
            // Timecode readout
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = StudioTheme.formatTimecode(currentFrameIdx, fps),
                    color = StudioTheme.TextPrimary,
                    fontSize = if (compactPortrait) 12.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "/ ${StudioTheme.formatTimecode(totalFramesIdx, fps)}",
                    color = StudioTheme.TextMuted,
                    fontSize = if (compactPortrait) 10.sp else 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Center Play / Step Controls (44dp targets)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactPortrait) 2.dp else 4.dp)
            ) {
                TransportIconButton(Icons.Default.SkipPrevious, "Start", onJumpStart)
                TransportIconButton(Icons.Default.FastRewind, "-1 Frame", onStepBack)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isPlaying) StudioTheme.CoralAccent else StudioTheme.VideoIndigo)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                TransportIconButton(Icons.Default.FastForward, "+1 Frame", onStepForward)
                TransportIconButton(Icons.Default.SkipNext, "End", onJumpEnd)
            }

            if (compactPortrait) {
                LoopToggleBox(isLooping = isLooping, onToggleLoop = onToggleLoop)
            } else {
                // Right Edit Quick Actions (wrapped cleanly; never clipped on narrow layouts)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioTheme.PanelElevated)
                            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(8.dp))
                            .clickable(onClick = onSplitAtPlayhead)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.ContentCut, contentDescription = "Split", tint = StudioTheme.TextPrimary, modifier = Modifier.size(14.dp))
                        Text("Split", color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (hasSelectedClip) StudioTheme.PanelElevated else StudioTheme.SidebarSurface)
                            .border(
                                1.dp,
                                if (hasSelectedClip) StudioTheme.HairlineBright else StudioTheme.Hairline,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = hasSelectedClip, onClick = onDuplicateSelected)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Duplicate Clip",
                            tint = if (hasSelectedClip) StudioTheme.AudioCyan else StudioTheme.TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            "Dup",
                            color = if (hasSelectedClip) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    IconButton(
                        onClick = onToggleKeyframeAtPlayhead,
                        enabled = hasSelectedVisualClip,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Diamond,
                            contentDescription = if (hasKeyframeAtPlayhead) "Remove Keyframe" else "Add Keyframe",
                            tint = when {
                                !hasSelectedVisualClip -> StudioTheme.TextMuted.copy(alpha = 0.4f)
                                hasKeyframeAtPlayhead -> StudioTheme.WarnAmber
                                else -> StudioTheme.TextSecondary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = onDeleteSelected,
                        enabled = hasSelectedClip,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete Clip",
                            tint = if (hasSelectedClip) StudioTheme.ErrorRed else StudioTheme.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (hasSelectedClip) StudioTheme.ErrorRed.copy(alpha = 0.14f) else StudioTheme.SidebarSurface)
                            .border(
                                1.dp,
                                if (hasSelectedClip) StudioTheme.ErrorRed.copy(alpha = 0.65f) else StudioTheme.Hairline,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = hasSelectedClip, onClick = onRippleDeleteSelected)
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Ripple Delete",
                            tint = if (hasSelectedClip) StudioTheme.ErrorRed else StudioTheme.TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            "Ripple",
                            color = if (hasSelectedClip) StudioTheme.ErrorRed else StudioTheme.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    LoopToggleBox(isLooping = isLooping, onToggleLoop = onToggleLoop)
                }
            }
        }
    }
}

@Composable
private fun LoopToggleBox(
    isLooping: Boolean,
    onToggleLoop: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isLooping) StudioTheme.VideoIndigo.copy(alpha = 0.25f) else Color.Transparent)
            .border(
                1.dp,
                if (isLooping) StudioTheme.VideoIndigo else StudioTheme.Hairline,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onToggleLoop),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Repeat,
            contentDescription = "Loop",
            tint = if (isLooping) StudioTheme.VideoIndigo else StudioTheme.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun TransportIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(icon, contentDescription = desc, tint = StudioTheme.TextPrimary, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun VideoTimelinePanel(
    project: AnimationProject,
    timelineMs: Long,
    selectedClipId: String?,
    selectedAudioClipId: String? = null,
    activeTool: VideoLeftTool,
    magneticSnap: Boolean,
    timelineZoom: Float,
    onTimelineZoomChange: (Float) -> Unit,
    onToggleMagneticSnap: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSelectClip: (String?) -> Unit,
    onSelectAudioClip: (String?) -> Unit = {},
    onAddTrack: () -> Unit,
    onAddAudioTrack: () -> Unit = {},
    onToggleTrackVisible: (String) -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onDeleteEmptyTrack: (String) -> Unit,
    onToggleAudioMute: (String) -> Unit = {},
    onToggleAudioSolo: (String) -> Unit = {},
    onDeleteEmptyAudioTrack: (String) -> Unit = {},
    onSplitClipAt: (String, Long) -> Unit,
    onSplitAudioClipAt: (String, Long) -> Unit = { _, _ -> },
    onBeginTimelineEdit: () -> Unit,
    onTrimIn: (String, Long) -> Unit,
    onTrimOut: (String, Long) -> Unit,
    onMoveClip: (String, String?, Long, Boolean) -> Long?,
    onPreviewMoveClip: (String, String?, Long, Boolean) -> NleTimelineEngine.ClipMovePreview? = { _, _, _, _ -> null },
    onTrimAudioIn: (String, Long) -> Unit = { _, _ -> },
    onTrimAudioOut: (String, Long) -> Unit = { _, _ -> },
    onMoveAudioClip: (String, String?, Long, Boolean) -> Long? = { _, _, _, _ -> null },
    onPreviewMoveAudioClip: (String, String?, Long, Boolean) -> NleTimelineEngine.ClipMovePreview? = { _, _, _, _ -> null },
    onMergeTrackDown: (String) -> Unit = {},
    onGroupTracks: () -> Unit = {},
    onOpenVisualTransitionPicker: (String) -> Unit = {},
    onOpenAudioTransitionPicker: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tracks = remember(project.videoTracks, project.videoTrack) {
        project.resolvedVideoTracks().sortedByDescending { it.zOrder } // Top track first (Vn..V1)
    }
    val audioTracks = remember(project.audioTracks) {
        project.resolvedAudioTracks()
    }
    val totalDurationMs = remember(project.totalFrames, project.fps, tracks, audioTracks) {
        maxOf(project.resolvedTimelineDurationMs(), 5_000L)
    }

    val density = LocalDensity.current
    val verticalHysteresisPx = with(density) { 18.dp.toPx() }
    val pxPerSec = with(density) { (64.dp * timelineZoom).toPx() }.coerceAtLeast(18f)
    val pxPerMs = pxPerSec / 1_000f
    val laneWidthPx = ((totalDurationMs + 2_000L) * pxPerMs).coerceAtLeast(720f)
    val laneWidthDp = with(density) { laneWidthPx.toDp() }

    val horizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    var activeSnapGuideMs by remember { mutableStateOf<Long?>(null) }
    var activeDragGhost by remember { mutableStateOf<CrossTrackDragGhost?>(null) }
    var isClipGestureActive by remember { mutableStateOf(false) }
    val videoLaneBands = remember { mutableStateMapOf<String, ClosedFloatingPointRange<Float>>() }
    val audioLaneBands = remember { mutableStateMapOf<String, ClosedFloatingPointRange<Float>>() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioTheme.SidebarSurface)
            .systemGestureExclusion()
    ) {
        // Timeline Sub-header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(StudioTheme.PanelSurface)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Timeline: Main Edit",
                    color = StudioTheme.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioTheme.PanelElevated)
                        .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(6.dp))
                        .clickable(enabled = tracks.size < NleTimelineEngine.MAX_VIDEO_TRACKS, onClick = onAddTrack)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Video Track", tint = StudioTheme.VideoIndigo, modifier = Modifier.size(13.dp))
                    Text("V-Track", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioTheme.PanelElevated)
                        .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(6.dp))
                        .clickable(enabled = audioTracks.size < NleTimelineEngine.MAX_AUDIO_TRACKS, onClick = onAddAudioTrack)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Audio Track", tint = StudioTheme.AudioCyan, modifier = Modifier.size(13.dp))
                    Text("Audio", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
                val canGroup = tracks.count { !it.isLocked && it.clips.isNotEmpty() } >= 2
                Row(
                    modifier = Modifier
                        .alpha(if (canGroup) 1f else 0.45f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioTheme.PanelElevated)
                        .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(6.dp))
                        .clickable(enabled = canGroup, onClick = onGroupTracks)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("timeline_group_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Layers, contentDescription = "Group Tracks", tint = StudioTheme.AudioEmerald, modifier = Modifier.size(13.dp))
                    Text("Group", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = { onTimelineZoomChange((timelineZoom - 0.25f).coerceIn(0.35f, 4.0f)) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out", tint = StudioTheme.TextSecondary, modifier = Modifier.size(15.dp))
                }
                Text(
                    text = "${(timelineZoom * 100).roundToInt()}%",
                    color = StudioTheme.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.clickable { onTimelineZoomChange(1.0f) }
                )
                IconButton(
                    onClick = { onTimelineZoomChange((timelineZoom + 0.25f).coerceIn(0.35f, 4.0f)) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In", tint = StudioTheme.TextSecondary, modifier = Modifier.size(15.dp))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (magneticSnap) StudioTheme.CoralAccent.copy(alpha = 0.22f) else StudioTheme.PanelElevated)
                        .border(
                            1.dp,
                            if (magneticSnap) StudioTheme.CoralAccent else StudioTheme.Hairline,
                            RoundedCornerShape(6.dp)
                        )
                        .clickable(onClick = onToggleMagneticSnap)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = "Magnetic Snap",
                        tint = if (magneticSnap) StudioTheme.CoralAccent else StudioTheme.TextMuted,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        StudioHairlineHorizontal()

        // Main Timeline Body (Left Track Headers + Right Scrollable Ruler & Lanes)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // Left Track Headers Column (144dp accommodates M↓ Merge, Visible, Lock, Delete)
            Column(
                modifier = Modifier
                    .width(144.dp)
                    .fillMaxHeight()
                    .background(StudioTheme.SidebarSurface)
            ) {
                // Ruler spacer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .background(StudioTheme.PanelSurface)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = if (activeTool == VideoLeftTool.RAZOR) "RAZOR ON" else "TRACKS",
                        color = if (activeTool == VideoLeftTool.RAZOR) StudioTheme.CoralAccent else StudioTheme.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                StudioHairlineHorizontal()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScroll, enabled = !isClipGestureActive && activeDragGhost == null)
                ) {
                    tracks.forEach { track ->
                        TrackHeaderCell(
                            track = track,
                            canDelete = tracks.size > 1 && track.clips.isEmpty(),
                            canMergeDown = track.zOrder > 0 && !track.isLocked && track.clips.isNotEmpty(),
                            onToggleVisible = { onToggleTrackVisible(track.id) },
                            onToggleLock = { onToggleTrackLock(track.id) },
                            onMergeDown = { onMergeTrackDown(track.id) },
                            onDelete = { onDeleteEmptyTrack(track.id) }
                        )
                        StudioHairlineHorizontal()
                    }
                    // Audio Section Divider (matches right column height 20.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .background(StudioTheme.PanelSurface)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "AUDIO STEMS",
                            color = StudioTheme.AudioCyan,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    StudioHairlineHorizontal()
                    audioTracks.forEach { aTrack ->
                        AudioTrackHeaderCell(
                            track = aTrack,
                            canDelete = audioTracks.size > 1 && aTrack.clips.isEmpty(),
                            onToggleMute = { onToggleAudioMute(aTrack.id) },
                            onToggleSolo = { onToggleAudioSolo(aTrack.id) },
                            onDelete = { onDeleteEmptyAudioTrack(aTrack.id) }
                        )
                        StudioHairlineHorizontal()
                    }
                }
            }

            StudioHairlineVertical()

            // Right Scrollable Ruler + Lanes + Playhead + Snap Guide
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(timelineZoom) {
                        // Two-finger pinch-to-zoom without fighting 1-finger scroll/drag
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    if (zoomChange != 1f) {
                                        onTimelineZoomChange((timelineZoom * zoomChange).coerceIn(0.35f, 4.0f))
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .horizontalScroll(horizontalScroll, enabled = !isClipGestureActive)
            ) {
                Box(modifier = Modifier.width(laneWidthDp).fillMaxHeight()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Timecode Ruler
                        TimelineRulerBar(
                            totalDurationMs = totalDurationMs,
                            pxPerMs = pxPerMs,
                            laneWidthDp = laneWidthDp,
                            onSeekMs = onSeekMs
                        )
                        StudioHairlineHorizontal()

                        // Track Lanes (supports intra-track scrub + vertical cross-track drag with ghost)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(verticalScroll, enabled = !isClipGestureActive && activeDragGhost == null)
                        ) {
                            tracks.forEach { track ->
                                val targetGhost = activeDragGhost?.takeIf { !it.isAudio && it.targetTrackId == track.id }
                                TrackLaneRow(
                                    track = track,
                                    selectedClipId = selectedClipId,
                                    activeTool = activeTool,
                                    magneticSnap = magneticSnap,
                                    pxPerMs = pxPerMs,
                                    laneWidthDp = laneWidthDp,
                                    verticalHysteresisPx = verticalHysteresisPx,
                                    laneBands = videoLaneBands,
                                    targetGhost = targetGhost,
                                    hiddenDraggedClipId = activeDragGhost?.takeIf { !it.isAudio && it.targetTrackId != track.id }?.clipId,
                                    onLaneBoundsChanged = { top, bottom ->
                                        videoLaneBands[track.id] = top..bottom
                                    },
                                    onSelectClip = onSelectClip,
                                    onSplitClipAt = onSplitClipAt,
                                    onBeginEdit = onBeginTimelineEdit,
                                    onTrimIn = onTrimIn,
                                    onTrimOut = onTrimOut,
                                    onMoveClip = { clipId, dstId, newStartMs ->
                                        activeSnapGuideMs = onMoveClip(clipId, dstId, newStartMs, magneticSnap)
                                    },
                                    onPreviewDragGhost = { ghost ->
                                        activeDragGhost = ghost
                                    },
                                    onPreviewMove = { clipId, dstId, reqMs ->
                                        onPreviewMoveClip(clipId, dstId, reqMs, magneticSnap)
                                    },
                                    onDragActiveChange = { isClipGestureActive = it },
                                    onSnapGuide = { guide -> activeSnapGuideMs = guide },
                                    onClearSnapGuide = {
                                        activeSnapGuideMs = null
                                        activeDragGhost = null
                                    },
                                    onOpenCutTransition = onOpenVisualTransitionPicker
                                )
                                StudioHairlineHorizontal()
                            }
                            // Audio Section Divider (matches left column height 20.dp)
                            Box(
                                modifier = Modifier
                                    .width(laneWidthDp)
                                    .height(20.dp)
                                    .background(StudioTheme.PanelSurface.copy(alpha = 0.65f))
                            )
                            StudioHairlineHorizontal()
                            audioTracks.forEach { aTrack ->
                                val isMutedEff = NleTimelineEngine.effectiveAudioTrackGain(aTrack, audioTracks) <= 0.001f
                                val targetGhost = activeDragGhost?.takeIf { it.isAudio && it.targetTrackId == aTrack.id }
                                AudioTrackLaneRow(
                                    track = aTrack,
                                    isEffectivelyMuted = isMutedEff,
                                    selectedAudioClipId = selectedAudioClipId,
                                    activeTool = activeTool,
                                    magneticSnap = magneticSnap,
                                    pxPerMs = pxPerMs,
                                    laneWidthDp = laneWidthDp,
                                    verticalHysteresisPx = verticalHysteresisPx,
                                    laneBands = audioLaneBands,
                                    targetGhost = targetGhost,
                                    hiddenDraggedClipId = activeDragGhost?.takeIf { it.isAudio && it.targetTrackId != aTrack.id }?.clipId,
                                    onLaneBoundsChanged = { top, bottom ->
                                        audioLaneBands[aTrack.id] = top..bottom
                                    },
                                    onSelectAudioClip = onSelectAudioClip,
                                    onSplitAudioClipAt = onSplitAudioClipAt,
                                    onBeginEdit = onBeginTimelineEdit,
                                    onTrimAudioIn = onTrimAudioIn,
                                    onTrimAudioOut = onTrimAudioOut,
                                    onMoveAudioClip = { clipId, dstId, newStartMs ->
                                        activeSnapGuideMs = onMoveAudioClip(clipId, dstId, newStartMs, magneticSnap)
                                    },
                                    onPreviewDragGhost = { ghost ->
                                        activeDragGhost = ghost
                                    },
                                    onPreviewMove = { clipId, dstId, reqMs ->
                                        onPreviewMoveAudioClip(clipId, dstId, reqMs, magneticSnap)
                                    },
                                    onDragActiveChange = { isClipGestureActive = it },
                                    onSnapGuide = { guide -> activeSnapGuideMs = guide },
                                    onClearSnapGuide = {
                                        activeSnapGuideMs = null
                                        activeDragGhost = null
                                    },
                                    onOpenAudioTransition = onOpenAudioTransitionPicker
                                )
                                StudioHairlineHorizontal()
                            }
                        }
                    }

                    // Snap Guide Line (when magnetic snap triggers during drag)
                    activeSnapGuideMs?.let { snapMs ->
                        val snapX = (snapMs * pxPerMs).roundToInt()
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(snapX, 0) }
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .background(StudioTheme.WarnAmber)
                        )
                    }

                    // Coral Playhead Line + Cap
                    val playheadX = (timelineMs * pxPerMs).roundToInt()
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(playheadX - 6, 0) }
                            .width(14.dp)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 14.dp, height = 16.dp)
                                .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                                .background(StudioTheme.CoralAccent)
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 14.dp)
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(StudioTheme.CoralAccent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackHeaderCell(
    track: NleVideoTrack,
    canDelete: Boolean,
    canMergeDown: Boolean = false,
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onMergeDown: () -> Unit = {},
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(StudioTheme.PanelSurface.copy(alpha = if (track.isVisible) 1f else 0.55f))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (track.zOrder == 0) StudioTheme.VideoIndigo else StudioTheme.CoralAccent)
            )
            Text(
                text = track.name,
                color = StudioTheme.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .clickable(onClick = onToggleVisible),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (track.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Visibility",
                    tint = if (track.isVisible) StudioTheme.TextSecondary else StudioTheme.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .clickable(onClick = onToggleLock),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (track.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Lock",
                    tint = if (track.isLocked) StudioTheme.WarnAmber else StudioTheme.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (canMergeDown) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(StudioTheme.VideoIndigo.copy(alpha = 0.22f))
                        .clickable(onClick = onMergeDown)
                        .testTag("track_merge_${track.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowDownward,
                        contentDescription = "Merge Track Down",
                        tint = StudioTheme.AudioCyan,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            if (canDelete) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Track",
                        tint = StudioTheme.ErrorRed,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineRulerBar(
    totalDurationMs: Long,
    pxPerMs: Float,
    laneWidthDp: Dp,
    onSeekMs: (Long) -> Unit
) {
    val totalSec = ceil((totalDurationMs + 2_000L) / 1000.0).toInt().coerceAtLeast(5)
    val density = LocalDensity.current
    val tickStepSec = when {
        pxPerMs * 1000f >= 90f -> 1
        pxPerMs * 1000f >= 45f -> 2
        else -> 5
    }

    Box(
        modifier = Modifier
            .width(laneWidthDp)
            .height(26.dp)
            .background(StudioTheme.PanelSurface)
            .pointerInput(pxPerMs, totalDurationMs) {
                detectTapGestures { offset ->
                    val ms = (offset.x / pxPerMs).roundToLong().coerceIn(0L, totalDurationMs)
                    onSeekMs(ms)
                }
            }
            .pointerInput(pxPerMs, totalDurationMs) {
                var dragX = 0f
                detectDragGestures(
                    onDragStart = { start ->
                        dragX = start.x
                        onSeekMs((dragX / pxPerMs).roundToLong().coerceIn(0L, totalDurationMs))
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        dragX += drag.x
                        onSeekMs((dragX / pxPerMs).roundToLong().coerceIn(0L, totalDurationMs))
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (s in 0..totalSec) {
                val x = s * 1000f * pxPerMs
                val major = (s % tickStepSec == 0)
                val h = if (major) 12.dp.toPx() else 6.dp.toPx()
                drawLine(
                    color = if (major) StudioTheme.TextSecondary else StudioTheme.HairlineBright,
                    start = Offset(x, size.height - h),
                    end = Offset(x, size.height),
                    strokeWidth = if (major) 1.5f else 1f
                )
            }
        }
        for (s in 0..totalSec step tickStepSec) {
            val xDp = with(density) { (s * 1000f * pxPerMs).toDp() }
            val mins = s / 60
            val secs = s % 60
            Text(
                text = "%02d:%02d".format(mins, secs),
                color = StudioTheme.TextMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.offset(x = xDp + 3.dp, y = 2.dp)
            )
        }
    }
}

@Composable
private fun TrackLaneRow(
    track: NleVideoTrack,
    selectedClipId: String?,
    activeTool: VideoLeftTool,
    magneticSnap: Boolean,
    pxPerMs: Float,
    laneWidthDp: Dp,
    verticalHysteresisPx: Float,
    laneBands: Map<String, ClosedFloatingPointRange<Float>>,
    targetGhost: CrossTrackDragGhost?,
    hiddenDraggedClipId: String?,
    onLaneBoundsChanged: (Float, Float) -> Unit,
    onSelectClip: (String?) -> Unit,
    onSplitClipAt: (String, Long) -> Unit,
    onBeginEdit: () -> Unit,
    onTrimIn: (String, Long) -> Unit,
    onTrimOut: (String, Long) -> Unit,
    onMoveClip: (String, String, Long) -> Unit,
    onPreviewDragGhost: (CrossTrackDragGhost?) -> Unit,
    onPreviewMove: (String, String, Long) -> NleTimelineEngine.ClipMovePreview?,
    onDragActiveChange: (Boolean) -> Unit,
    onSnapGuide: (Long?) -> Unit,
    onClearSnapGuide: () -> Unit,
    onOpenCutTransition: (String) -> Unit = {}
) {
    val filmstripRevision by VideoFilmstripCache.revision.collectAsState()
    val density = LocalDensity.current
    val isDropTarget = targetGhost != null && targetGhost.sourceTrackId != track.id
    val laneBg = when {
        isDropTarget && targetGhost?.isLockedTarget == true -> StudioTheme.ErrorRed.copy(alpha = 0.16f)
        isDropTarget -> StudioTheme.CoralAccent.copy(alpha = 0.14f)
        else -> StudioTheme.ObsidianBg.copy(alpha = if (track.isVisible) 0.9f else 0.45f)
    }

    Box(
        modifier = Modifier
            .width(laneWidthDp)
            .height(54.dp)
            .background(laneBg)
            .then(
                if (isDropTarget) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = if (targetGhost?.isLockedTarget == true) StudioTheme.ErrorRed else StudioTheme.CoralAccent
                    )
                } else Modifier
            )
            .onGloballyPositioned { coords ->
                val top = coords.positionInParent().y
                onLaneBoundsChanged(top, top + coords.size.height.toFloat())
            }
            .clipToBounds()
    ) {
        track.clips.forEach { clip ->
            val isSelected = clip.id == selectedClipId
            val leftPx = (clip.timelineStartMs * pxPerMs).roundToInt()
            val widthPx = (clip.durationMs * pxPerMs).roundToInt().coerceAtLeast(36)
            val widthDp = with(density) { widthPx.toDp() }
            val accentColor = when (clip.kind) {
                VisualClipKind.DRAWING_STICKER -> StudioTheme.CoralAccent
                VisualClipKind.TEXT -> StudioTheme.AudioCyan
                VisualClipKind.GROUP -> StudioTheme.AudioEmerald
                else -> StudioTheme.VideoIndigo
            }
            var clipRootPos by remember(clip.id, track.id) { mutableStateOf(Offset.Zero) }
            val latestStartMs by rememberUpdatedState(clip.timelineStartMs)
            val latestTitle by rememberUpdatedState(clip.title)
            val latestDurationMs by rememberUpdatedState(clip.durationMs)

            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, 4) }
                    .width(widthDp)
                    .height(46.dp)
                    .onGloballyPositioned { clipRootPos = it.positionInRoot() }
                    .alpha(if (clip.id == hiddenDraggedClipId) 0.30f else 1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = if (isSelected) 0.30f else 0.18f))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) StudioTheme.CoralAccent else accentColor.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clipTapOrCrossTrackDrag(
                        clipId = clip.id,
                        trackId = track.id,
                        isLocked = track.isLocked,
                        isAudio = false,
                        activeTool = activeTool,
                        magneticSnap = magneticSnap,
                        pxPerMs = pxPerMs,
                        verticalHysteresisPx = verticalHysteresisPx,
                        laneBands = laneBands,
                        clipRootPosProvider = { clipRootPos },
                        clipStartMsProvider = { latestStartMs },
                        clipTitleProvider = { latestTitle },
                        clipDurationMsProvider = { latestDurationMs },
                        onDragActiveChange = onDragActiveChange,
                        onSelectClip = onSelectClip,
                        onSplitClipAt = onSplitClipAt,
                        onBeginEdit = onBeginEdit,
                        onMoveClip = onMoveClip,
                        onPreviewDragGhost = onPreviewDragGhost,
                        onPreviewMove = onPreviewMove,
                        onSnapGuide = onSnapGuide,
                        onClearSnapGuide = onClearSnapGuide
                    )
            ) {
                // Filmstrip or Sticker Strip Content
                if (clip.kind == VisualClipKind.VIDEO && !clip.sourceUri.isNullOrBlank()) {
                    VideoClipFilmstripStrip(
                        clip = clip,
                        clipWidthPx = widthPx,
                        revision = filmstripRevision
                    )
                } else if (clip.kind == VisualClipKind.DRAWING_STICKER) {
                    StickerClipStrip(clip = clip)
                }

                // Title + Speed Pill
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = clip.title,
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                    if (clip.kind == VisualClipKind.GROUP) {
                        Text(
                            text = "GRP·${clip.groupedTracks.size}T",
                            color = StudioTheme.AudioEmerald,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    } else if (clip.kind == VisualClipKind.VIDEO && kotlin.math.abs(clip.speed - 1.0f) > 0.05f) {
                        Text(
                            text = "${clip.speed}x",
                            color = StudioTheme.WarnAmber,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                // Day 4 Transform Keyframe Diamonds (◆) plotted along clip duration
                clip.transformKeyframes.forEach { kf ->
                    val kfXdp = with(LocalDensity.current) { (kf.timeOffsetMs * pxPerMs).toDp() }
                    Icon(
                        imageVector = Icons.Default.Diamond,
                        contentDescription = null,
                        tint = StudioTheme.WarnAmber,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = (kfXdp - 6.dp).coerceAtLeast(2.dp), y = (-3).dp)
                            .size(11.dp)
                    )
                }

                // Left & Right Pill Trim Handles when selected
                if (isSelected && !track.isLocked) {
                    PillTrimHandle(
                        alignment = Alignment.CenterStart,
                        clipId = clip.id,
                        pxPerMs = pxPerMs,
                        initialMsProvider = { clip.timelineStartMs },
                        onBegin = onBeginEdit,
                        onTrimMs = { newStart -> onTrimIn(clip.id, newStart) }
                    )
                    PillTrimHandle(
                        alignment = Alignment.CenterEnd,
                        clipId = clip.id,
                        pxPerMs = pxPerMs,
                        initialMsProvider = { clip.timelineEndMs },
                        onBegin = onBeginEdit,
                        onTrimMs = { newEnd -> onTrimOut(clip.id, newEnd) }
                    )
                }
            }
        }
        // Clickable between-clip '+' / active transition badges on touching cut boundaries (Klipp EdgeTransition style)
        NleTimelineEngine.findTouchingCutPairs(track).forEach { (_, clipB) ->
            CutTransitionEdgeBadge(
                cutXpx = (clipB.timelineStartMs * pxPerMs).roundToInt(),
                hasTransition = clipB.inTransition != null,
                accentColor = StudioTheme.CoralAccent,
                tag = "cut_transition_${clipB.id}",
                onClick = { onOpenCutTransition(clipB.id) }
            )
        }
        if (targetGhost != null) {
            CrossTrackDropGhostOverlay(
                ghost = targetGhost,
                pxPerMs = pxPerMs,
                accentColor = StudioTheme.CoralAccent
            )
        }
    }
}

@Composable
private fun CutTransitionEdgeBadge(
    cutXpx: Int,
    hasTransition: Boolean,
    accentColor: Color,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .offset { IntOffset((cutXpx - 18).coerceAtLeast(0), 15) }
            .size(22.dp)
            .clip(CircleShape)
            .background(if (hasTransition) accentColor else StudioTheme.PanelElevated.copy(alpha = 0.94f))
            .border(
                1.dp,
                if (hasTransition) Color.White else StudioTheme.HairlineBright,
                CircleShape
            )
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (hasTransition) Icons.Default.AutoAwesome else Icons.Default.Add,
            contentDescription = if (hasTransition) "Edit Transition" else "Add Transition",
            tint = if (hasTransition) Color.White else StudioTheme.TextPrimary,
            modifier = Modifier.size(12.dp)
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.PillTrimHandle(
    alignment: Alignment,
    clipId: String,
    pxPerMs: Float,
    initialMsProvider: () -> Long,
    onBegin: () -> Unit,
    onTrimMs: (Long) -> Unit
) {
    Box(
        modifier = Modifier
            .align(alignment)
            .width(14.dp)
            .fillMaxHeight()
            .background(StudioTheme.CoralAccent)
            .pointerInput(clipId, pxPerMs) {
                var baseMs = initialMsProvider()
                var dxTotal = 0f
                detectDragGestures(
                    onDragStart = {
                        onBegin()
                        baseMs = initialMsProvider()
                        dxTotal = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dxTotal += dragAmount.x
                        onTrimMs((baseMs + (dxTotal / pxPerMs).roundToLong()).coerceAtLeast(0L))
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White)
        )
    }
}

@Composable
private fun VideoClipFilmstripStrip(
    clip: NleVisualClip,
    clipWidthPx: Int,
    @Suppress("UNUSED_PARAMETER") revision: Long
) {
    val thumbCount = (clipWidthPx / 64).coerceIn(1, 16)
    val uri = clip.sourceUri ?: return
    Row(modifier = Modifier.fillMaxSize()) {
        for (i in 0 until thumbCount) {
            val frac = if (thumbCount <= 1) 0.1f else i.toFloat() / thumbCount.toFloat()
            val sampleTimeMs = clip.timelineStartMs + (clip.durationMs * frac).roundToLong()
            val srcUs = MultiTrackPreviewController.computeSourceTimeMs(clip, sampleTimeMs) * 1_000L
            val bmp = VideoFilmstripCache.peekOrRequest(uri, srcUs)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .border(0.5.dp, Color.Black.copy(alpha = 0.25f))
            ) {
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.72f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun StickerClipStrip(clip: NleVisualClip) {
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = clip.sourceUri) {
        value = withContext(Dispatchers.IO) {
            clip.sourceUri?.let { path ->
                val f = File(path)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        bmp?.let { b ->
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
private fun AudioTrackHeaderCell(
    track: NleAudioTrack,
    canDelete: Boolean,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(StudioTheme.PanelSurface.copy(alpha = if (track.isMuted) 0.55f else 1f))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (track.clips.any { it.isVoiceover }) StudioTheme.AudioEmerald
                        else StudioTheme.AudioCyan
                    )
            )
            Text(
                text = track.name,
                color = StudioTheme.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 22.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (track.isMuted) StudioTheme.ErrorRed.copy(alpha = 0.25f) else StudioTheme.SidebarSurface)
                    .border(1.dp, if (track.isMuted) StudioTheme.ErrorRed else StudioTheme.Hairline, RoundedCornerShape(5.dp))
                    .clickable(onClick = onToggleMute),
                contentAlignment = Alignment.Center
            ) {
                Text("M", color = if (track.isMuted) StudioTheme.ErrorRed else StudioTheme.TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 22.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (track.isSolo) StudioTheme.WarnAmber.copy(alpha = 0.25f) else StudioTheme.SidebarSurface)
                    .border(1.dp, if (track.isSolo) StudioTheme.WarnAmber else StudioTheme.Hairline, RoundedCornerShape(5.dp))
                    .clickable(onClick = onToggleSolo),
                contentAlignment = Alignment.Center
            ) {
                Text("S", color = if (track.isSolo) StudioTheme.WarnAmber else StudioTheme.TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
            if (canDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Audio Track", tint = StudioTheme.ErrorRed, modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}

@Composable
private fun AudioTrackLaneRow(
    track: NleAudioTrack,
    isEffectivelyMuted: Boolean,
    selectedAudioClipId: String?,
    activeTool: VideoLeftTool,
    magneticSnap: Boolean,
    pxPerMs: Float,
    laneWidthDp: Dp,
    verticalHysteresisPx: Float,
    laneBands: Map<String, ClosedFloatingPointRange<Float>>,
    targetGhost: CrossTrackDragGhost?,
    hiddenDraggedClipId: String?,
    onLaneBoundsChanged: (Float, Float) -> Unit,
    onSelectAudioClip: (String?) -> Unit,
    onSplitAudioClipAt: (String, Long) -> Unit,
    onBeginEdit: () -> Unit,
    onTrimAudioIn: (String, Long) -> Unit,
    onTrimAudioOut: (String, Long) -> Unit,
    onMoveAudioClip: (String, String, Long) -> Unit,
    onPreviewDragGhost: (CrossTrackDragGhost?) -> Unit,
    onPreviewMove: (String, String, Long) -> NleTimelineEngine.ClipMovePreview?,
    onDragActiveChange: (Boolean) -> Unit,
    onSnapGuide: (Long?) -> Unit,
    onClearSnapGuide: () -> Unit,
    onOpenAudioTransition: (String) -> Unit = {}
) {
    val density = LocalDensity.current
    val isDropTarget = targetGhost != null && targetGhost.sourceTrackId != track.id
    val laneBg = if (isDropTarget) {
        StudioTheme.AudioCyan.copy(alpha = 0.16f)
    } else {
        StudioTheme.ObsidianBg.copy(alpha = if (isEffectivelyMuted) 0.45f else 0.9f)
    }
    Box(
        modifier = Modifier
            .width(laneWidthDp)
            .height(54.dp)
            .background(laneBg)
            .then(
                if (isDropTarget) Modifier.border(1.5.dp, StudioTheme.AudioCyan) else Modifier
            )
            .onGloballyPositioned { coords ->
                val top = coords.positionInParent().y
                onLaneBoundsChanged(top, top + coords.size.height.toFloat())
            }
            .clipToBounds()
    ) {
        track.clips.forEach { clip ->
            val isSelected = clip.id == selectedAudioClipId
            val leftPx = (clip.timelineStartMs * pxPerMs).roundToInt()
            val widthPx = (clip.durationMs * pxPerMs).roundToInt().coerceAtLeast(36)
            val widthDp = with(density) { widthPx.toDp() }
            val accent = if (clip.isVoiceover) StudioTheme.AudioEmerald else StudioTheme.AudioCyan
            val bodyAlpha = if (isEffectivelyMuted) 0.10f else if (isSelected) 0.30f else 0.18f
            var clipRootPos by remember(clip.id, track.id) { mutableStateOf(Offset.Zero) }
            val latestStartMs by rememberUpdatedState(clip.timelineStartMs)
            val latestTitle by rememberUpdatedState(clip.title)
            val latestDurationMs by rememberUpdatedState(clip.durationMs)

            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, 4) }
                    .width(widthDp)
                    .height(46.dp)
                    .onGloballyPositioned { clipRootPos = it.positionInRoot() }
                    .alpha(if (clip.id == hiddenDraggedClipId) 0.30f else 1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = bodyAlpha))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) StudioTheme.CoralAccent else accent.copy(alpha = if (isEffectivelyMuted) 0.35f else 0.78f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .testTag("audio_clip_${clip.id}")
                    .clipTapOrCrossTrackDrag(
                        clipId = clip.id,
                        trackId = track.id,
                        isLocked = false,
                        isAudio = true,
                        activeTool = activeTool,
                        magneticSnap = magneticSnap,
                        pxPerMs = pxPerMs,
                        verticalHysteresisPx = verticalHysteresisPx,
                        laneBands = laneBands,
                        clipRootPosProvider = { clipRootPos },
                        clipStartMsProvider = { latestStartMs },
                        clipTitleProvider = { latestTitle },
                        clipDurationMsProvider = { latestDurationMs },
                        onDragActiveChange = onDragActiveChange,
                        onSelectClip = onSelectAudioClip,
                        onSplitClipAt = onSplitAudioClipAt,
                        onBeginEdit = onBeginEdit,
                        onMoveClip = onMoveAudioClip,
                        onPreviewDragGhost = onPreviewDragGhost,
                        onPreviewMove = onPreviewMove,
                        onSnapGuide = onSnapGuide,
                        onClearSnapGuide = onClearSnapGuide
                    )
            ) {
                // Waveform peak bars + fade-in / fade-out envelope ramps
                Canvas(modifier = Modifier.fillMaxSize().padding(vertical = 4.dp)) {
                    val w = size.width
                    val h = size.height
                    val midY = h / 2f
                    val peaks = clip.waveformPeaks.ifEmpty { listOf(0.25f, 0.55f, 0.38f, 0.72f, 0.45f, 0.6f, 0.3f) }
                    val barCount = (w / 4f).toInt().coerceIn(8, 180)
                    val stepW = w / barCount.toFloat()
                    val waveColor = accent.copy(alpha = if (isEffectivelyMuted) 0.35f else 0.85f)
                    for (i in 0 until barCount) {
                        val pIdx = ((i.toFloat() / barCount.toFloat()) * peaks.size).toInt().coerceIn(0, peaks.lastIndex)
                        val amp = (peaks[pIdx] * clip.gain.coerceIn(0.2f, 1.5f)).coerceIn(0.08f, 1f)
                        val barH = maxOf(2f, amp * (h - 6f))
                        val cx = i * stepW + stepW * 0.5f
                        drawRect(
                            color = waveColor,
                            topLeft = Offset(cx - maxOf(1f, stepW * 0.32f), midY - barH / 2f),
                            size = Size(maxOf(1.5f, stepW * 0.64f), barH)
                        )
                    }
                    // Fade-in ramp polygon
                    val durMs = clip.durationMs.coerceAtLeast(1L).toFloat()
                    if (clip.fadeInMs > 0L) {
                        val fInW = (clip.fadeInMs / durMs).coerceIn(0f, 0.5f) * w
                        val path = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(fInW, 0f)
                            lineTo(0f, h)
                            close()
                        }
                        drawPath(path, Color.Black.copy(alpha = 0.42f))
                    }
                    // Fade-out ramp polygon
                    if (clip.fadeOutMs > 0L) {
                        val fOutW = (clip.fadeOutMs / durMs).coerceIn(0f, 0.5f) * w
                        val path = Path().apply {
                            moveTo(w - fOutW, 0f)
                            lineTo(w, 0f)
                            lineTo(w, h)
                            close()
                        }
                        drawPath(path, Color.Black.copy(alpha = 0.42f))
                    }
                }

                // Title + VO / Gain badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = clip.title,
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                    if (clip.isVoiceover) {
                        Text(
                            text = "VO",
                            color = StudioTheme.AudioEmerald,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    if (kotlin.math.abs(clip.gain - 1.0f) > 0.05f) {
                        Text(
                            text = "${(clip.gain * 100).roundToInt()}%",
                            color = StudioTheme.WarnAmber,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                if (isSelected) {
                    PillTrimHandle(
                        alignment = Alignment.CenterStart,
                        clipId = clip.id,
                        pxPerMs = pxPerMs,
                        initialMsProvider = { clip.timelineStartMs },
                        onBegin = onBeginEdit,
                        onTrimMs = { newStart -> onTrimAudioIn(clip.id, newStart) }
                    )
                    PillTrimHandle(
                        alignment = Alignment.CenterEnd,
                        clipId = clip.id,
                        pxPerMs = pxPerMs,
                        initialMsProvider = { clip.timelineEndMs },
                        onBegin = onBeginEdit,
                        onTrimMs = { newEnd -> onTrimAudioOut(clip.id, newEnd) }
                    )
                }
            }
        }
        NleTimelineEngine.findTouchingAudioCutPairs(track).forEach { (_, clipB) ->
            CutTransitionEdgeBadge(
                cutXpx = (clipB.timelineStartMs * pxPerMs).roundToInt(),
                hasTransition = clipB.inTransition != null,
                accentColor = StudioTheme.AudioCyan,
                tag = "audio_cut_transition_${clipB.id}",
                onClick = { onOpenAudioTransition(clipB.id) }
            )
        }
        if (targetGhost != null) {
            CrossTrackDropGhostOverlay(
                ghost = targetGhost,
                pxPerMs = pxPerMs,
                accentColor = StudioTheme.AudioCyan
            )
        }
    }
}

private fun Modifier.clipTapOrCrossTrackDrag(
    clipId: String,
    trackId: String,
    isLocked: Boolean,
    isAudio: Boolean,
    activeTool: VideoLeftTool,
    magneticSnap: Boolean,
    pxPerMs: Float,
    verticalHysteresisPx: Float,
    laneBands: Map<String, ClosedFloatingPointRange<Float>>,
    clipRootPosProvider: () -> Offset,
    clipStartMsProvider: () -> Long,
    clipTitleProvider: () -> String,
    clipDurationMsProvider: () -> Long,
    onDragActiveChange: (Boolean) -> Unit,
    onSelectClip: (String?) -> Unit,
    onSplitClipAt: (String, Long) -> Unit,
    onBeginEdit: () -> Unit,
    onMoveClip: (String, String, Long) -> Unit,
    onPreviewDragGhost: (CrossTrackDragGhost?) -> Unit,
    onPreviewMove: (String, String, Long) -> NleTimelineEngine.ClipMovePreview?,
    onSnapGuide: (Long?) -> Unit,
    onClearSnapGuide: () -> Unit
): Modifier = pointerInput(clipId, trackId, isLocked, activeTool, magneticSnap, pxPerMs) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (isLocked) {
            val up = waitForUpOrCancellation()
            if (up != null && !up.isConsumed) {
                up.consume()
                onSelectClip(clipId)
            }
            return@awaitEachGesture
        }

        // Disable parent horizontalScroll & verticalScroll immediately on clip touch-down so
        // vertical cross-track drags and horizontal scrubbing never lose to scroll inertia.
        onDragActiveChange(true)
        var editBegan = false
        var pendingGhost: CrossTrackDragGhost? = null
        try {
            var hadMultiTouch = currentEvent.changes.count { it.pressed } >= 2
            val dragStart = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                if (currentEvent.changes.count { it.pressed } >= 2) {
                    hadMultiTouch = true
                    return@awaitTouchSlopOrCancellation
                }
                change.consume()
            }

            if (dragStart == null) {
                val upEvent = currentEvent.changes.firstOrNull { it.id == down.id }
                val isCleanTap = !hadMultiTouch && upEvent != null && !upEvent.pressed && !upEvent.isConsumed
                if (isCleanTap) {
                    upEvent.consume()
                    if (activeTool == VideoLeftTool.RAZOR) {
                        val tapMs = clipStartMsProvider() + (down.position.x / pxPerMs).roundToLong()
                        onSplitClipAt(clipId, tapMs)
                    } else {
                        onSelectClip(clipId)
                    }
                } else if (currentEvent.changes.any { it.pressed && it.isConsumed }) {
                    do {
                        val ev = awaitPointerEvent()
                    } while (ev.changes.any { it.pressed })
                }
                return@awaitEachGesture
            }

            if (hadMultiTouch || currentEvent.changes.count { it.pressed } >= 2) {
                return@awaitEachGesture
            }

            onSelectClip(clipId)
            onBeginEdit()
            editBegan = true

            val startMsAtBegin = clipStartMsProvider()
            val bandStart = laneBands[trackId]?.start ?: 0f
            val touchStartContentY = bandStart + 4f + down.position.y
            val downRoot = clipRootPosProvider() + down.position
            var crossTrackEngaged = false

            fun processDragEvent(ev: PointerInputChange) {
                val curRoot = clipRootPosProvider() + ev.position
                val totalDx = curRoot.x - downRoot.x
                val totalDy = curRoot.y - downRoot.y
                if (!crossTrackEngaged && abs(totalDy) >= verticalHysteresisPx) {
                    crossTrackEngaged = true
                }
                val reqMs = (startMsAtBegin + (totalDx / pxPerMs).roundToLong()).coerceAtLeast(0L)
                if (!crossTrackEngaged) {
                    pendingGhost = null
                    onPreviewDragGhost(null)
                    onMoveClip(clipId, trackId, reqMs)
                } else {
                    val dstTrackId = resolveTargetLaneIdByY(
                        laneBands = laneBands,
                        contentY = touchStartContentY + totalDy,
                        fallbackId = trackId
                    )
                    val preview = onPreviewMove(clipId, dstTrackId, reqMs)
                    if (preview != null) {
                        val ghost = CrossTrackDragGhost(
                            isAudio = isAudio,
                            clipId = clipId,
                            sourceTrackId = trackId,
                            targetTrackId = preview.targetTrackId,
                            targetTrackName = preview.targetTrackName,
                            title = clipTitleProvider(),
                            durationMs = clipDurationMsProvider(),
                            resolvedStartMs = preview.resolvedStartMs,
                            isLockedTarget = preview.isTargetLocked
                        )
                        pendingGhost = ghost
                        onPreviewDragGhost(ghost)
                        onSnapGuide(preview.snapGuideMs)
                    }
                }
            }

            processDragEvent(dragStart)

            var activePointerId = dragStart.id
            while (true) {
                val next = awaitDragOrCancellation(activePointerId)
                if (next == null) {
                    val lastChange = currentEvent.changes.firstOrNull { it.id == activePointerId }
                    val cancelled = lastChange == null || (lastChange.isConsumed && lastChange.pressed)
                    if (cancelled) pendingGhost = null
                    break
                }
                if (currentEvent.changes.count { it.pressed } >= 2) {
                    pendingGhost = null
                    break
                }
                next.consume()
                processDragEvent(next)
                activePointerId = next.id
            }

            val ghost = pendingGhost
            pendingGhost = null
            if (ghost != null && !ghost.isLockedTarget) {
                onMoveClip(clipId, ghost.targetTrackId, ghost.resolvedStartMs)
            }
        } finally {
            if (editBegan) {
                onClearSnapGuide()
            } else {
                onPreviewDragGhost(null)
            }
            onDragActiveChange(false)
        }
    }
}

private fun resolveTargetLaneIdByY(
    laneBands: Map<String, ClosedFloatingPointRange<Float>>,
    contentY: Float,
    fallbackId: String
): String {
    if (laneBands.isEmpty()) return fallbackId
    laneBands.entries.firstOrNull { contentY in it.value }?.let { return it.key }
    return laneBands.entries.minByOrNull { (_, range) ->
        val center = (range.start + range.endInclusive) * 0.5f
        abs(contentY - center)
    }?.key ?: fallbackId
}

@Composable
private fun CrossTrackDropGhostOverlay(
    ghost: CrossTrackDragGhost,
    pxPerMs: Float,
    accentColor: Color
) {
    val density = LocalDensity.current
    val leftPx = (ghost.resolvedStartMs * pxPerMs).roundToInt()
    val widthPx = (ghost.durationMs * pxPerMs).roundToInt().coerceAtLeast(36)
    val widthDp = with(density) { widthPx.toDp() }
    val borderColor = if (ghost.isLockedTarget) StudioTheme.ErrorRed else accentColor
    Box(
        modifier = Modifier
            .offset { IntOffset(leftPx, 4) }
            .width(widthDp)
            .height(46.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(borderColor.copy(alpha = 0.24f))
            .border(2.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = if (ghost.isLockedTarget) "Locked · ${ghost.targetTrackName}" else "→ ${ghost.targetTrackName} · ${ghost.title}",
            color = Color.White,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
