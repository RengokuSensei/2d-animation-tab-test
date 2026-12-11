// FrameForge (AGPL-3.0-only).
// Responsive Portrait & Landscape Video Editor shell.
// Adaptive workspace ergonomics inspired by AbsentMotion (Apache-2.0, shared/kotlin/app/absentmotion/ui/)
// and Klipp (GPL-3.0-only, Shell.kt / Appearance.kt).

package com.example.frameforge.ui.videoeditor

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.media.MultiTrackPreviewController
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.ProjectType
import com.example.frameforge.motion.MotionKeyframeEngine
import com.example.frameforge.preflight.HardwareDiagnosticsDialog
import com.example.frameforge.ui.a2.A2LogsModal
import com.example.frameforge.ui.components.ExportCompletedBanner
import com.example.frameforge.ui.components.ExportShareHelper
import com.example.frameforge.ui.components.ExportedArtifact
import com.example.frameforge.ui.settings.StudioSettingsSheet
import com.example.frameforge.ui.settings.studioSafeArea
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
    var timelineZoom by remember { mutableFloatStateOf(1.0f) }
    var stageZoom by remember { mutableFloatStateOf(1.0f) }
    var stagePan by remember { mutableStateOf(Offset.Zero) }
    var activeDrawerTab by remember { mutableStateOf<VideoDrawerTab?>(null) }
    var initializedDrawerForOrientation by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(true) }
    var isSettingsOpen by remember { mutableStateOf(false) }
    var isDiagnosticsOpen by remember { mutableStateOf(false) }
    var isLogsOpen by remember { mutableStateOf(false) }
    var transitionPickerTarget by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var lastExportedArtifact by remember { mutableStateOf<ExportedArtifact?>(null) }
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
    val hasSelectedClip = selectedClipId != null || selectedAudioClipId != null
    val hasSelectedVisualClip = selectedMatch?.second != null
    val hasKeyframeAtPlayhead = selectedMatch?.second?.let { clip ->
        MotionKeyframeEngine.findKeyframeAtOrNear(clip, timelineMs) != null
    } ?: false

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

    // Sync MultiTrackPreviewController whenever tracks, audio tracks, position, or play state change
    LaunchedEffect(resolvedTracks, resolvedAudioTracks, timelineMs, isPlaying, exportState.isExporting) {
        if (exportState.isExporting) {
            isPlaying = false
            previewController.flushDecodersForExport()
        } else {
            previewController.syncTimeline(
                context = context,
                tracks = resolvedTracks,
                timelineMs = timelineMs,
                isPlaying = isPlaying,
                audioTracks = resolvedAudioTracks
            )
        }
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

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val displayName = resolveUriDisplayName(context, uri) ?: "CustomFont.ttf"
            viewModel.textController.importCustomFont(context, uri, displayName, selectedClipId)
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

    val stepMs = (1_000L / project.fps.coerceAtLeast(1)).coerceAtLeast(16L)
    val onJumpStart: () -> Unit = {
        isPlaying = false
        viewModel.setTimelinePositionMs(0L)
    }
    val onStepBack: () -> Unit = {
        isPlaying = false
        viewModel.setTimelinePositionMs(timelineMs - stepMs)
    }
    val onTogglePlay: () -> Unit = {
        if (!isPlaying && timelineMs >= totalDurationMs - 20L) {
            viewModel.setTimelinePositionMs(0L)
        }
        isPlaying = !isPlaying
    }
    val onStepForward: () -> Unit = {
        isPlaying = false
        viewModel.setTimelinePositionMs(timelineMs + stepMs)
    }
    val onJumpEnd: () -> Unit = {
        isPlaying = false
        viewModel.setTimelinePositionMs(totalDurationMs)
    }
    val onSplitAtPlayhead: () -> Unit = {
        if (selectedAudioClipId != null && selectedClipId == null) {
            viewModel.splitSelectedAudioClip()
        } else {
            viewModel.splitSelectedOrPlayheadNleClip()
        }
    }
    val onDuplicateSelected: () -> Unit = {
        if (selectedAudioClipId != null && selectedClipId == null) {
            viewModel.duplicateAudioClip()
        } else {
            viewModel.duplicateNleClip()
        }
    }
    val onDeleteSelected: () -> Unit = {
        if (selectedAudioClipId != null && selectedClipId == null) {
            viewModel.deleteAudioClip(ripple = false)
        } else {
            viewModel.deleteNleClip(ripple = false)
        }
    }
    val onRippleDeleteSelected: () -> Unit = {
        if (selectedAudioClipId != null && selectedClipId == null) {
            viewModel.deleteAudioClip(ripple = true)
        } else {
            viewModel.deleteNleClip(ripple = true)
        }
    }
    val onToggleKeyframeAtPlayhead: () -> Unit = {
        selectedMatch?.second?.id?.let { id ->
            isPlaying = false
            viewModel.motionController.toggleKeyframeAtPlayhead(id, timelineMs)
        }
    }

    val renderPreviewStage: @Composable (Modifier) -> Unit = { stageModifier ->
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
            modifier = stageModifier
        )
    }

    val renderTimelinePanel: @Composable (Modifier) -> Unit = { timelineModifier ->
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
            onPreviewMoveClip = { id, dstTrack, startMs, snap ->
                NleTimelineEngine.previewMoveClip(
                    project = project,
                    clipId = id,
                    targetTrackId = dstTrack,
                    requestedStartMs = startMs,
                    magneticSnap = snap,
                    playheadMs = timelineMs
                )
            },
            onTrimAudioIn = { id, newStart -> viewModel.trimAudioClipIn(id, newStart) },
            onTrimAudioOut = { id, newEnd -> viewModel.trimAudioClipOut(id, newEnd) },
            onMoveAudioClip = { id, dstTrack, startMs, snap ->
                viewModel.moveAudioClip(id, dstTrack, startMs, snap)
            },
            onPreviewMoveAudioClip = { id, dstTrack, startMs, snap ->
                NleTimelineEngine.previewMoveAudioClip(
                    project = project,
                    clipId = id,
                    targetTrackId = dstTrack,
                    requestedStartMs = startMs,
                    magneticSnap = snap,
                    playheadMs = timelineMs
                )
            },
            onMergeTrackDown = { trackId -> viewModel.nleOpsController.mergeTrackDown(trackId) },
            onGroupTracks = { viewModel.nleOpsController.groupVisibleTracks() },
            onOpenVisualTransitionPicker = { clipId ->
                isPlaying = false
                viewModel.selectNleClip(clipId)
                transitionPickerTarget = false to clipId
            },
            onOpenAudioTransitionPicker = { clipId ->
                isPlaying = false
                viewModel.selectAudioClip(clipId)
                transitionPickerTarget = true to clipId
            },
            modifier = timelineModifier
        )
    }

    val drawerCallbacks = VideoDrawerCallbacks(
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
        onDuplicateClip = { id -> viewModel.duplicateNleClip(id) },
        onSetClipSpeed = { id, spd -> viewModel.setNleClipSpeed(id, spd) },
        onDeleteClip = { id -> viewModel.deleteNleClip(id, ripple = false) },
        onRippleDeleteClip = { id -> viewModel.deleteNleClip(id, ripple = true) },
        onMoveClipToTrack = { id, dstTrackId ->
            val clipStart = NleTimelineEngine.findClip(project, id)?.second?.timelineStartMs ?: timelineMs
            viewModel.captureNleHistoryCheckpoint()
            viewModel.moveNleClip(id, dstTrackId, clipStart, magneticSnap)
        },
        onBeginTransformEdit = { viewModel.captureNleHistoryCheckpoint() },
        onUpdateClipTransform = { id, tr -> viewModel.updateNleClipTransform(id, tr) },
        onSetTrackOpacity = { id, op -> viewModel.setNleTrackOpacity(id, op) },
        onBeginAudioEdit = { viewModel.captureNleHistoryCheckpoint() },
        onUpdateAudioClipParams = { id, g, fi, fo, spd ->
            viewModel.updateAudioClipParams(id, g, fi, fo, spd)
        },
        onSplitAudioClip = { id -> viewModel.splitSelectedAudioClip(id) },
        onDuplicateAudioClip = { id -> viewModel.duplicateAudioClip(id) },
        onDeleteAudioClip = { id -> viewModel.deleteAudioClip(id, ripple = false) },
        onRippleDeleteAudioClip = { id -> viewModel.deleteAudioClip(id, ripple = true) },
        onMoveAudioClipToTrack = { id, dstTrackId ->
            val clipStart = NleTimelineEngine.findAudioClip(project, id)?.second?.timelineStartMs ?: timelineMs
            viewModel.captureNleHistoryCheckpoint()
            viewModel.moveAudioClip(id, dstTrackId, clipStart, magneticSnap)
        },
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
        },
        onUngroupClip = { id -> viewModel.nleOpsController.ungroupClip(id) },
        onOpenVisualTransitionPicker = { clipId ->
            isPlaying = false
            transitionPickerTarget = false to clipId
        },
        onOpenAudioTransitionPicker = { clipId ->
            isPlaying = false
            transitionPickerTarget = true to clipId
        },
        onAddTextPreset = { preset ->
            isPlaying = false
            viewModel.textController.addTextClip(preset, timelineMs)
        },
        onUpdateTextStyle = { clipId, recordHistory, updater ->
            viewModel.textController.updateTextStyle(clipId, recordHistory, updater)
        },
        onImportCustomFont = {
            fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "*/*"))
        }
    )

    val renderTransportBar: @Composable (Boolean) -> Unit = { compactPortrait ->
        VideoTransportBar(
            timelineMs = timelineMs,
            totalDurationMs = totalDurationMs,
            fps = project.fps,
            isPlaying = isPlaying,
            isLooping = isLooping,
            hasSelectedClip = hasSelectedClip,
            onJumpStart = onJumpStart,
            onStepBack = onStepBack,
            onTogglePlay = onTogglePlay,
            onStepForward = onStepForward,
            onJumpEnd = onJumpEnd,
            onSplitAtPlayhead = onSplitAtPlayhead,
            onDuplicateSelected = onDuplicateSelected,
            onDeleteSelected = onDeleteSelected,
            onRippleDeleteSelected = onRippleDeleteSelected,
            onToggleLoop = { isLooping = !isLooping },
            hasSelectedVisualClip = hasSelectedVisualClip,
            hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
            onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
            compactPortrait = compactPortrait
        )
    }

    val renderDrawerContent: @Composable (VideoDrawerTab, Modifier) -> Unit = { tab, drawerModifier ->
        VideoDrawerHeaderAndBody(
            activeTab = tab,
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
            callbacks = drawerCallbacks,
            modifier = drawerModifier
        )
    }

    val renderRightSide: @Composable (Boolean, Boolean) -> Unit = { renderDrawer, renderRail ->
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
            callbacks = drawerCallbacks,
            renderDrawer = renderDrawer,
            renderRail = renderRail
        )
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(StudioTheme.ObsidianBg)
            .studioSafeArea()
            .testTag("video_editor_screen"),
        color = StudioTheme.ObsidianBg
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isPortrait = maxWidth < maxHeight

            LaunchedEffect(isPortrait) {
                if (!initializedDrawerForOrientation) {
                    initializedDrawerForOrientation = true
                    activeDrawerTab = if (isPortrait) null else VideoDrawerTab.MEDIA
                }
            }

            BackHandler(enabled = isPortrait && activeDrawerTab != null) {
                activeDrawerTab = null
            }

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
                            VideoHeaderMode.EDIT -> if (isPortrait) null else (activeDrawerTab ?: VideoDrawerTab.MEDIA)
                            VideoHeaderMode.INSPECTOR -> VideoDrawerTab.INSPECT
                        }
                    },
                    onUndo = { viewModel.undo() },
                    onRedo = { viewModel.redo() },
                    onSave = { viewModel.saveCurrentProject() },
                    onOpenSettings = { isSettingsOpen = true },
                    onOpenExport = {
                        isPlaying = false
                        previewController.flushDecodersForExport()
                        viewModel.saveCurrentProject()
                        viewModel.exportMp4 { file ->
                            if (file != null && file.exists()) {
                                val artifact = ExportedArtifact(
                                    file = file,
                                    mimeType = "video/mp4",
                                    shareTitle = "Share Video MP4",
                                    publicHint = "Movies/FrameForge"
                                )
                                lastExportedArtifact = artifact
                                Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                ExportShareHelper.shareExportedFile(context, file, artifact.mimeType, artifact.shareTitle)
                            } else {
                                Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
                StudioHairlineHorizontal()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (isPortrait) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("video_editor_portrait_layout")
                        ) {
                            // 1. Upper Stage + Slim Right Stereo Meter & Quick Mic
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(if (activeDrawerTab != null) 0.28f else 0.38f)
                            ) {
                                renderPreviewStage(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                StudioHairlineVertical()
                                VerticalStereoMeterStrip(
                                    isPlaying = isPlaying,
                                    micLevel = micLevel,
                                    isRecordingVoiceover = isRecordingVoiceover,
                                    onToggleVoiceoverRecording = toggleVoiceoverRecording
                                )
                            }
                            StudioHairlineHorizontal()

                            // 2. Transport Row + Compact Edit & Stage Tool Strip
                            renderTransportBar(true)
                            StudioHairlineHorizontal()

                            PortraitEditorToolStrip(
                                activeTool = activeLeftTool,
                                magneticSnap = magneticSnap,
                                showGrid = showGrid,
                                showTransformBox = showTransformBox,
                                hasSelectedClip = hasSelectedClip,
                                hasSelectedVisualClip = hasSelectedVisualClip,
                                hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
                                onSelectTool = { activeLeftTool = it },
                                onToggleMagneticSnap = { magneticSnap = !magneticSnap },
                                onToggleGrid = { showGrid = !showGrid },
                                onToggleTransformBox = { showTransformBox = !showTransformBox },
                                onResetStageFit = {
                                    stageZoom = 1.0f
                                    stagePan = Offset.Zero
                                },
                                onSplitAtPlayhead = onSplitAtPlayhead,
                                onDuplicateSelected = onDuplicateSelected,
                                onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                                onDeleteSelected = onDeleteSelected,
                                onRippleDeleteSelected = onRippleDeleteSelected
                            )
                            StudioHairlineHorizontal()

                            // 3. Multi-Track Timeline
                            renderTimelinePanel(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(if (activeDrawerTab != null) 0.34f else 0.62f)
                            )

                            // 4. Context Quick Bar when a clip is selected
                            if (selectedMatch != null || selectedAudioMatch != null) {
                                val visualTouch = selectedMatch?.let { (tr, c) ->
                                    NleTimelineEngine.findTouchingCutPairs(tr).any { it.second.id == c.id }
                                } == true
                                val audioTouch = selectedAudioMatch?.let { (tr, c) ->
                                    NleTimelineEngine.findTouchingAudioCutPairs(tr).any { it.second.id == c.id }
                                } == true
                                StudioHairlineHorizontal()
                                PortraitClipQuickBar(
                                    selectedVisualClip = selectedMatch?.second,
                                    selectedAudioClip = selectedAudioMatch?.second,
                                    hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
                                    canEditCutTransition = visualTouch || audioTouch,
                                    onCycleVisualSpeed = { id, nextSpeed ->
                                        viewModel.setNleClipSpeed(id, nextSpeed)
                                    },
                                    onCycleAudioSpeed = { id, nextSpeed ->
                                        viewModel.captureNleHistoryCheckpoint()
                                        viewModel.updateAudioClipParams(id, null, null, null, nextSpeed)
                                    },
                                    onSplitSelected = onSplitAtPlayhead,
                                    onDuplicateSelected = onDuplicateSelected,
                                    onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                                    onUngroupClip = { id -> viewModel.nleOpsController.ungroupClip(id) },
                                    onOpenTransitionPicker = { isAudio, clipId ->
                                        isPlaying = false
                                        transitionPickerTarget = isAudio to clipId
                                    },
                                    onDeleteSelected = onDeleteSelected,
                                    onRippleDeleteSelected = onRippleDeleteSelected,
                                    onOpenInspector = {
                                        headerMode = VideoHeaderMode.INSPECTOR
                                        activeDrawerTab = VideoDrawerTab.INSPECT
                                    }
                                )
                            }

                            // 5. Expandable Bottom Drawer Sheet (Media / Audio / Sticker / Inspect)
                            activeDrawerTab?.let { tab ->
                                StudioHairlineHorizontal()
                                renderDrawerContent(
                                    tab,
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(0.38f)
                                        .testTag("portrait_drawer_sheet")
                                )
                            }

                            // 6. Thumb-Reachable Bottom Dock
                            StudioHairlineHorizontal()
                            PortraitBottomDock(
                                activeTab = activeDrawerTab,
                                onSelectTab = { tab ->
                                    activeDrawerTab = if (activeDrawerTab == tab) null else tab
                                    headerMode = if (activeDrawerTab == VideoDrawerTab.INSPECT) {
                                        VideoHeaderMode.INSPECTOR
                                    } else {
                                        VideoHeaderMode.EDIT
                                    }
                                }
                            )
                        }
                    } else {
                        // Landscape 4-Zone Pro Workspace
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("video_editor_landscape_layout")
                        ) {
                            VideoEditorLeftRail(
                                activeTool = activeLeftTool,
                                showGrid = showGrid,
                                magneticSnap = magneticSnap,
                                showTransformBox = showTransformBox,
                                onSelectTool = { activeLeftTool = it },
                                onToggleGrid = { showGrid = !showGrid },
                                onToggleMagneticSnap = { magneticSnap = !magneticSnap },
                                onToggleTransformBox = { showTransformBox = !showTransformBox },
                                onResetStageFit = {
                                    stageZoom = 1.0f
                                    stagePan = Offset.Zero
                                }
                            )
                            StudioHairlineVertical()
                            VerticalStereoMeterStrip(
                                isPlaying = isPlaying,
                                micLevel = micLevel,
                                isRecordingVoiceover = isRecordingVoiceover,
                                onToggleVoiceoverRecording = toggleVoiceoverRecording
                            )
                            StudioHairlineVertical()

                            // Center Stage + Transport + Multi-Track Timeline
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                renderPreviewStage(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(0.56f)
                                )
                                StudioHairlineHorizontal()

                                renderTransportBar(false)
                                StudioHairlineHorizontal()

                                renderTimelinePanel(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(0.44f)
                                )
                            }

                            StudioHairlineVertical()
                            renderRightSide(true, true)
                        }
                    }
                }
            }

            // Export Completed Banner ("Saved to <path>" + Share)
            if (lastExportedArtifact != null) {
                ExportCompletedBanner(
                    artifact = lastExportedArtifact,
                    onShare = { art ->
                        ExportShareHelper.shareExportedFile(context, art.file, art.mimeType, art.shareTitle)
                    },
                    onDismiss = { lastExportedArtifact = null },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 60.dp)
                )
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

    if (isSettingsOpen) {
        StudioSettingsSheet(
            onDismiss = { isSettingsOpen = false },
            onOpenHardwareDiagnostics = { isDiagnosticsOpen = true },
            onOpenCrashLogs = { isLogsOpen = true }
        )
    }

    if (isDiagnosticsOpen) {
        HardwareDiagnosticsDialog(onDismiss = { isDiagnosticsOpen = false })
    }

    if (isLogsOpen) {
        A2LogsModal(onDismissRequest = { isLogsOpen = false })
    }

    transitionPickerTarget?.let { (isAudioCut, targetClipId) ->
        val clipInfo = if (isAudioCut) {
            NleTimelineEngine.findAudioClip(project, targetClipId)?.second?.let { it.title to it.inTransition }
        } else {
            NleTimelineEngine.findClip(project, targetClipId)?.second?.let { it.title to it.inTransition }
        }
        if (clipInfo != null) {
            TransitionPickerSheet(
                clipTitle = clipInfo.first,
                isAudioCut = isAudioCut,
                currentTransition = clipInfo.second,
                onApply = { tr ->
                    if (isAudioCut) {
                        viewModel.nleOpsController.setAudioCutTransition(targetClipId, tr)
                    } else {
                        viewModel.nleOpsController.setVisualCutTransition(targetClipId, tr)
                    }
                },
                onDismiss = { transitionPickerTarget = null }
            )
        } else {
            transitionPickerTarget = null
        }
    }
}

private fun resolveUriDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}
