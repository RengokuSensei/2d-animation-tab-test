package com.example.frameforge.ui.painting

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.model.ToolType
import com.example.frameforge.ui.a2.A2ExportModal
import com.example.frameforge.ui.a2.CanvasPaperPreset
import com.example.frameforge.ui.a2.ExportFormat
import com.example.frameforge.ui.a2.FingerTouchMode
import com.example.frameforge.ui.a2.GridType
import com.example.frameforge.ui.a2.GuideType
import com.example.frameforge.ui.components.ExportCompletedBanner
import com.example.frameforge.ui.components.ExportShareHelper
import com.example.frameforge.ui.components.ExportedArtifact
import com.example.frameforge.ui.components.StudioColorDiscPanel
import com.example.frameforge.ui.popovers.PdfImportDialog
import com.example.frameforge.ui.settings.studioNavigationBarPadding
import com.example.frameforge.ui.settings.studioStatusBarPadding
import com.example.frameforge.ui.theme.StudioTheme
import com.example.frameforge.viewmodel.StudioViewModel
import java.io.File

private enum class PaintBarTool(val label: String, val tool: ToolType) {
    BRUSH("Brush", ToolType.PEN),
    ERASER("Eraser", ToolType.ERASER),
    FILL("Fill", ToolType.FILL),
    HIGHLIGHT("Marker", ToolType.HIGHLIGHTER),
    EYEDROPPER("Pick", ToolType.EYEDROPPER)
}

/**
 * Milestone UI-3: Minimalist 2D Painting & Cel Studio (Concept Board #4 Obsidian Layout).
 * Features >= 80% unobstructed canvas, auto-hiding translucent panels under active Stylus strokes,
 * compact left Size/Opacity/Color Disc pill, collapsible right Layers & PDF Reference drawer,
 * and slim foldable flipbook cel strip at bottom.
 */
@Composable
fun PaintingStudioScreen(
    viewModel: StudioViewModel,
    onNavigateHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val project by viewModel.project.collectAsState()
    val currentFrame by viewModel.currentFrame.collectAsState()
    val activeLayerId by viewModel.activeLayerId.collectAsState()
    val currentTool by viewModel.currentTool.collectAsState()
    val brushColor by viewModel.brushColor.collectAsState()
    val brushSize by viewModel.brushSize.collectAsState()
    val brushOpacity by viewModel.brushOpacity.collectAsState()
    val brushSmoothing by viewModel.brushSmoothing.collectAsState()
    val activeBrush by viewModel.activeBrush.collectAsState()
    val activeBrushCategory by viewModel.activeBrushCategory.collectAsState()
    val recentColors by viewModel.recentColors.collectAsState()
    val customPalette by viewModel.customPalette.collectAsState()
    val colorPickerTab by viewModel.colorPickerTab.collectAsState()

    val currentStroke by viewModel.currentStroke.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val playbackMode by viewModel.playbackMode.collectAsState()
    val onionSkinConfig by viewModel.onionSkinConfig.collectAsState()
    val symmetryMode by viewModel.symmetryMode.collectAsState()
    val fillTolerance by viewModel.fillTolerance.collectAsState()
    val fillCloseGapPx by viewModel.fillCloseGapPx.collectAsState()
    val fillSampleAll by viewModel.fillSampleAllLayers.collectAsState()

    val palmRejectionMode by viewModel.palmRejectionMode.collectAsState()
    val pressureCurve by viewModel.pressureCurve.collectAsState()
    val penButtonAction by viewModel.penButtonAction.collectAsState()
    val snapRightAngles by viewModel.snapRightAngles.collectAsState()
    val isShapeRecogEnabled by viewModel.isShapeRecognitionEnabled.collectAsState()
    val colorGradingState by viewModel.colorGradingState.collectAsState()
    val shiftAndTraceState by viewModel.shiftAndTraceState.collectAsState()

    val canUndo by viewModel.canUndoFlow.collectAsState()
    val canRedo by viewModel.canRedoFlow.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val savedProjects by viewModel.savedProjects.collectAsState()
    val isPdfImportDialogOpen by viewModel.isPdfImportDialogOpen.collectAsState()
    val pdfFile by viewModel.pdfFile.collectAsState()
    val pdfDocumentTitle by viewModel.pdfDocumentTitle.collectAsState()

    // Studio UI local state
    var isZenMode by remember { mutableStateOf(false) }
    var isColorDiscOpen by remember { mutableStateOf(false) }
    var isBrushStudioOpen by remember { mutableStateOf(false) }
    var isFillTuningOpen by remember { mutableStateOf(false) }
    var isRightDrawerOpen by remember { mutableStateOf(false) }
    var drawerTab by remember { mutableStateOf(PaintingDrawerTab.LAYERS) }
    var isTimelineExpanded by remember { mutableStateOf(true) }
    var isExportModalOpen by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var lastExportedArtifact by remember { mutableStateOf<ExportedArtifact?>(null) }
    var previousBrushTool by remember { mutableStateOf(ToolType.PEN) }
    var previousColor by remember { mutableStateOf(brushColor) }

    // Paper, Grid, Guide, Canvas Ergonomics
    var paperPreset by remember { mutableStateOf(CanvasPaperPreset.HEAVYWEIGHT) }
    var isGridEnabled by remember { mutableStateOf(false) }
    var gridType by remember { mutableStateOf(GridType.NO_GRID) }
    var isGuideEnabled by remember { mutableStateOf(false) }
    var guideType by remember { mutableStateOf(GuideType.ARC) }
    var isMeasureEnabled by remember { mutableStateOf(false) }
    var isCanvasLocked by remember { mutableStateOf(false) }
    var fingerTouchMode by remember { mutableStateOf(FingerTouchMode.DRAW) }

    // Reference overlays
    var pdfCurrentPage by remember { mutableIntStateOf(1) }
    var stagedPhotoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var photoOpacity by remember { mutableFloatStateOf(0.85f) }
    var photoFlipH by remember { mutableStateOf(false) }
    var photoFlipV by remember { mutableStateOf(false) }
    var includeUnderlayAudio by remember { mutableStateOf(true) }

    // Auto-hide HUD while a live pen stroke is active
    val isActivelyDrawing = currentStroke != null
    val hudAlpha by animateFloatAsState(
        targetValue = if (isActivelyDrawing) 0.14f else 1.0f,
        animationSpec = tween(durationMillis = if (isActivelyDrawing) 120 else 200),
        label = "painting_hud_alpha"
    )

    val pdfPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.openPdfImportDialogWithUri(uri)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bmp != null) {
                    stagedPhotoBitmap = bmp
                    viewModel.showStatus("Loaded Photo Ref (${bmp.width}×${bmp.height})")
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Photo error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            var fileName = "underlay_clip.mp4"
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) fileName = cursor.getString(idx)
                    }
                }
            } catch (_: Exception) {}
            viewModel.importRealVideo(uri, fileName)
        }
    }

    fun onExportCompleted(file: File?, mimeType: String, shareTitle: String, publicHint: String?) {
        if (file != null && file.exists()) {
            val artifact = ExportedArtifact(
                file = file,
                mimeType = mimeType,
                shareTitle = shareTitle,
                publicHint = publicHint
            )
            lastExportedArtifact = artifact
            Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
            ExportShareHelper.shareExportedFile(context, file, mimeType, shareTitle)
        } else {
            Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    fun activateTool(tool: ToolType) {
        if (tool != ToolType.EYEDROPPER) {
            previousBrushTool = tool
        }
        if (tool == ToolType.FILL) {
            isBrushStudioOpen = false
        }
        viewModel.setTool(tool)
    }

    BackHandler(enabled = isZenMode || isExportModalOpen || isColorDiscOpen || isBrushStudioOpen || isFillTuningOpen || isRightDrawerOpen) {
        when {
            isZenMode -> isZenMode = false
            isExportModalOpen -> isExportModalOpen = false
            isColorDiscOpen -> isColorDiscOpen = false
            isBrushStudioOpen -> isBrushStudioOpen = false
            isFillTuningOpen -> isFillTuningOpen = false
            isRightDrawerOpen -> isRightDrawerOpen = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(StudioTheme.ObsidianBg)
            .testTag("painting_studio_screen")
    ) {
        // 1. FULL-BLEED CANVAS STAGE (>= 80% unobstructed viewport)
        PaintingCanvasView(
            project = project,
            currentFrame = currentFrame,
            activeLayerId = activeLayerId,
            isPlaying = isPlaying,
            currentTool = currentTool,
            currentColor = brushColor,
            currentStroke = currentStroke,
            onionSkinConfig = onionSkinConfig,
            symmetryMode = symmetryMode,
            isCanvasLocked = isCanvasLocked,
            paperPreset = paperPreset,
            isGridEnabled = isGridEnabled,
            gridType = gridType,
            isGuideEnabled = isGuideEnabled,
            guideType = guideType,
            isMeasureEnabled = isMeasureEnabled,
            palmRejectionMode = palmRejectionMode,
            fingerTouchMode = fingerTouchMode,
            pressureCurve = pressureCurve,
            penButtonAction = penButtonAction,
            snapRightAngles = snapRightAngles,
            colorGradingState = colorGradingState,
            shiftAndTraceState = shiftAndTraceState,
            stagedPhotoBitmap = stagedPhotoBitmap,
            photoOpacity = photoOpacity,
            photoFlipH = photoFlipH,
            photoFlipV = photoFlipV,
            onStartStroke = { x, y, p, overrideTool ->
                isColorDiscOpen = false
                isBrushStudioOpen = false
                isFillTuningOpen = false
                viewModel.startStroke(x, y, p, overrideTool)
            },
            onUpdateStrokeBatch = { pts -> viewModel.updateStrokeBatch(pts) },
            onFinishStroke = { viewModel.finishStroke() },
            onCancelStroke = { viewModel.cancelStroke() },
            onFloodFill = { x, y -> viewModel.applyScanlineFloodFill(x, y) },
            onPickEyedropperColor = { sampled ->
                previousColor = brushColor
                viewModel.selectColor(sampled)
                if (currentTool == ToolType.EYEDROPPER) {
                    viewModel.setTool(previousBrushTool)
                }
                viewModel.showStatus("Sampled color")
            },
            onTwoFingerUndo = { viewModel.undo() },
            onThreeFingerRedo = { viewModel.redo() },
            modifier = Modifier.fillMaxSize()
        )

        if (!isZenMode) {
            // 2. FLOATING TOP MINIMAL BAR
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .studioStatusBarPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .alpha(hudAlpha)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, StudioTheme.HairlineBright.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
                color = StudioTheme.PanelSurface.copy(alpha = 0.88f),
                tonalElevation = 12.dp
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isNarrow = maxWidth < 1000.dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (isNarrow) 8.dp else 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Home + Project Title & Specs
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    viewModel.saveCurrentProject()
                                    onNavigateHome()
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Home, contentDescription = "Home", tint = StudioTheme.TextPrimary, modifier = Modifier.size(18.dp))
                            }
                            Column(modifier = Modifier.widthIn(max = if (isNarrow) 128.dp else 210.dp)) {
                                Text(
                                    text = project.name,
                                    color = StudioTheme.TextPrimary,
                                    fontSize = if (isNarrow) 11.sp else 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${project.canvasWidth}×${project.canvasHeight} · ${project.fps}fps",
                                    color = StudioTheme.TextMuted,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                            }
                        }

                        // Center: Horizontally scrollable Primary Tool Switcher so Fill never clips in Portrait
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 4.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PaintBarTool.entries.forEach { item ->
                                val isSelected = if (item == PaintBarTool.BRUSH) {
                                    currentTool != ToolType.ERASER &&
                                        currentTool != ToolType.SOFT_ERASER &&
                                        currentTool != ToolType.FILL &&
                                        currentTool != ToolType.HIGHLIGHTER &&
                                        currentTool != ToolType.EYEDROPPER
                                } else {
                                    currentTool == item.tool
                                }
                                val targetTool = if (item == PaintBarTool.BRUSH) activeBrush.toolType else item.tool
                                val icon = when (item) {
                                    PaintBarTool.BRUSH -> Icons.Default.Brush
                                    PaintBarTool.ERASER -> Icons.Default.AutoAwesome
                                    PaintBarTool.FILL -> Icons.Default.FormatColorFill
                                    PaintBarTool.HIGHLIGHT -> Icons.Default.Gesture
                                    PaintBarTool.EYEDROPPER -> Icons.Default.Colorize
                                }
                                TopToolChip(
                                    label = item.label,
                                    icon = icon,
                                    selected = isSelected,
                                    accent = if (item == PaintBarTool.FILL) StudioTheme.AudioEmerald else StudioTheme.CoralAccent,
                                    onClick = { activateTool(targetTool) }
                                )
                            }
                        }

                        // Right: Undo/Redo, Layers, PDF Ref, Zen, Save, Export
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.undo() },
                                enabled = canUndo,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "Undo",
                                    tint = if (canUndo) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.redo() },
                                enabled = canRedo,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Redo,
                                    contentDescription = "Redo",
                                    tint = if (canRedo) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            TopDrawerPill(
                                label = "Layers",
                                icon = Icons.Default.Layers,
                                active = isRightDrawerOpen && drawerTab == PaintingDrawerTab.LAYERS,
                                onClick = {
                                    if (isRightDrawerOpen && drawerTab == PaintingDrawerTab.LAYERS) {
                                        isRightDrawerOpen = false
                                    } else {
                                        drawerTab = PaintingDrawerTab.LAYERS
                                        isRightDrawerOpen = true
                                    }
                                }
                            )
                            TopDrawerPill(
                                label = "PDF",
                                icon = Icons.Default.PictureAsPdf,
                                active = isRightDrawerOpen && drawerTab == PaintingDrawerTab.REFERENCE,
                                onClick = {
                                    if (isRightDrawerOpen && drawerTab == PaintingDrawerTab.REFERENCE) {
                                        isRightDrawerOpen = false
                                    } else {
                                        drawerTab = PaintingDrawerTab.REFERENCE
                                        isRightDrawerOpen = true
                                    }
                                }
                            )
                            IconButton(onClick = { isZenMode = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Fullscreen, contentDescription = "Zen Mode", tint = StudioTheme.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.saveCurrentProject() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Save, contentDescription = "Save", tint = StudioTheme.AudioEmerald, modifier = Modifier.size(18.dp))
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StudioTheme.CoralAccent)
                                    .clickable { isExportModalOpen = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = "Export", tint = Color.White, modifier = Modifier.size(14.dp))
                                Text("Export", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 3. LEFT EDGE TRANSLUCENT BRUSH PILL + POPOVERS
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .alpha(hudAlpha),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PaintingLeftBrushRail(
                    brushSize = brushSize,
                    brushOpacity = brushOpacity,
                    brushColor = brushColor,
                    currentTool = currentTool,
                    symmetryMode = symmetryMode,
                    isColorDiscOpen = isColorDiscOpen,
                    isBrushStudioOpen = isBrushStudioOpen,
                    onBrushSizeChange = { viewModel.setBrushSize(it) },
                    onBrushOpacityChange = { viewModel.setBrushOpacity(it) },
                    onToggleColorDisc = {
                        isBrushStudioOpen = false
                        isFillTuningOpen = false
                        isColorDiscOpen = !isColorDiscOpen
                    },
                    onToggleBrushStudio = {
                        isColorDiscOpen = false
                        isFillTuningOpen = false
                        isBrushStudioOpen = !isBrushStudioOpen
                    },
                    onActivateEyedropper = {
                        if (currentTool == ToolType.EYEDROPPER) {
                            viewModel.setTool(previousBrushTool)
                        } else {
                            previousBrushTool = currentTool
                            viewModel.setTool(ToolType.EYEDROPPER)
                        }
                    },
                    onCycleSymmetry = { viewModel.cycleSymmetryMode() },
                    onToggleFillTuning = {
                        isColorDiscOpen = false
                        isBrushStudioOpen = false
                        isFillTuningOpen = !isFillTuningOpen
                    }
                )

                if (isColorDiscOpen && !isActivelyDrawing) {
                    StudioColorDiscPanel(
                        selectedColor = brushColor,
                        previousColor = previousColor,
                        recentColors = recentColors,
                        customPalette = customPalette,
                        activeTab = colorPickerTab,
                        onTabChange = { viewModel.setColorPickerTab(it) },
                        onColorSelected = { c ->
                            previousColor = brushColor
                            viewModel.selectColor(c)
                        },
                        onAddCustomSwatch = { viewModel.addColorToCustomPalette(it) },
                        onRemoveCustomSwatch = { viewModel.removeColorFromCustomPalette(it) },
                        onActivateEyedropper = {
                            isColorDiscOpen = false
                            previousBrushTool = currentTool
                            viewModel.setTool(ToolType.EYEDROPPER)
                        },
                        onClose = { isColorDiscOpen = false }
                    )
                }

                if (isBrushStudioOpen && !isActivelyDrawing) {
                    PaintingBrushStudioPopover(
                        activeBrush = activeBrush,
                        activeCategory = activeBrushCategory,
                        brushColor = brushColor,
                        brushSmoothing = brushSmoothing,
                        onSelectCategory = { viewModel.selectBrushCategory(it) },
                        onSelectBrush = { brush ->
                            previousBrushTool = brush.toolType
                            viewModel.selectBrush(brush)
                        },
                        onSmoothingChange = { viewModel.setBrushSmoothing(it) },
                        onClose = { isBrushStudioOpen = false }
                    )
                }

                if (isFillTuningOpen && !isActivelyDrawing) {
                    PaintingFillTuningPopover(
                        tolerance = fillTolerance,
                        closeGapPx = fillCloseGapPx,
                        sampleAllLayers = fillSampleAll,
                        onToleranceChange = { viewModel.setFillTolerance(it) },
                        onCloseGapChange = { viewModel.setFillCloseGapPx(it) },
                        onSampleAllChange = { viewModel.setFillSampleAllLayers(it) },
                        onClose = { isFillTuningOpen = false }
                    )
                }
            }

            // 4. RIGHT COLLAPSIBLE LAYERS & PDF REFERENCE DRAWER
            AnimatedVisibility(
                visible = isRightDrawerOpen && !isActivelyDrawing,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .studioStatusBarPadding()
                    .studioNavigationBarPadding()
                    .padding(top = 64.dp, end = 12.dp, bottom = 118.dp)
            ) {
                PaintingLayersAndRefDrawer(
                    project = project,
                    currentFrame = currentFrame,
                    activeLayerId = activeLayerId,
                    activeTab = drawerTab,
                    onSelectTab = { drawerTab = it },
                    onClose = { isRightDrawerOpen = false },
                    onSelectLayer = { viewModel.setActiveLayer(it) },
                    onAddLayer = { viewModel.addLayer() },
                    onDuplicateLayer = { viewModel.duplicateLayer(it) },
                    onMergeLayerDown = { viewModel.mergeLayerDown(it) },
                    onDeleteLayer = { viewModel.deleteLayer(it) },
                    onClearCel = { viewModel.clearCurrentCel() },
                    onMoveLayer = { from, to -> viewModel.moveLayer(from, to) },
                    onToggleLayerVisibility = { viewModel.toggleLayerVisibility(it) },
                    onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                    onToggleLayerAlphaLock = { viewModel.toggleLayerAlphaLock(it) },
                    onToggleLayerOnionPin = { viewModel.toggleLayerOnionSkinPin(it) },
                    onSetLayerOpacity = { id, op -> viewModel.setLayerOpacity(id, op) },
                    onSetLayerBlendMode = { id, blend -> viewModel.setLayerBlendMode(id, blend) },
                    hasRealPdf = pdfFile != null,
                    pdfCurrentPage = pdfCurrentPage,
                    onPdfPageChange = { nextPage ->
                        pdfCurrentPage = nextPage
                        val hold = project.pdfTrack.holdFramesPerPage.coerceAtLeast(1)
                        viewModel.setCurrentFrame(((nextPage - 1) * hold).coerceIn(0, (project.totalFrames - 1).coerceAtLeast(0)))
                    },
                    onImportPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    onLoadSamplePdf = { viewModel.loadSamplePdfDocument() },
                    onTogglePdfTrack = { viewModel.togglePdfTrack() },
                    onSetPdfOpacity = { viewModel.setPdfTrackOpacity(it) },
                    onTogglePaintDirectlyOnPdf = { viewModel.togglePaintDirectlyOnPdf() },
                    hasStagedPhoto = stagedPhotoBitmap != null,
                    photoOpacity = photoOpacity,
                    photoFlipH = photoFlipH,
                    photoFlipV = photoFlipV,
                    onImportPhotoRef = { photoPickerLauncher.launch("image/*") },
                    onClearPhotoRef = { stagedPhotoBitmap = null },
                    onPhotoOpacityChange = { photoOpacity = it },
                    onTogglePhotoFlipH = { photoFlipH = !photoFlipH },
                    onTogglePhotoFlipV = { photoFlipV = !photoFlipV },
                    onImportVideoUnderlay = { videoPickerLauncher.launch("video/*") },
                    paperPreset = paperPreset,
                    onSelectPaperPreset = { paperPreset = it },
                    isGridEnabled = isGridEnabled,
                    gridType = gridType,
                    onSelectGrid = { en, t ->
                        isGridEnabled = en
                        gridType = t
                    },
                    isGuideEnabled = isGuideEnabled,
                    guideType = guideType,
                    onSelectGuide = { en, t ->
                        isGuideEnabled = en
                        guideType = t
                    },
                    isShapeRecogEnabled = isShapeRecogEnabled,
                    onToggleShapeRecog = { viewModel.setShapeRecognitionEnabled(it) },
                    isMeasureEnabled = isMeasureEnabled,
                    onToggleMeasure = { isMeasureEnabled = it },
                    isCanvasLocked = isCanvasLocked,
                    onToggleCanvasLock = { isCanvasLocked = !isCanvasLocked },
                    palmRejectionMode = palmRejectionMode,
                    onSetPalmRejection = { viewModel.setPalmRejectionMode(it) },
                    fingerTouchMode = fingerTouchMode,
                    onSetFingerTouchMode = { fingerTouchMode = it },
                    penButtonAction = penButtonAction,
                    onSetPenButtonAction = { viewModel.setPenButtonAction(it) },
                    pressureCurve = pressureCurve,
                    onSetPressureCurve = { viewModel.setPressureCurve(it) },
                    snapRightAngles = snapRightAngles,
                    onToggleSnapRightAngles = { viewModel.setSnapRightAngles(it) }
                )
            }

            // 5. BOTTOM SLIM FOLDABLE FLIPBOOK CEL BAR
            PaintingTimelineBar(
                project = project,
                currentFrame = currentFrame,
                isPlaying = isPlaying,
                playbackMode = playbackMode,
                onionSkinConfig = onionSkinConfig,
                isExpanded = isTimelineExpanded,
                onToggleExpanded = { isTimelineExpanded = !isTimelineExpanded },
                onSelectFrame = { viewModel.setCurrentFrame(it) },
                onStepFrame = { viewModel.stepFrame(it) },
                onTogglePlay = { viewModel.togglePlayback() },
                onCyclePlaybackMode = { viewModel.cyclePlaybackMode() },
                onSetFps = { viewModel.setFps(it) },
                onToggleOnionSkin = { viewModel.toggleOnionSkin() },
                onCycleOnionRange = {
                    val nextCount = (onionSkinConfig.prevFramesCount % 3) + 1
                    viewModel.setOnionSkinConfig(
                        onionSkinConfig.copy(prevFramesCount = nextCount, nextFramesCount = nextCount)
                    )
                },
                onAddFrame = { viewModel.addFrame() },
                onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                onDeleteFrame = { viewModel.deleteCurrentFrame() },
                onCycleHoldDuration = {
                    val currHold = project.cels.find { it.frameIndex == currentFrame }?.holdDuration ?: 1
                    val nextHold = when (currHold) {
                        1 -> 2
                        2 -> 3
                        3 -> 4
                        else -> 1
                    }
                    viewModel.setCelHoldDuration(currentFrame, nextHold)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .alpha(hudAlpha)
            )
        } else {
            // ZEN MODE EXIT PILL
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .studioStatusBarPadding()
                    .padding(14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioTheme.PanelSurface.copy(alpha = 0.88f))
                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(14.dp))
                    .clickable { isZenMode = false }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Default.FullscreenExit, contentDescription = "Show UI", tint = StudioTheme.CoralAccent, modifier = Modifier.size(15.dp))
                Text("Show UI", color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // STATUS TOAST BANNER
        if (!statusMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .studioStatusBarPadding()
                    .padding(top = 64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioTheme.PanelElevated.copy(alpha = 0.92f))
                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(statusMessage!!, color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }

        // EXPORT COMPLETE SNACKBAR + SHARE
        if (lastExportedArtifact != null) {
            ExportCompletedBanner(
                artifact = lastExportedArtifact,
                onShare = { art ->
                    ExportShareHelper.shareExportedFile(context, art.file, art.mimeType, art.shareTitle)
                },
                onDismiss = { lastExportedArtifact = null },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .studioStatusBarPadding()
                    .padding(top = 64.dp)
            )
        }

        // EXPORT MODAL (reuses real ExportRouter + Media3 + Mp4Encoder + GifEncoder + PNG/SVG/JPG)
        if (isExportModalOpen) {
            A2ExportModal(
                hasVideoClip = project.videoTrack.clips.any { it.isCustomVideo },
                isTransparentBackground = project.backgroundPreset.isTransparent,
                showUnderlayAudioToggle = project.videoTrack.clips.any { it.isCustomVideo },
                includeUnderlayAudio = includeUnderlayAudio,
                onIncludeUnderlayAudioChange = { includeUnderlayAudio = it },
                onTriggerExport = { format, incBg ->
                    isExportModalOpen = false
                    when (format) {
                        ExportFormat.MP4 -> {
                            isExporting = true
                            viewModel.exportMp4(
                                stickerBitmap = stagedPhotoBitmap,
                                stickerOpacity = photoOpacity,
                                stickerFlipH = photoFlipH,
                                stickerFlipV = photoFlipV,
                                includeUnderlayAudio = includeUnderlayAudio
                            ) { file ->
                                isExporting = false
                                onExportCompleted(file, "video/mp4", "Share Animation MP4", "Movies/FrameForge")
                            }
                        }
                        ExportFormat.GIF -> {
                            isExporting = true
                            viewModel.exportGif(withBackground = incBg) { file ->
                                isExporting = false
                                onExportCompleted(file, "image/gif", "Share Animation GIF", null)
                            }
                        }
                        ExportFormat.PNG -> {
                            viewModel.exportImage(ExportFormat.PNG, includeBackground = incBg) { file ->
                                onExportCompleted(file, "image/png", "Share Frame PNG", "Pictures/FrameForge")
                            }
                        }
                        ExportFormat.SVG -> {
                            viewModel.exportSvg(includeBackground = incBg) { file ->
                                onExportCompleted(file, "image/svg+xml", "Share Vector SVG", null)
                            }
                        }
                        ExportFormat.JPG -> {
                            viewModel.exportImage(ExportFormat.JPG, includeBackground = true) { file ->
                                onExportCompleted(file, "image/jpeg", "Share Frame JPG", "Pictures/FrameForge")
                            }
                        }
                    }
                },
                onClose = { isExportModalOpen = false }
            )
        }

        // PDF IMPORT MODAL
        if (isPdfImportDialogOpen && pdfFile != null) {
            PdfImportDialog(
                pdfFile = pdfFile,
                documentTitle = pdfDocumentTitle,
                onDismiss = { viewModel.closePdfImportDialog() },
                onLoadSamplePdf = { viewModel.loadSamplePdfDocument() },
                onConfirmImport = { file, cfg -> viewModel.commitPdfImport(file, cfg) }
            )
        }

        // EXPORTING PROGRESS OVERLAY
        if (isExporting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.68f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = StudioTheme.PanelSurface,
                    modifier = Modifier.border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = StudioTheme.CoralAccent)
                        Text("Rendering Animation...", color = StudioTheme.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else StudioTheme.FieldSurface.copy(alpha = 0.65f))
            .border(
                width = 1.dp,
                color = if (selected) accent else StudioTheme.Hairline,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) accent else StudioTheme.TextSecondary, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun TopDrawerPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) StudioTheme.VideoIndigo.copy(alpha = 0.24f) else StudioTheme.FieldSurface.copy(alpha = 0.7f))
            .border(
                width = 1.dp,
                color = if (active) StudioTheme.VideoIndigo else StudioTheme.Hairline,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (active) StudioTheme.VideoIndigo else StudioTheme.TextSecondary, modifier = Modifier.size(14.dp))
        Text(label, color = if (active) StudioTheme.TextPrimary else StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
