package com.example.frameforge.ui.a2

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import com.example.frameforge.log.AppLogger
import com.example.frameforge.ui.popovers.PdfImportDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.model.OnionSkinConfig
import com.example.frameforge.model.PalmRejectionMode
import com.example.frameforge.model.PressureCurve
import com.example.frameforge.model.ToolType
import com.example.frameforge.ui.StudioCanvas
import com.example.frameforge.ui.popovers.GalleryDialog
import com.example.frameforge.viewmodel.StudioViewModel

@Composable
fun A2StudioScreen(
    viewModel: StudioViewModel,
    isVideoWorkspace: Boolean = false,
    onNavigateHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // State from ViewModel
    val project by viewModel.project.collectAsState()
    val currentFrame by viewModel.currentFrame.collectAsState()
    val activeLayerId by viewModel.activeLayerId.collectAsState()
    val currentTool by viewModel.currentTool.collectAsState()
    val brushColor by viewModel.brushColor.collectAsState()
    val brushSize by viewModel.brushSize.collectAsState()
    val brushOpacity by viewModel.brushOpacity.collectAsState()
    val brushSmoothing by viewModel.brushSmoothing.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val onionSkinConfig by viewModel.onionSkinConfig.collectAsState()
    val currentStroke by viewModel.currentStroke.collectAsState()
    val palmRejectionMode by viewModel.palmRejectionMode.collectAsState()
    val pressureCurve by viewModel.pressureCurve.collectAsState()

    // Real Specialized Workspace & Studio States from ViewModel
    val nodeGraph by viewModel.nodeGraph.collectAsState()
    val velocityCurveState by viewModel.velocityCurveState.collectAsState()
    val colorGradingState by viewModel.colorGradingState.collectAsState()
    val shiftAndTraceState by viewModel.shiftAndTraceState.collectAsState()
    val autoAdvanceState by viewModel.autoAdvanceState.collectAsState()
    val cinematicVfxConfig by viewModel.cinematicVfxConfig.collectAsState()
    val rotoscopingState by viewModel.rotoscopingState.collectAsState()
    val motionTrackingState by viewModel.motionTrackingState.collectAsState()
    val adjustmentState by viewModel.adjustmentState.collectAsState()
    val selectionState by viewModel.selectionState.collectAsState()
    val transformState by viewModel.transformState.collectAsState()
    val selectedBoneId by viewModel.selectedBoneId.collectAsState()
    val isIkMode by viewModel.isIkMode.collectAsState()
    val canUndo by viewModel.canUndoFlow.collectAsState()
    val canRedo by viewModel.canRedoFlow.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val savedProjects by viewModel.savedProjects.collectAsState()
    val isPdfImportDialogOpen by viewModel.isPdfImportDialogOpen.collectAsState()
    val pdfFile by viewModel.pdfFile.collectAsState()
    val pdfDocumentTitle by viewModel.pdfDocumentTitle.collectAsState()

    // Screen-level UI states
    var currentMode by remember { mutableStateOf(A2StudioMode.DRAW) }
    var isZenMode by remember { mutableStateOf(false) }

    // Dialog & Tray Visibility
    var isToolWheelExpanded by remember { mutableStateOf(true) }
    var isColorWheelOpen by remember { mutableStateOf(false) }
    var isBrushesMarketOpen by remember { mutableStateOf(false) }
    var isPrecisionGridEnabled by remember { mutableStateOf(false) }
    var precisionGridType by remember { mutableStateOf(GridType.NO_GRID) }
    var isPrecisionSnapEnabled by remember { mutableStateOf(false) }
    var isPrecisionMeasureEnabled by remember { mutableStateOf(false) }
    var isPrecisionGuideEnabled by remember { mutableStateOf(false) }
    var precisionGuideType by remember { mutableStateOf(GuideType.ARC) }
    val isPrecisionRecogEnabled by viewModel.isShapeRecognitionEnabled.collectAsState()

    var isPdfShelfOpen by remember { mutableStateOf(false) }
    var pdfCurrentPage by remember { mutableIntStateOf(1) }

    var isPhotoInspectorOpen by remember { mutableStateOf(false) }
    var stagedPhotoBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var photoOpacity by remember { mutableFloatStateOf(0.85f) }
    var photoFlipH by remember { mutableStateOf(false) }
    var photoFlipV by remember { mutableStateOf(false) }
    var photoKeyMode by remember { mutableStateOf(PhotoKeyMode.OFF) }
    var photoKeyTol by remember { mutableFloatStateOf(0.45f) }

    var isPagesPopoverOpen by remember { mutableStateOf(false) }
    var isOnionPopoverOpen by remember { mutableStateOf(false) }
    var isLayersPopoverOpen by remember { mutableStateOf(false) }
    var isStylusModalOpen by remember { mutableStateOf(false) }
    var isTextModalOpen by remember { mutableStateOf(false) }

    var isSceneBgVisible by remember { mutableStateOf(true) }
    var canvasRotationAngle by remember { mutableFloatStateOf(0f) }
    var resetViewportSignal by remember { mutableIntStateOf(0) }
    var isGalleryOpen by remember { mutableStateOf(false) }
    val effectiveVideoMode = isVideoWorkspace || project.projectType == com.example.frameforge.model.ProjectType.VIDEO
    var isTimelineExpanded by remember(project.id, effectiveVideoMode) { mutableStateOf(effectiveVideoMode) }
    var isStickerPickerOpen by remember { mutableStateOf(false) }
    val isRecordingVoiceover = false

    // Export State
    var isExportingMp4 by remember { mutableStateOf(false) }

    // Concepts Drawer & Modal states
    var isWorkspaceSettingsOpen by remember { mutableStateOf(false) }
    var isObjectLibraryOpen by remember { mutableStateOf(false) }
    var isExportModalOpen by remember { mutableStateOf(false) }
    var isLogsModalOpen by remember { mutableStateOf(false) }
    var selectedPaperPreset by remember { mutableStateOf(CanvasPaperPreset.HEAVYWEIGHT) }
    var isCanvasLocked by remember { mutableStateOf(false) }
    var layerScope by remember { mutableStateOf(LayerScope.ALL) }
    var fingerTouchMode by remember { mutableStateOf(FingerTouchMode.DRAW) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bmp = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
                if (bmp != null) {
                    stagedPhotoBitmap = bmp
                    isPhotoInspectorOpen = true
                    AppLogger.ui("LOAD_PHOTO_REF", "Loaded photo reference (${bmp.width}x${bmp.height})")
                    Toast.makeText(context, "Loaded Photo Ref (${bmp.width}x${bmp.height})", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to load photo: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.openPdfImportDialogWithUri(uri)
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            var fileName = "imported_clip.mp4"
            try {
                if (uri.scheme == "content") {
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) fileName = cursor.getString(idx)
                        }
                    }
                } else {
                    uri.lastPathSegment?.let { fileName = it.substringAfterLast('/') }
                }
            } catch (_: Exception) {}
            viewModel.importRealVideo(uri, fileName)
        }
    }

    BackHandler(enabled = isZenMode || isGalleryOpen || isColorWheelOpen || isBrushesMarketOpen || isPdfShelfOpen || isPhotoInspectorOpen || isWorkspaceSettingsOpen || isObjectLibraryOpen || isExportModalOpen || isLogsModalOpen || currentMode != A2StudioMode.DRAW) {
        if (isZenMode) isZenMode = false
        else if (isGalleryOpen) isGalleryOpen = false
        else if (isLogsModalOpen) isLogsModalOpen = false
        else if (isColorWheelOpen) isColorWheelOpen = false
        else if (isBrushesMarketOpen) isBrushesMarketOpen = false
        else if (isPdfShelfOpen) isPdfShelfOpen = false
        else if (isPhotoInspectorOpen) isPhotoInspectorOpen = false
        else if (isWorkspaceSettingsOpen) isWorkspaceSettingsOpen = false
        else if (isObjectLibraryOpen) isObjectLibraryOpen = false
        else if (isExportModalOpen) isExportModalOpen = false
        else if (currentMode != A2StudioMode.DRAW) currentMode = A2StudioMode.DRAW
    }

    fun shareExportedFile(file: java.io.File, mimeType: String, title: String) {
        try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, title))
        } catch (e: Exception) {
            AppLogger.e("EXPORT_SHARE_ERROR", "Failed to share $title", e)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(A2Theme.Ink950)
    ) {
        // 1. CENTRAL STUDIO STAGE (16:9 Artboard Viewport)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = if (isZenMode) 0.dp else 56.dp, bottom = if (isZenMode) 0.dp else 64.dp),
            contentAlignment = Alignment.Center
        ) {
            val canvasAspect = (project.canvasWidth.toFloat() / project.canvasHeight.toFloat().coerceAtLeast(1f))
                .coerceIn(0.35f, 3.2f)
            Box(
                modifier = Modifier
                    .fillMaxSize(0.96f)
                    .aspectRatio(canvasAspect)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isSceneBgVisible) {
                            SolidColor(Color(project.backgroundColorArgb.toInt()))
                        } else {
                            SolidColor(A2Theme.Ink900)
                        }
                    )
                    .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(16.dp))
            ) {
                // 144Hz Zero-Latency Drawing Canvas (Read-only Monitor in Video Workspace)
                StudioCanvas(
                    project = project,
                    currentFrame = currentFrame,
                    isPlaying = isPlaying,
                    currentTool = currentTool,
                    currentStroke = currentStroke,
                    onionSkinConfig = onionSkinConfig,
                    selectedBoneId = selectedBoneId,
                    isIkMode = isIkMode,
                    isCanvasLocked = isCanvasLocked,
                    readOnlyPreview = effectiveVideoMode,
                    paperPreset = selectedPaperPreset,
                    isGridEnabled = isPrecisionGridEnabled,
                    gridType = precisionGridType,
                    isGuideEnabled = isPrecisionGuideEnabled,
                    guideType = precisionGuideType,
                    isMeasureEnabled = isPrecisionMeasureEnabled,
                    palmRejectionMode = palmRejectionMode,
                    fingerTouchMode = fingerTouchMode,
                    pressureCurve = pressureCurve,
                    adjustmentState = adjustmentState,
                    selectionState = selectionState,
                    transformState = transformState,
                    cinematicVfxConfig = cinematicVfxConfig,
                    shiftAndTraceState = shiftAndTraceState,
                    autoAdvanceState = autoAdvanceState,
                    rotoscopingState = rotoscopingState,
                    motionTrackingState = motionTrackingState,
                    colorGradingState = colorGradingState,
                    stagedPhotoBitmap = stagedPhotoBitmap,
                    photoOpacity = photoOpacity,
                    photoFlipH = photoFlipH,
                    photoFlipV = photoFlipV,
                    rotationAngle = canvasRotationAngle,
                    resetViewportSignal = resetViewportSignal,
                    onResetRotation = { canvasRotationAngle = 0f },
                    onStartStroke = { x, y, p -> viewModel.startStroke(x, y, p) },
                    onUpdateStroke = { x, y, p -> viewModel.updateStroke(x, y, p) },
                    onUpdateStrokeBatch = { pts -> viewModel.updateStrokeBatch(pts) },
                    onFinishStroke = { viewModel.finishStroke() },
                    onSelectBone = { viewModel.setSelectedBone(it) },
                    onSolveIk = { x, y -> viewModel.solveIkForLimb(x, y) },
                    modifier = Modifier.fillMaxSize()
                )

                // Safe Guide Box (5% margin)
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.92f)
                        .align(Alignment.Center)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                )
            }
        }

        // 2. GLASSMORPHIC TOP TRAY BAR
        if (!isZenMode && currentMode == A2StudioMode.DRAW) {
            A2TopTrayBar(
                projectTitle = project.name,
                currentMode = currentMode,
                onSelectMode = { currentMode = it },
                currentPage = 1,
                totalPages = 3,
                onOpenPagesPopover = { isPagesPopoverOpen = !isPagesPopoverOpen },
                isPdfShelfOpen = isPdfShelfOpen,
                onTogglePdfShelf = { isPdfShelfOpen = !isPdfShelfOpen },
                isPhotoInspectorOpen = isPhotoInspectorOpen,
                onTogglePhotoInspector = { isPhotoInspectorOpen = !isPhotoInspectorOpen },
                canUndo = canUndo,
                onUndo = { viewModel.undo() },
                canRedo = canRedo,
                onRedo = { viewModel.redo() },
                isOnionActive = onionSkinConfig.enabled,
                onToggleOnionPopover = { isOnionPopoverOpen = !isOnionPopoverOpen },
                layerCount = project.layers.size,
                onToggleLayersPopover = { isLayersPopoverOpen = !isLayersPopoverOpen },
                currentZoom = 1.0f,
                onChangeZoom = {
                    resetViewportSignal++
                    canvasRotationAngle = 0f
                },
                rotationAngle = canvasRotationAngle,
                onRotateCanvas = { canvasRotationAngle = (canvasRotationAngle + 15f) % 360f },
                onOpenStylusSettings = { isStylusModalOpen = true },
                onOpenWorkspaceSettings = { isWorkspaceSettingsOpen = true },
                onOpenObjectLibrary = { isObjectLibraryOpen = true },
                onOpenExportModal = { isExportModalOpen = true },
                onOpenLogs = { isLogsModalOpen = true },
                onSaveProject = { viewModel.saveCurrentProject() },
                onOpenProjectsGallery = { isGalleryOpen = true },
                onNavigateHome = onNavigateHome,
                isVideoWorkspace = effectiveVideoMode,
                onToggleZenMode = { isZenMode = true },
                onExportMp4 = {
                    isExportingMp4 = true
                    viewModel.exportMp4(
                        stickerBitmap = stagedPhotoBitmap,
                        stickerOpacity = photoOpacity,
                        stickerFlipH = photoFlipH,
                        stickerFlipV = photoFlipV
                    ) { file ->
                        isExportingMp4 = false
                        if (file != null && file.exists()) {
                            Toast.makeText(context, "Exported MP4: ${file.name}", Toast.LENGTH_LONG).show()
                            shareExportedFile(file, "video/mp4", "Share MP4 Animation")
                        } else {
                            Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        // Floating Non-Blocking Status Banner
        if (!isZenMode && !statusMessage.isNullOrBlank()) {
            GlassPill(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 58.dp),
                cornerRadius = 12.dp,
                elevation = 8.dp
            ) {
                Text(
                    text = statusMessage ?: "",
                    color = A2Theme.Mint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // 3. LEFT DOCK: COLLAPSIBLE RADIAL TOOL WHEEL & PRECISION STACK (Drawing workspace only)
        if (!isZenMode && currentMode == A2StudioMode.DRAW && !effectiveVideoMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 14.dp, top = 60.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassPill(
                    modifier = Modifier.clickable { isToolWheelExpanded = !isToolWheelExpanded },
                    cornerRadius = 10.dp,
                    elevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = "Toggle Tool Wheel",
                            tint = A2Theme.Accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isToolWheelExpanded) "Hide Wheel" else "Tools · ${currentTool.label}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (isToolWheelExpanded) {
                    A2RadialToolWheel(
                        currentTool = currentTool,
                        onSelectTool = { viewModel.setTool(it) },
                        brushColor = brushColor,
                        onOpenColorWheel = { isColorWheelOpen = !isColorWheelOpen },
                        brushSize = brushSize,
                        onSetBrushSize = { viewModel.setBrushSize(it) },
                        brushOpacity = brushOpacity,
                        onSetBrushOpacity = { viewModel.setBrushOpacity(it) },
                        brushSmoothing = brushSmoothing,
                        onSetBrushSmoothing = { viewModel.setBrushSmoothing(it) },
                        onOpenBrushesMarket = { isBrushesMarketOpen = true },
                        canUndo = canUndo,
                        onUndo = { viewModel.undo() },
                        canRedo = canRedo,
                        onRedo = { viewModel.redo() }
                    )

                    A2PrecisionStack(
                        isGridEnabled = isPrecisionGridEnabled,
                        onToggleGrid = { isPrecisionGridEnabled = it },
                        gridType = precisionGridType,
                        onChangeGridType = { precisionGridType = it },
                        isSnapEnabled = isPrecisionSnapEnabled,
                        onToggleSnap = { isPrecisionSnapEnabled = it },
                        isMeasureEnabled = isPrecisionMeasureEnabled,
                        onToggleMeasure = { isPrecisionMeasureEnabled = it },
                        isGuideEnabled = isPrecisionGuideEnabled,
                        onToggleGuide = { isPrecisionGuideEnabled = it },
                        guideType = precisionGuideType,
                        onChangeGuideType = { precisionGuideType = it },
                        isRecognitionEnabled = isPrecisionRecogEnabled,
                        onToggleRecognition = {
                            viewModel.setShapeRecognitionEnabled(it)
                        },
                        onInsertText = { isTextModalOpen = true },
                        onImportPhotoRef = { isPhotoInspectorOpen = true },
                        onClearLayer = { viewModel.clearCurrentCel() }
                    )
                }
            }
        }

        // 4. BOTTOM TIMELINE DOCK (40dp Scrubber + Expandable NLE Drawer)
        if (!isZenMode && currentMode == A2StudioMode.DRAW) {
            A2TimelineDock(
                currentFrame = currentFrame,
                totalFrames = project.totalFrames,
                isPlaying = isPlaying,
                onTogglePlay = { viewModel.togglePlayback() },
                onStepPrev = { viewModel.stepFrame(-1) },
                onStepNext = { viewModel.stepFrame(1) },
                onSelectFrame = { viewModel.setCurrentFrame(it) },
                onAddFrame = { viewModel.addFrame() },
                onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                fps = project.fps,
                onChangeFps = {
                    viewModel.setFps(it)
                },
                isExpanded = isTimelineExpanded,
                onToggleExpand = { isTimelineExpanded = !isTimelineExpanded },
                videoClips = project.videoTrack.clips,
                selectedClipId = project.videoTrack.selectedClipId,
                onSelectClip = { viewModel.selectVideoClip(it) },
                onAddVideoClip = {
                    val hasReal = project.videoTrack.clips.any { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
                    if (hasReal) {
                        viewModel.addVideoClip()
                    } else {
                        videoPickerLauncher.launch("video/*")
                    }
                },
                onImportRealVideo = { videoPickerLauncher.launch("video/*") },
                onRazorSplit = { viewModel.splitVideoClip() },
                onTrimIn = { viewModel.trimVideoClipIn() },
                onTrimOut = { viewModel.trimVideoClipOut() },
                onRippleDelete = { viewModel.rippleDeleteVideoClip() },
                onCycleClipSpeed = { viewModel.cycleVideoClipSpeed() },
                onTogglePipVisible = { viewModel.toggleVideoPipVisibility() },
                onTogglePipUnderlay = { viewModel.toggleVideoUnderlayMode() },
                isPipVisible = project.videoTrack.pipTransform.isVisible,
                isUnderlayMode = project.videoTrack.pipTransform.isUnderlayMode,
                isVideoWorkspace = effectiveVideoMode,
                onOpenStickerImport = if (effectiveVideoMode) { { isStickerPickerOpen = true } } else null,
                onToggleRecordVoiceover = {
                    viewModel.showStatus("Voiceover recording arrives in Audio Engine pass")
                },
                isRecordingVoiceover = isRecordingVoiceover,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // 4b. CONCEPTS PALM REJECTION & LAYER SCOPE BAR (Drawing workspace only)
            if (!effectiveVideoMode) {
                A2PalmRejectBar(
                    isCanvasLocked = isCanvasLocked,
                    onToggleCanvasLock = { isCanvasLocked = !isCanvasLocked },
                    layerScope = layerScope,
                    onToggleLayerScope = {
                        layerScope = if (layerScope == LayerScope.ACTIVE) LayerScope.ALL else LayerScope.ACTIVE
                    },
                    fingerTouchMode = fingerTouchMode,
                    onToggleFingerMode = {
                        val nextMode = when (fingerTouchMode) {
                            FingerTouchMode.DRAW -> FingerTouchMode.PAN
                            FingerTouchMode.PAN -> FingerTouchMode.IGNORE
                            FingerTouchMode.IGNORE -> FingerTouchMode.DRAW
                        }
                        fingerTouchMode = nextMode
                        AppLogger.ui("FINGER_MODE_TOGGLED", nextMode.name)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .offset(y = if (isTimelineExpanded) (-264).dp else (-58).dp)
                )

                // 4c. CONCEPTS MINI RADAR NAVIGATOR (Bottom Left above Scrubber; hidden when NLE is expanded)
                AnimatedVisibility(
                    visible = !isTimelineExpanded,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .offset(x = 14.dp, y = (-62).dp)
                ) {
                    A2MiniNavigator(
                        onResetZoom = {
                            resetViewportSignal++
                            canvasRotationAngle = 0f
                            viewModel.showStatus("Canvas Fit Reset (100%)")
                        },
                        onShare = {
                            isExportModalOpen = true
                        },
                        onToggleTools = {
                            isBrushesMarketOpen = !isBrushesMarketOpen
                        }
                    )
                }
            }
        }

        // 5. CONCENTRIC COPIC COLOR WHEEL OVERLAY
        AnimatedVisibility(
            visible = isColorWheelOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 14.dp, y = 48.dp)
        ) {
            A2CopicColorWheel(
                activeColor = brushColor,
                onSelectColor = {
                    viewModel.setColor(it)
                    isColorWheelOpen = false
                },
                onEyedropper = {
                    viewModel.setTool(ToolType.EYEDROPPER)
                    isColorWheelOpen = false
                },
                onClose = { isColorWheelOpen = false }
            )
        }

        // 6. FULL BRUSHES & TEXTURE MARKET DRAWER
        AnimatedVisibility(
            visible = isBrushesMarketOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 224.dp, y = 56.dp)
        ) {
            A2BrushesDrawer(
                currentTool = currentTool,
                onSelectTool = { tool, size, opacity, smoothing ->
                    viewModel.setTool(tool)
                    viewModel.setBrushSize(size)
                    viewModel.setBrushOpacity(opacity)
                    viewModel.setBrushSmoothing(smoothing)
                    isBrushesMarketOpen = false
                },
                activeColor = brushColor,
                onClose = { isBrushesMarketOpen = false }
            )
        }

        // 7. PDF CAROUSEL SHELF
        AnimatedVisibility(
            visible = isPdfShelfOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp)
        ) {
            A2PdfCarouselShelf(
                documentTitle = project.pdfTrack.documentTitle,
                hasRealPdf = project.pdfTrack.pageIndices.isNotEmpty(),
                currentPage = pdfCurrentPage,
                totalPages = project.pdfTrack.totalDocumentPages,
                onPageChange = { pdfCurrentPage = it },
                isShowOnStage = project.pdfTrack.isEnabled,
                onToggleShowOnStage = { desired ->
                    if (project.pdfTrack.isEnabled != desired) {
                        viewModel.togglePdfTrack()
                    }
                },
                onImportPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                onExtractDiagramAsCel = {
                    viewModel.loadSamplePdfDocument()
                    isPdfShelfOpen = false
                },
                onClose = { isPdfShelfOpen = false }
            )
        }

        // 8. PHOTO ASSET INSPECTOR
        AnimatedVisibility(
            visible = isPhotoInspectorOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = 78.dp)
        ) {
            A2PhotoInspector(
                opacity = photoOpacity,
                onOpacityChange = { photoOpacity = it },
                onFlipH = { photoFlipH = !photoFlipH },
                onFlipV = { photoFlipV = !photoFlipV },
                onCrop = { Toast.makeText(context, "Crop Box Active", Toast.LENGTH_SHORT).show() },
                keyMode = photoKeyMode,
                onKeyModeChange = { photoKeyMode = it },
                keyTolerance = photoKeyTol,
                onKeyToleranceChange = { photoKeyTol = it },
                onUploadPhoto = { photoPickerLauncher.launch("image/*") },
                onClearPhoto = { stagedPhotoBitmap = null },
                onClose = { isPhotoInspectorOpen = false }
            )
        }

        // 9. STUDIO MODE OVERLAYS (Nodes, Velocity, Color Grade, 3D Multiplane)
        when (currentMode) {
            A2StudioMode.NODES -> {
                A2NodeCompositorOverlay(
                    graph = nodeGraph,
                    onAddNode = { viewModel.addGraphNode(it) },
                    onUpdateNodePosition = { id, x, y -> viewModel.updateNodePosition(id, x, y) },
                    onRemoveNode = { viewModel.deleteGraphNode(it) },
                    onAutoArrange = { viewModel.autoArrangeNodeGraph() },
                    onDone = { currentMode = A2StudioMode.DRAW },
                    modifier = Modifier.fillMaxSize()
                )
            }
            A2StudioMode.VELOCITY -> {
                A2VelocityCurveOverlay(
                    curve = velocityCurveState.curve,
                    onUpdateCurve = { viewModel.updateVelocityCurve(it) },
                    onDone = { currentMode = A2StudioMode.DRAW },
                    modifier = Modifier.fillMaxSize()
                )
            }
            A2StudioMode.GRADE -> {
                A2ColorGradeOverlay(
                    state = colorGradingState,
                    onStateChange = { viewModel.updateColorGradingState(it) },
                    onDone = { currentMode = A2StudioMode.DRAW },
                    modifier = Modifier.fillMaxSize()
                )
            }
            A2StudioMode.STAGE_3D -> {
                A2Stage3DOverlay(
                    project = project,
                    currentFrame = currentFrame,
                    isPlaying = isPlaying,
                    stagedPhotoBitmap = stagedPhotoBitmap,
                    photoOpacity = photoOpacity,
                    selectedLayerId = activeLayerId,
                    onSelectLayer = { viewModel.setActiveLayer(it) },
                    onSetCurrentFrame = { viewModel.setCurrentFrame(it) },
                    onTogglePlayback = { viewModel.togglePlayback() },
                    onUpdateLayerTransform = { id, ox, oy, pz, rx, ry, sc, op, asc ->
                        viewModel.updateLayerTransform3D(
                            layerId = id,
                            offsetX = ox,
                            offsetY = oy,
                            posZ = pz,
                            rotX = rx,
                            rotY = ry,
                            scale = sc,
                            opacity = op,
                            autoScaleComp = asc
                        )
                    },
                    onToggleLayerVisibility = { viewModel.toggleLayerVisibility(it) },
                    onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                    onBakeParallax = { pan, dolly ->
                        viewModel.bakeMultiplaneParallaxToProject(pan, dolly)
                    },
                    onDone = { currentMode = A2StudioMode.DRAW },
                    modifier = Modifier.fillMaxSize()
                )
            }
            A2StudioMode.DRAW -> { /* Rendered above */ }
        }

        // 10. COMPACT POPOVERS
        if (isPagesPopoverOpen) {
            A2PagesPopover(
                currentPage = 1,
                totalPages = 3,
                onSelectPage = { isPagesPopoverOpen = false },
                onAddPage = { Toast.makeText(context, "Added Storyboard Page", Toast.LENGTH_SHORT).show() },
                onClose = { isPagesPopoverOpen = false },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 14.dp, y = 78.dp)
            )
        }

        if (isOnionPopoverOpen) {
            A2OnionPopover(
                isEnabled = onionSkinConfig.enabled,
                onToggleEnabled = { viewModel.toggleOnionSkin() },
                opacity = onionSkinConfig.opacity,
                onOpacityChange = { viewModel.setOnionSkinConfig(onionSkinConfig.copy(opacity = it)) },
                onClose = { isOnionPopoverOpen = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-60).dp, y = 78.dp)
            )
        }

        if (isLayersPopoverOpen) {
            A2LayersPopover(
                layers = project.layers,
                activeLayerId = activeLayerId,
                onSelectLayer = { viewModel.setActiveLayer(it) },
                onToggleVisibility = { viewModel.toggleLayerVisibility(it) },
                onToggleLock = { viewModel.toggleLayerLock(it) },
                onAddLayer = { viewModel.addLayer() },
                isSceneBgVisible = isSceneBgVisible,
                onToggleSceneBg = { isSceneBgVisible = !isSceneBgVisible },
                onClose = { isLayersPopoverOpen = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-14).dp, y = 78.dp)
            )
        }

        // 11. MODALS
        if (isStylusModalOpen) {
            A2StylusSettingsModal(
                palmMode = palmRejectionMode,
                onPalmModeChange = { viewModel.setPalmRejectionMode(it) },
                pressureCurve = pressureCurve,
                onPressureCurveChange = { viewModel.setPressureCurve(it) },
                onClose = { isStylusModalOpen = false }
            )
        }

        if (isTextModalOpen) {
            A2TextPromptModal(
                onConfirm = { txt ->
                    Toast.makeText(context, "Added Text: $txt", Toast.LENGTH_SHORT).show()
                    isTextModalOpen = false
                },
                onCancel = { isTextModalOpen = false }
            )
        }

        // 11b. CONCEPTS WORKSPACE & INTERACTION SETTINGS DRAWER
        AnimatedVisibility(
            visible = isWorkspaceSettingsOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = 56.dp)
        ) {
            A2SettingsDrawer(
                paperPreset = selectedPaperPreset,
                onSelectPaperPreset = { selectedPaperPreset = it },
                palmMode = palmRejectionMode,
                onPalmModeChange = { viewModel.setPalmRejectionMode(it) },
                pressureCurve = pressureCurve,
                onPressureCurveChange = { viewModel.setPressureCurve(it) },
                onOpenLogsModal = { isLogsModalOpen = true },
                onClose = { isWorkspaceSettingsOpen = false }
            )
        }

        // 11c. CONCEPTS OBJECT LIBRARY DRAWER
        AnimatedVisibility(
            visible = isObjectLibraryOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = 56.dp)
        ) {
            A2ObjectLibraryDrawer(
                onSelectObject = { objName ->
                    Toast.makeText(context, "Placed Object: $objName on Cel $currentFrame", Toast.LENGTH_SHORT).show()
                    isObjectLibraryOpen = false
                },
                onClose = { isObjectLibraryOpen = false }
            )
        }

        // 11d. CONCEPTS MULTI-FORMAT EXPORT MODAL (MP4, PNG, SVG, DXF, JPG)
        if (isExportModalOpen) {
            var includeUnderlayAudio by remember { mutableStateOf(true) }
            A2ExportModal(
                hasVideoClip = project.videoTrack.clips.any { it.isCustomVideo && !it.videoUri.isNullOrBlank() },
                isPipPreviewActive = !project.videoTrack.pipTransform.isUnderlayMode || !project.videoTrack.isUnderlay,
                isTransparentBackground = project.backgroundPreset.isTransparent,
                showUnderlayAudioToggle = !effectiveVideoMode,
                includeUnderlayAudio = includeUnderlayAudio,
                onIncludeUnderlayAudioChange = { includeUnderlayAudio = it },
                onTriggerExport = { format, incBg ->
                    isExportModalOpen = false
                    when (format) {
                        ExportFormat.MP4 -> {
                            isExportingMp4 = true
                            viewModel.exportMp4(
                                stickerBitmap = stagedPhotoBitmap,
                                stickerOpacity = photoOpacity,
                                stickerFlipH = photoFlipH,
                                stickerFlipV = photoFlipV,
                                includeUnderlayAudio = includeUnderlayAudio
                            ) { file ->
                                isExportingMp4 = false
                                if (file != null && file.exists()) {
                                    Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                    shareExportedFile(file, "video/mp4", "Share MP4 Animation")
                                } else {
                                    Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        ExportFormat.GIF -> {
                            isExportingMp4 = true
                            viewModel.exportGif(withBackground = incBg) { file ->
                                isExportingMp4 = false
                                if (file != null && file.exists()) {
                                    Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                    shareExportedFile(file, "image/gif", "Share Animated GIF")
                                } else {
                                    Toast.makeText(context, "GIF Export failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        ExportFormat.PNG -> {
                            viewModel.exportImage(ExportFormat.PNG, includeBackground = incBg) { file ->
                                if (file != null && file.exists()) {
                                    Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                    shareExportedFile(file, "image/png", "Share Frame PNG")
                                } else {
                                    Toast.makeText(context, "PNG Export failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        ExportFormat.SVG -> {
                            viewModel.exportSvg(includeBackground = incBg) { file ->
                                if (file != null && file.exists()) {
                                    Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                    shareExportedFile(file, "image/svg+xml", "Share Vector SVG")
                                } else {
                                    Toast.makeText(context, "SVG Export failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        ExportFormat.JPG -> {
                            viewModel.exportImage(ExportFormat.JPG, includeBackground = true) { file ->
                                if (file != null && file.exists()) {
                                    Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                    shareExportedFile(file, "image/jpeg", "Share Frame JPG")
                                } else {
                                    Toast.makeText(context, "JPG Export failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                },
                onClose = { isExportModalOpen = false }
            )
        }

        // 11e. REAL PDF DOCUMENT IMPORT & CEL EXTRACTION DIALOG
        if (isPdfImportDialogOpen && pdfFile != null) {
            PdfImportDialog(
                pdfFile = pdfFile,
                documentTitle = pdfDocumentTitle,
                onDismiss = { viewModel.closePdfImportDialog() },
                onLoadSamplePdf = { viewModel.loadSamplePdfDocument() },
                onConfirmImport = { file, config ->
                    viewModel.commitPdfImport(file, config)
                }
            )
        }

        // 12. FLOATING EXIT ZEN PILL (when in Zen Mode)
        if (isZenMode) {
            GlassPill(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .clickable { isZenMode = false },
                cornerRadius = 14.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Show UI",
                        tint = A2Theme.Accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Show UI",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 13. EXPORTING PROGRESS INDICATOR
        if (isExportingMp4) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                GlassPill(
                    modifier = Modifier.width(260.dp),
                    cornerRadius = 20.dp
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = A2Theme.Accent)
                        Text(
                            text = "Streaming MediaCodec MP4...",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Saving to Movies/FrameForge",
                            color = A2Theme.Amber,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // 14. LOGS TAKER & CRASH FORENSICS MODAL
        if (isLogsModalOpen) {
            A2LogsModal(
                onDismissRequest = { isLogsModalOpen = false }
            )
        }

        // 15. PROJECTS GALLERY & SAVE/LOAD MODAL
        if (isGalleryOpen) {
            GalleryDialog(
                savedProjects = savedProjects,
                onLoadProject = { projectId -> viewModel.loadProject(projectId) },
                onNewProject = { presetLabel ->
                    val preset = com.example.frameforge.model.CanvasResolutionPreset.values()
                        .find { it.label == presetLabel }
                        ?: com.example.frameforge.model.CanvasResolutionPreset.FULL_HD_1080
                    viewModel.createNewProject("Studio Sequence", preset.width, preset.height, 12)
                    isGalleryOpen = false
                },
                onSaveCurrentProject = { viewModel.saveCurrentProject() },
                onClose = { isGalleryOpen = false }
            )
        }

        // 16. DRAWING STICKER PICKER MODAL (Video Workspace: overlay PNG cel frame from saved DRAW projects)
        if (isStickerPickerOpen) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var drawProjects by remember { mutableStateOf<List<com.example.frameforge.export.SavedProjectSummary>>(emptyList()) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                drawProjects = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    viewModel.listProjectSummaries()
                        .filter { it.projectType == com.example.frameforge.model.ProjectType.DRAW }
                }
            }
            androidx.compose.ui.window.Dialog(onDismissRequest = { isStickerPickerOpen = false }) {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF141824)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Import Drawing Sticker (PNG)",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pick a saved Drawing project to overlay Frame 1 as a transparent RGBA PNG sticker. Multi-frame animated stickers arrive in Phase 4A.",
                            color = A2Theme.TextMuted,
                            fontSize = 11.sp
                        )
                        if (drawProjects.isEmpty()) {
                            Text(
                                text = "No saved Drawing projects yet. Create & save one from Home first.",
                                color = A2Theme.Amber,
                                fontSize = 11.sp
                            )
                        } else {
                            drawProjects.take(8).forEach { summary ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .clickable {
                                            isStickerPickerOpen = false
                                            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                val loaded = com.example.frameforge.export.ProjectStorage(context).loadProject(summary.id)
                                                val bmp = loaded?.let { drawProj ->
                                                    com.example.frameforge.engine.DrawingEngine.compositeFrame(
                                                        width = drawProj.canvasWidth,
                                                        height = drawProj.canvasHeight,
                                                        frameIndex = 0,
                                                        layers = drawProj.layers,
                                                        cels = drawProj.cels,
                                                        backgroundColor = null,
                                                        totalFrames = drawProj.totalFrames,
                                                        fps = drawProj.fps
                                                    )
                                                }
                                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                    if (bmp != null) {
                                                        stagedPhotoBitmap = bmp
                                                        photoOpacity = 1.0f
                                                        viewModel.showStatus("Loaded PNG Sticker: ${summary.name}")
                                                    } else {
                                                        viewModel.showStatus("Could not render drawing sticker")
                                                    }
                                                }
                                            }
                                        }
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(summary.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${summary.strokeCount} strokes", color = A2Theme.Accent, fontSize = 10.sp)
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            androidx.compose.material3.TextButton(onClick = { isStickerPickerOpen = false }) {
                                Text("Close", color = A2Theme.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
