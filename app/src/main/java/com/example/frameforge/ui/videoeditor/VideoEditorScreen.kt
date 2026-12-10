package com.example.frameforge.ui.videoeditor

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.core.content.ContextCompat
import com.example.frameforge.audio.StereoLevelMeterBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.media.MultiTrackPreviewController
import com.example.frameforge.media.PreviewQualityMode
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.ProjectType
import com.example.frameforge.motion.MotionKeyframeEngine
import com.example.frameforge.preflight.HardwareDiagnosticsDialog
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioHairlineVertical
import com.example.frameforge.ui.theme.StudioTheme
import com.example.frameforge.viewmodel.StudioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun VideoEditorScreen(
    viewModel: StudioViewModel,
    onNavigateHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val project by viewModel.project.collectAsState()
    val timelineMs by viewModel.timelinePositionMs.collectAsState()
    val selectedClipId by viewModel.selectedNleClipId.collectAsState()
    val selectedAudioClipId by viewModel.selectedAudioClipId.collectAsState()
    val isRecordingVoiceover by viewModel.isRecordingVoiceover.collectAsState()
    val micLevel by viewModel.micLevel.collectAsState()
    val micElapsedMs by viewModel.micElapsedMs.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val exportState by viewModel.localExportState.collectAsState()
    val canUndo by viewModel.canUndoFlow.collectAsState()
    val canRedo by viewModel.canRedoFlow.collectAsState()

    var headerMode by remember { mutableStateOf(VideoHeaderMode.EDIT) }
    var activeLeftTool by remember { mutableStateOf(VideoLeftTool.SELECT) }
    var showGrid by remember { mutableStateOf(false) }
    var magneticSnap by remember { mutableStateOf(true) }
    var showTransformBox by remember { mutableStateOf(true) }
    var qualityMode by remember { mutableStateOf(PreviewQualityMode.FULL) }
    var timelineZoom by remember { mutableFloatStateOf(1.0f) }
    var stageZoom by remember { mutableFloatStateOf(1.0f) }
    var stagePan by remember { mutableStateOf(Offset.Zero) }
    var activeDrawerTab by remember { mutableStateOf<VideoDrawerTab?>(VideoDrawerTab.MEDIA) }
    var isPlaying by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(true) }
    var isDiagnosticsOpen by remember { mutableStateOf(false) }
    var drawProjects by remember { mutableStateOf<List<SavedProjectSummary>>(emptyList()) }

    val previewController = remember { MultiTrackPreviewController() }
    val resolvedTracks = remember(project.videoTracks, project.videoTrack) {
        project.resolvedVideoTracks()
    }
    val resolvedAudioTracks = remember(project.audioTracks) {
        project.resolvedAudioTracks()
    }
    val totalDurationMs = remember(project.totalFrames, project.fps, resolvedTracks, resolvedAudioTracks) {
        project.resolvedTimelineDurationMs()
    }
    val selectedMatch = remember(resolvedTracks, selectedClipId) {
        NleTimelineEngine.findClip(project, selectedClipId)
    }
    val selectedAudioMatch = remember(resolvedAudioTracks, selectedAudioClipId) {
        NleTimelineEngine.findAudioClip(project, selectedAudioClipId)
    }

    LaunchedEffect(project.id) {
        viewModel.ensureVideoTracksReady()
        drawProjects = withContext(Dispatchers.IO) {
            viewModel.listProjectSummaries().filter { it.projectType == ProjectType.DRAW }
        }
    }

    LaunchedEffect(activeDrawerTab) {
        if (activeDrawerTab == VideoDrawerTab.STICKER) {
            drawProjects = withContext(Dispatchers.IO) {
                viewModel.listProjectSummaries().filter { it.projectType == ProjectType.DRAW }
            }
        }
    }

    // Sync MultiTrackPreviewController whenever tracks, audio tracks, position, play state, or quality change
    LaunchedEffect(resolvedTracks, resolvedAudioTracks, timelineMs, isPlaying, qualityMode) {
        previewController.setQualityMode(qualityMode)
        previewController.syncTimeline(
            context = context,
            tracks = resolvedTracks,
            timelineMs = timelineMs,
            isPlaying = isPlaying,
            audioTracks = resolvedAudioTracks
        )
    }

    // Master clock tick loop while playing
    LaunchedEffect(isPlaying, totalDurationMs, isLooping) {
        if (!isPlaying) return@LaunchedEffect
        var lastTickNs = System.nanoTime()
        while (isActive && isPlaying) {
            delay(16L)
            val nowNs = System.nanoTime()
            val dtMs = ((nowNs - lastTickNs) / 1_000_000L).coerceIn(1L, 80L)
            lastTickNs = nowNs

            val masterClockPos = previewController.masterClockPositionMs.value
            val nextMs = if (masterClockPos != null && kotlin.math.abs(masterClockPos - timelineMs) < 350L) {
                maxOf(masterClockPos, timelineMs + dtMs)
            } else {
                timelineMs + dtMs
            }

            if (nextMs >= totalDurationMs) {
                if (isLooping) {
                    viewModel.setTimelinePositionMs(0L)
                } else {
                    viewModel.setTimelinePositionMs(totalDurationMs)
                    isPlaying = false
                }
            } else {
                viewModel.setTimelinePositionMs(nextMs)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (viewModel.isRecordingVoiceover.value) {
                viewModel.stopVoiceoverRecording()
            }
            previewController.releaseAll()
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val displayName = resolveUriDisplayName(context, uri) ?: "imported_clip.mp4"
            viewModel.importVideoToTrack(uri, displayName)
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val displayName = resolveUriDisplayName(context, uri) ?: "audio_clip.mp3"
            viewModel.importAudioToTrack(uri, displayName)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            isPlaying = false
            viewModel.startVoiceoverRecording()
        }
    }

    val toggleVoiceoverRecording: () -> Unit = {
        if (isRecordingVoiceover) {
            viewModel.stopVoiceoverRecording()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                isPlaying = false
                viewModel.startVoiceoverRecording()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val imageStickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val displayName = resolveUriDisplayName(context, uri) ?: "sticker.png"
            viewModel.importImageUriAsSticker(uri, displayName)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(StudioTheme.ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("video_editor_screen"),
        color = StudioTheme.ObsidianBg
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                VideoEditorTopBar(
                    project = project,
                    headerMode = headerMode,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    onNavigateHome = {
                        isPlaying = false
                        viewModel.saveCurrentProject()
                        onNavigateHome()
                    },
                    onChangeMode = { mode ->
                        headerMode = mode
                        activeDrawerTab = when (mode) {
                            VideoHeaderMode.EDIT -> activeDrawerTab ?: VideoDrawerTab.MEDIA
                            VideoHeaderMode.INSPECTOR -> VideoDrawerTab.INSPECT
                        }
                    },
                    onUndo = { viewModel.undo() },
                    onRedo = { viewModel.redo() },
                    onSave = { viewModel.saveCurrentProject() },
                    onOpenSettings = { isDiagnosticsOpen = true },
                    onOpenExport = {
                        isPlaying = false
                        viewModel.saveCurrentProject()
                        viewModel.exportMp4 { _ -> }
                    }
                )
                StudioHairlineHorizontal()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    VideoEditorLeftRail(
                        activeTool = activeLeftTool,
                        showGrid = showGrid,
                        magneticSnap = magneticSnap,
                        showTransformBox = showTransformBox,
                        qualityMode = qualityMode,
                        onSelectTool = { activeLeftTool = it },
                        onToggleGrid = { showGrid = !showGrid },
                        onToggleMagneticSnap = { magneticSnap = !magneticSnap },
                        onToggleTransformBox = { showTransformBox = !showTransformBox },
                        onResetStageFit = {
                            stageZoom = 1.0f
                            stagePan = Offset.Zero
                        },
                        onCycleQuality = {
                            val entries = PreviewQualityMode.entries
                            qualityMode = entries[(qualityMode.ordinal + 1) % entries.size]
                        }
                    )
                    StudioHairlineVertical()
                    // Slim Stereo L/R dBFS Level Meter + Quick Voiceover Button (Concept Board #2)
                    Column(
                        modifier = Modifier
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
                                .clickable(onClick = toggleVoiceoverRecording)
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
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        )
                        Text("L R", color = StudioTheme.TextMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                    StudioHairlineVertical()

                    // Center Stage + Transport + Multi-Track Timeline
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        VideoPreviewStage(
                            project = project,
                            timelineMs = timelineMs,
                            selectedClipId = selectedClipId,
                            previewController = previewController,
                            showGrid = showGrid,
                            showTransformBox = showTransformBox,
                            stageZoom = stageZoom,
                            stagePan = stagePan,
                            onStageZoomPanChange = { z, p ->
                                stageZoom = z
                                stagePan = p
                            },
                            onSelectClip = { id ->
                                viewModel.selectNleClip(id)
                                if (headerMode == VideoHeaderMode.INSPECTOR) {
                                    activeDrawerTab = VideoDrawerTab.INSPECT
                                }
                            },
                            onBeginTransformEdit = { viewModel.captureNleHistoryCheckpoint() },
                            onUpdateClipTransform = { id, tr -> viewModel.updateNleClipTransform(id, tr) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.56f)
                        )
                        StudioHairlineHorizontal()

                        VideoTransportBar(
                            timelineMs = timelineMs,
                            totalDurationMs = totalDurationMs,
                            fps = project.fps,
                            isPlaying = isPlaying,
                            isLooping = isLooping,
                            hasSelectedClip = selectedClipId != null || selectedAudioClipId != null,
                            onJumpStart = {
                                isPlaying = false
                                viewModel.setTimelinePositionMs(0L)
                            },
                            onStepBack = {
                                isPlaying = false
                                val stepMs = (1_000L / project.fps.coerceAtLeast(1)).coerceAtLeast(16L)
                                viewModel.setTimelinePositionMs(timelineMs - stepMs)
                            },
                            onTogglePlay = {
                                if (!isPlaying && timelineMs >= totalDurationMs - 20L) {
                                    viewModel.setTimelinePositionMs(0L)
                                }
                                isPlaying = !isPlaying
                            },
                            onStepForward = {
                                isPlaying = false
                                val stepMs = (1_000L / project.fps.coerceAtLeast(1)).coerceAtLeast(16L)
                                viewModel.setTimelinePositionMs(timelineMs + stepMs)
                            },
                            onJumpEnd = {
                                isPlaying = false
                                viewModel.setTimelinePositionMs(totalDurationMs)
                            },
                            onSplitAtPlayhead = {
                                if (selectedAudioClipId != null && selectedClipId == null) {
                                    viewModel.splitSelectedAudioClip()
                                } else {
                                    viewModel.splitSelectedOrPlayheadNleClip()
                                }
                            },
                            onDeleteSelected = {
                                if (selectedAudioClipId != null && selectedClipId == null) {
                                    viewModel.deleteAudioClip(ripple = false)
                                } else {
                                    viewModel.deleteNleClip(ripple = false)
                                }
                            },
                            onToggleLoop = { isLooping = !isLooping },
                            hasSelectedVisualClip = selectedMatch?.second != null,
                            hasKeyframeAtPlayhead = selectedMatch?.second?.let { clip ->
                                MotionKeyframeEngine.findKeyframeAtOrNear(clip, timelineMs) != null
                            } ?: false,
                            onToggleKeyframeAtPlayhead = {
                                selectedMatch?.second?.id?.let { id ->
                                    isPlaying = false
                                    viewModel.motionController.toggleKeyframeAtPlayhead(id, timelineMs)
                                }
                            }
                        )
                        StudioHairlineHorizontal()

                        VideoTimelinePanel(
                            project = project,
                            timelineMs = timelineMs,
                            selectedClipId = selectedClipId,
                            selectedAudioClipId = selectedAudioClipId,
                            activeTool = activeLeftTool,
                            magneticSnap = magneticSnap,
                            timelineZoom = timelineZoom,
                            onTimelineZoomChange = { timelineZoom = it },
                            onToggleMagneticSnap = { magneticSnap = !magneticSnap },
                            onSeekMs = { ms ->
                                isPlaying = false
                                viewModel.setTimelinePositionMs(ms)
                            },
                            onSelectClip = { id -> viewModel.selectNleClip(id) },
                            onSelectAudioClip = { id -> viewModel.selectAudioClip(id) },
                            onAddTrack = { viewModel.addNleVideoTrack() },
                            onAddAudioTrack = { viewModel.addNleAudioTrack() },
                            onToggleTrackVisible = { id -> viewModel.toggleNleTrackVisibility(id) },
                            onToggleTrackLock = { id -> viewModel.toggleNleTrackLock(id) },
                            onDeleteEmptyTrack = { id -> viewModel.deleteEmptyNleTrack(id) },
                            onToggleAudioMute = { id -> viewModel.toggleAudioMute(id) },
                            onToggleAudioSolo = { id -> viewModel.toggleAudioSolo(id) },
                            onDeleteEmptyAudioTrack = { id -> viewModel.deleteEmptyAudioTrack(id) },
                            onSplitClipAt = { id, ms -> viewModel.splitSelectedOrPlayheadNleClip(id, ms) },
                            onSplitAudioClipAt = { id, ms -> viewModel.splitSelectedAudioClip(id, ms) },
                            onBeginTimelineEdit = { viewModel.captureNleHistoryCheckpoint() },
                            onTrimIn = { id, newStart -> viewModel.trimNleClipIn(id, newStart) },
                            onTrimOut = { id, newEnd -> viewModel.trimNleClipOut(id, newEnd) },
                            onMoveClip = { id, dstTrack, startMs, snap ->
                                viewModel.moveNleClip(id, dstTrack, startMs, snap)
                            },
                            onTrimAudioIn = { id, newStart -> viewModel.trimAudioClipIn(id, newStart) },
                            onTrimAudioOut = { id, newEnd -> viewModel.trimAudioClipOut(id, newEnd) },
                            onMoveAudioClip = { id, dstTrack, startMs, snap ->
                                viewModel.moveAudioClip(id, dstTrack, startMs, snap)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.44f)
                        )
                    }

                    StudioHairlineVertical()
                    VideoEditorRightSide(
                        activeTab = activeDrawerTab,
                        project = project,
                        timelineMs = timelineMs,
                        selectedTrack = selectedMatch?.first,
                        selectedClip = selectedMatch?.second,
                        selectedAudioTrack = selectedAudioMatch?.first,
                        selectedAudioClip = selectedAudioMatch?.second,
                        isRecordingVoiceover = isRecordingVoiceover,
                        micLevel = micLevel,
                        micElapsedMs = micElapsedMs,
                        drawProjects = drawProjects,
                        onSelectTab = { tab ->
                            activeDrawerTab = if (activeDrawerTab == tab) null else tab
                        },
                        onCloseDrawer = { activeDrawerTab = null },
                        onImportVideo = { videoPicker.launch(arrayOf("video/*")) },
                        onImportAudio = { audioPicker.launch(arrayOf("audio/*")) },
                        onToggleVoiceoverRecording = toggleVoiceoverRecording,
                        onImportDrawingStickerProject = { drawId ->
                            viewModel.importDrawingProjectAsSticker(drawId)
                        },
                        onImportImageSticker = { imageStickerPicker.launch(arrayOf("image/*")) },
                        onSelectAndJumpToClip = { clip ->
                            viewModel.selectNleClip(clip.id)
                            viewModel.setTimelinePositionMs(clip.timelineStartMs)
                        },
                        onSelectAndJumpToAudioClip = { clip ->
                            viewModel.selectAudioClip(clip.id)
                            viewModel.setTimelinePositionMs(clip.timelineStartMs)
                        },
                        onAddAudioTrack = { viewModel.addNleAudioTrack() },
                        onToggleAudioMute = { id -> viewModel.toggleAudioMute(id) },
                        onToggleAudioSolo = { id -> viewModel.toggleAudioSolo(id) },
                        onSetAudioTrackVolume = { id, v -> viewModel.setAudioTrackVolume(id, v) },
                        onSetAudioTrackPan = { id, p -> viewModel.setAudioTrackPan(id, p) },
                        onDeleteEmptyAudioTrack = { id -> viewModel.deleteEmptyAudioTrack(id) },
                        onSplitClip = { id -> viewModel.splitSelectedOrPlayheadNleClip(id) },
                        onSetClipSpeed = { id, spd -> viewModel.setNleClipSpeed(id, spd) },
                        onDeleteClip = { id -> viewModel.deleteNleClip(id, ripple = false) },
                        onBeginTransformEdit = { viewModel.captureNleHistoryCheckpoint() },
                        onUpdateClipTransform = { id, tr -> viewModel.updateNleClipTransform(id, tr) },
                        onSetTrackOpacity = { id, op -> viewModel.setNleTrackOpacity(id, op) },
                        onBeginAudioEdit = { viewModel.captureNleHistoryCheckpoint() },
                        onUpdateAudioClipParams = { id, g, fi, fo, spd ->
                            viewModel.updateAudioClipParams(id, g, fi, fo, spd)
                        },
                        onSplitAudioClip = { id -> viewModel.splitSelectedAudioClip(id) },
                        onDeleteAudioClip = { id -> viewModel.deleteAudioClip(id, ripple = false) },
                        onJumpToTimelineMs = { ms ->
                            isPlaying = false
                            viewModel.setTimelinePositionMs(ms)
                        },
                        onToggleKeyframeAtPlayhead = { id ->
                            isPlaying = false
                            viewModel.motionController.toggleKeyframeAtPlayhead(id, timelineMs)
                        },
                        onClearAllKeyframes = { id ->
                            viewModel.motionController.clearClipKeyframes(id, timelineMs)
                        },
                        onUpdateSegmentCurve = { id, offMs, preset, x1, y1, x2, y2 ->
                            viewModel.motionController.updateSegmentCurve(id, offMs, preset, x1, y1, x2, y2)
                        }
                    )
                }
            }

            // Status Banner
            statusMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 60.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioTheme.PanelElevated.copy(alpha = 0.94f))
                        .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(msg, color = StudioTheme.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }

            // Active Export Progress Modal
            if (exportState.isExporting) {
                Dialog(onDismissRequest = {}) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StudioTheme.PanelSurface
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Exporting Video Project...", color = StudioTheme.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(
                                progress = { exportState.progress.coerceIn(0f, 1f) },
                                color = StudioTheme.CoralAccent,
                                trackColor = StudioTheme.Hairline,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${(exportState.progress * 100).toInt()}% · Media3 Hardware GPU",
                                color = StudioTheme.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (isDiagnosticsOpen) {
        HardwareDiagnosticsDialog(onDismiss = { isDiagnosticsOpen = false })
    }
}

private fun resolveUriDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}
