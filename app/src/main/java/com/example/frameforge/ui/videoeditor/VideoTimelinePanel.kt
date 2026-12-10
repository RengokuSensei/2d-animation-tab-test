package com.example.frameforge.ui.videoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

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
    onDeleteSelected: () -> Unit,
    onToggleLoop: () -> Unit,
    hasSelectedVisualClip: Boolean = false,
    hasKeyframeAtPlayhead: Boolean = false,
    onToggleKeyframeAtPlayhead: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentFrameIdx = ((timelineMs * fps.coerceAtLeast(1)) / 1_000L).toInt()
    val totalFramesIdx = ((totalDurationMs * fps.coerceAtLeast(1)) / 1_000L).toInt()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(StudioTheme.PanelSurface)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Timecode readout
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = StudioTheme.formatTimecode(currentFrameIdx, fps),
                color = StudioTheme.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "/ ${StudioTheme.formatTimecode(totalFramesIdx, fps)}",
                color = StudioTheme.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // Center Play / Step Controls (44dp targets)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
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

        // Right Edit Quick Actions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioTheme.PanelElevated)
                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(8.dp))
                    .clickable(onClick = onSplitAtPlayhead)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.ContentCut, contentDescription = "Split", tint = StudioTheme.TextPrimary, modifier = Modifier.size(14.dp))
                Text("Split", color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }

            IconButton(
                onClick = onToggleKeyframeAtPlayhead,
                enabled = hasSelectedVisualClip,
                modifier = Modifier.size(34.dp)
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
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete Clip",
                    tint = if (hasSelectedClip) StudioTheme.ErrorRed else StudioTheme.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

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
    onTrimAudioIn: (String, Long) -> Unit = { _, _ -> },
    onTrimAudioOut: (String, Long) -> Unit = { _, _ -> },
    onMoveAudioClip: (String, String?, Long, Boolean) -> Long? = { _, _, _, _ -> null },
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
    val pxPerSec = with(density) { (64.dp * timelineZoom).toPx() }.coerceAtLeast(18f)
    val pxPerMs = pxPerSec / 1_000f
    val laneWidthPx = ((totalDurationMs + 2_000L) * pxPerMs).coerceAtLeast(720f)
    val laneWidthDp = with(density) { laneWidthPx.toDp() }

    val horizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    var activeSnapGuideMs by remember { mutableStateOf<Long?>(null) }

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
            // Left Track Headers Column
            Column(
                modifier = Modifier
                    .width(108.dp)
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
                        .verticalScroll(verticalScroll)
                ) {
                    tracks.forEach { track ->
                        TrackHeaderCell(
                            track = track,
                            canDelete = tracks.size > 1 && track.clips.isEmpty(),
                            onToggleVisible = { onToggleTrackVisible(track.id) },
                            onToggleLock = { onToggleTrackLock(track.id) },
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
                    .horizontalScroll(horizontalScroll)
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

                        // Track Lanes
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(verticalScroll)
                        ) {
                            tracks.forEach { track ->
                                TrackLaneRow(
                                    track = track,
                                    selectedClipId = selectedClipId,
                                    activeTool = activeTool,
                                    magneticSnap = magneticSnap,
                                    pxPerMs = pxPerMs,
                                    laneWidthDp = laneWidthDp,
                                    onSelectClip = onSelectClip,
                                    onSplitClipAt = onSplitClipAt,
                                    onBeginEdit = onBeginTimelineEdit,
                                    onTrimIn = onTrimIn,
                                    onTrimOut = onTrimOut,
                                    onMoveClip = { clipId, newStartMs ->
                                        activeSnapGuideMs = onMoveClip(clipId, track.id, newStartMs, magneticSnap)
                                    },
                                    onClearSnapGuide = { activeSnapGuideMs = null }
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
                                AudioTrackLaneRow(
                                    track = aTrack,
                                    isEffectivelyMuted = isMutedEff,
                                    selectedAudioClipId = selectedAudioClipId,
                                    activeTool = activeTool,
                                    magneticSnap = magneticSnap,
                                    pxPerMs = pxPerMs,
                                    laneWidthDp = laneWidthDp,
                                    onSelectAudioClip = onSelectAudioClip,
                                    onSplitAudioClipAt = onSplitAudioClipAt,
                                    onBeginEdit = onBeginTimelineEdit,
                                    onTrimAudioIn = onTrimAudioIn,
                                    onTrimAudioOut = onTrimAudioOut,
                                    onMoveAudioClip = { clipId, newStartMs ->
                                        activeSnapGuideMs = onMoveAudioClip(clipId, aTrack.id, newStartMs, magneticSnap)
                                    },
                                    onClearSnapGuide = { activeSnapGuideMs = null }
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
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(StudioTheme.PanelSurface.copy(alpha = if (track.isVisible) 1f else 0.55f))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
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
                fontWeight = FontWeight.Bold
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onToggleVisible, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = if (track.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Visibility",
                    tint = if (track.isVisible) StudioTheme.TextSecondary else StudioTheme.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            IconButton(onClick = onToggleLock, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = if (track.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Lock",
                    tint = if (track.isLocked) StudioTheme.WarnAmber else StudioTheme.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (canDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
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
    onSelectClip: (String?) -> Unit,
    onSplitClipAt: (String, Long) -> Unit,
    onBeginEdit: () -> Unit,
    onTrimIn: (String, Long) -> Unit,
    onTrimOut: (String, Long) -> Unit,
    onMoveClip: (String, Long) -> Unit,
    onClearSnapGuide: () -> Unit
) {
    val filmstripRevision by VideoFilmstripCache.revision.collectAsState()
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .width(laneWidthDp)
            .height(54.dp)
            .background(StudioTheme.ObsidianBg.copy(alpha = if (track.isVisible) 0.9f else 0.45f))
            .clipToBounds()
    ) {
        track.clips.forEach { clip ->
            val isSelected = clip.id == selectedClipId
            val leftPx = (clip.timelineStartMs * pxPerMs).roundToInt()
            val widthPx = (clip.durationMs * pxPerMs).roundToInt().coerceAtLeast(36)
            val widthDp = with(density) { widthPx.toDp() }
            val accentColor = if (clip.kind == VisualClipKind.DRAWING_STICKER) {
                StudioTheme.CoralAccent
            } else {
                StudioTheme.VideoIndigo
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, 4) }
                    .width(widthDp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = if (isSelected) 0.30f else 0.18f))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) StudioTheme.CoralAccent else accentColor.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .pointerInput(clip.id, activeTool, pxPerMs) {
                        detectTapGestures { localOffset ->
                            if (activeTool == VideoLeftTool.RAZOR && !track.isLocked) {
                                val tapMs = clip.timelineStartMs + (localOffset.x / pxPerMs).roundToLong()
                                onSplitClipAt(clip.id, tapMs)
                            } else {
                                onSelectClip(clip.id)
                            }
                        }
                    }
                    .pointerInput(clip.id, track.isLocked, magneticSnap, pxPerMs) {
                        if (track.isLocked) return@pointerInput
                        var startMsAtDragBegin = clip.timelineStartMs
                        var accumDx = 0f
                        detectDragGestures(
                            onDragStart = {
                                onSelectClip(clip.id)
                                onBeginEdit()
                                startMsAtDragBegin = clip.timelineStartMs
                                accumDx = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumDx += dragAmount.x
                                val reqMs = (startMsAtDragBegin + (accumDx / pxPerMs).roundToLong()).coerceAtLeast(0L)
                                onMoveClip(clip.id, reqMs)
                            },
                            onDragEnd = { onClearSnapGuide() },
                            onDragCancel = { onClearSnapGuide() }
                        )
                    }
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
                    if (clip.kind == VisualClipKind.VIDEO && kotlin.math.abs(clip.speed - 1.0f) > 0.05f) {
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
                fontWeight = FontWeight.Bold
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
    onSelectAudioClip: (String?) -> Unit,
    onSplitAudioClipAt: (String, Long) -> Unit,
    onBeginEdit: () -> Unit,
    onTrimAudioIn: (String, Long) -> Unit,
    onTrimAudioOut: (String, Long) -> Unit,
    onMoveAudioClip: (String, Long) -> Unit,
    onClearSnapGuide: () -> Unit
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .width(laneWidthDp)
            .height(54.dp)
            .background(StudioTheme.ObsidianBg.copy(alpha = if (isEffectivelyMuted) 0.45f else 0.9f))
            .clipToBounds()
    ) {
        track.clips.forEach { clip ->
            val isSelected = clip.id == selectedAudioClipId
            val leftPx = (clip.timelineStartMs * pxPerMs).roundToInt()
            val widthPx = (clip.durationMs * pxPerMs).roundToInt().coerceAtLeast(36)
            val widthDp = with(density) { widthPx.toDp() }
            val accent = if (clip.isVoiceover) StudioTheme.AudioEmerald else StudioTheme.AudioCyan
            val bodyAlpha = if (isEffectivelyMuted) 0.10f else if (isSelected) 0.30f else 0.18f

            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, 4) }
                    .width(widthDp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = bodyAlpha))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) StudioTheme.CoralAccent else accent.copy(alpha = if (isEffectivelyMuted) 0.35f else 0.78f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .testTag("audio_clip_${clip.id}")
                    .pointerInput(clip.id, activeTool, pxPerMs) {
                        detectTapGestures { localOffset ->
                            if (activeTool == VideoLeftTool.RAZOR) {
                                val tapMs = clip.timelineStartMs + (localOffset.x / pxPerMs).roundToLong()
                                onSplitAudioClipAt(clip.id, tapMs)
                            } else {
                                onSelectAudioClip(clip.id)
                            }
                        }
                    }
                    .pointerInput(clip.id, magneticSnap, pxPerMs) {
                        var startMsAtBegin = clip.timelineStartMs
                        var accumDx = 0f
                        detectDragGestures(
                            onDragStart = {
                                onSelectAudioClip(clip.id)
                                onBeginEdit()
                                startMsAtBegin = clip.timelineStartMs
                                accumDx = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumDx += dragAmount.x
                                val reqMs = (startMsAtBegin + (accumDx / pxPerMs).roundToLong()).coerceAtLeast(0L)
                                onMoveAudioClip(clip.id, reqMs)
                            },
                            onDragEnd = { onClearSnapGuide() },
                            onDragCancel = { onClearSnapGuide() }
                        )
                    }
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
    }
}
