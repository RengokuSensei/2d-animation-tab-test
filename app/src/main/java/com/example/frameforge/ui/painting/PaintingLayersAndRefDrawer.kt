package com.example.frameforge.ui.painting

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.PorterDuff
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.engine.PenButtonAction
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.BlendModeType
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.PalmRejectionMode
import com.example.frameforge.model.PressureCurve
import com.example.frameforge.ui.a2.CanvasPaperPreset
import com.example.frameforge.ui.a2.FingerTouchMode
import com.example.frameforge.ui.a2.GridType
import com.example.frameforge.ui.a2.GuideType
import com.example.frameforge.ui.theme.CheckerboardSwatchCanvas
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.roundToInt

enum class PaintingDrawerTab(val label: String) {
    LAYERS("Layers"),
    REFERENCE("Ref / PDF"),
    CANVAS("Canvas")
}

/**
 * ToonCraft-inspired diff-cached layer thumbnail generator.
 * Re-renders a layer's cel thumbnail ONLY when `(frameIndex, strokesHash)` changes.
 */
private class LayerThumbnailCache {
    private val cache = HashMap<String, Pair<Int, ImageBitmap>>()

    fun get(
        layer: AnimationLayer,
        cel: DrawingCel?,
        docW: Int,
        docH: Int,
        frameIndex: Int
    ): ImageBitmap? {
        val digest = (frameIndex * 31) + (cel?.strokes?.hashCode() ?: 0)
        cache[layer.id]?.let { (savedDigest, bmp) ->
            if (savedDigest == digest) return bmp
        }
        val thumbW = 96
        val thumbH = ((96f * docH) / docW.coerceAtLeast(1)).roundToInt().coerceIn(40, 96)
        val bmp = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(AndroidColor.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (cel != null && cel.strokes.isNotEmpty()) {
            val scaleX = thumbW.toFloat() / docW.coerceAtLeast(1)
            val scaleY = thumbH.toFloat() / docH.coerceAtLeast(1)
            // Keep miniature strokes legible (min ~2.2px in thumbnail space)
            val minDocSize = 2.4f / scaleX.coerceAtLeast(0.01f)
            val thumbCel = cel.copy(
                strokes = cel.strokes.map { s ->
                    if (s.toolType == com.example.frameforge.model.ToolType.FILL) s
                    else s.copy(size = s.size.coerceAtLeast(minDocSize))
                }
            )
            canvas.scale(scaleX, scaleY)
            DrawingEngine.renderIsolatedLayer(
                canvas = canvas,
                width = docW,
                height = docH,
                layer = layer.copy(opacity = 1f, blendMode = BlendModeType.NORMAL),
                cel = thumbCel,
                frameIndex = frameIndex
            )
        }
        val img = bmp.asImageBitmap()
        cache[layer.id] = digest to img
        return img
    }
}

/**
 * Concept Board #4 Collapsible Right Layers, PDF Reference & Canvas Ergonomics Drawer.
 */
@Composable
fun PaintingLayersAndRefDrawer(
    project: AnimationProject,
    currentFrame: Int,
    activeLayerId: String,
    activeTab: PaintingDrawerTab,
    onSelectTab: (PaintingDrawerTab) -> Unit,
    onClose: () -> Unit,
    // Layer callbacks
    onSelectLayer: (String) -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onMergeLayerDown: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onClearCel: () -> Unit,
    onMoveLayer: (from: Int, to: Int) -> Unit,
    onToggleLayerVisibility: (String) -> Unit,
    onToggleLayerLock: (String) -> Unit,
    onToggleLayerAlphaLock: (String) -> Unit,
    onToggleLayerOnionPin: (String) -> Unit,
    onSetLayerOpacity: (String, Float) -> Unit,
    onSetLayerBlendMode: (String, BlendModeType) -> Unit,
    // PDF & Reference callbacks
    hasRealPdf: Boolean,
    pdfCurrentPage: Int,
    onPdfPageChange: (Int) -> Unit,
    onImportPdf: () -> Unit,
    onLoadSamplePdf: () -> Unit,
    onTogglePdfTrack: () -> Unit,
    onSetPdfOpacity: (Float) -> Unit,
    onTogglePaintDirectlyOnPdf: () -> Unit,
    hasStagedPhoto: Boolean,
    photoOpacity: Float,
    photoFlipH: Boolean,
    photoFlipV: Boolean,
    onImportPhotoRef: () -> Unit,
    onClearPhotoRef: () -> Unit,
    onPhotoOpacityChange: (Float) -> Unit,
    onTogglePhotoFlipH: () -> Unit,
    onTogglePhotoFlipV: () -> Unit,
    onImportVideoUnderlay: () -> Unit,
    // Canvas & Stylus callbacks
    paperPreset: CanvasPaperPreset,
    onSelectPaperPreset: (CanvasPaperPreset) -> Unit,
    isGridEnabled: Boolean,
    gridType: GridType,
    onSelectGrid: (Boolean, GridType) -> Unit,
    isGuideEnabled: Boolean,
    guideType: GuideType,
    onSelectGuide: (Boolean, GuideType) -> Unit,
    isShapeRecogEnabled: Boolean,
    onToggleShapeRecog: (Boolean) -> Unit,
    isMeasureEnabled: Boolean,
    onToggleMeasure: (Boolean) -> Unit,
    isCanvasLocked: Boolean,
    onToggleCanvasLock: () -> Unit,
    palmRejectionMode: PalmRejectionMode,
    onSetPalmRejection: (PalmRejectionMode) -> Unit,
    fingerTouchMode: FingerTouchMode,
    onSetFingerTouchMode: (FingerTouchMode) -> Unit,
    penButtonAction: PenButtonAction,
    onSetPenButtonAction: (PenButtonAction) -> Unit,
    pressureCurve: PressureCurve,
    onSetPressureCurve: (PressureCurve) -> Unit,
    snapRightAngles: Boolean,
    onToggleSnapRightAngles: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(304.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(18.dp)),
        color = StudioTheme.PanelSurface.copy(alpha = 0.94f),
        tonalElevation = 16.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drawer Header + Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioTheme.ObsidianBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    PaintingDrawerTab.entries.forEach { tab ->
                        val sel = tab == activeTab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) StudioTheme.PanelElevated else Color.Transparent)
                                .clickable { onSelectTab(tab) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                color = if (sel) StudioTheme.CoralAccent else StudioTheme.TextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close Drawer", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }

            StudioHairlineHorizontal()

            when (activeTab) {
                PaintingDrawerTab.LAYERS -> LayersTabContent(
                    project = project,
                    currentFrame = currentFrame,
                    activeLayerId = activeLayerId,
                    onSelectLayer = onSelectLayer,
                    onAddLayer = onAddLayer,
                    onDuplicateLayer = onDuplicateLayer,
                    onMergeLayerDown = onMergeLayerDown,
                    onDeleteLayer = onDeleteLayer,
                    onClearCel = onClearCel,
                    onMoveLayer = onMoveLayer,
                    onToggleLayerVisibility = onToggleLayerVisibility,
                    onToggleLayerLock = onToggleLayerLock,
                    onToggleLayerAlphaLock = onToggleLayerAlphaLock,
                    onToggleLayerOnionPin = onToggleLayerOnionPin,
                    onSetLayerOpacity = onSetLayerOpacity,
                    onSetLayerBlendMode = onSetLayerBlendMode
                )

                PaintingDrawerTab.REFERENCE -> ReferenceAndPdfTabContent(
                    project = project,
                    hasRealPdf = hasRealPdf,
                    pdfCurrentPage = pdfCurrentPage,
                    onPdfPageChange = onPdfPageChange,
                    onImportPdf = onImportPdf,
                    onLoadSamplePdf = onLoadSamplePdf,
                    onTogglePdfTrack = onTogglePdfTrack,
                    onSetPdfOpacity = onSetPdfOpacity,
                    onTogglePaintDirectlyOnPdf = onTogglePaintDirectlyOnPdf,
                    hasStagedPhoto = hasStagedPhoto,
                    photoOpacity = photoOpacity,
                    photoFlipH = photoFlipH,
                    photoFlipV = photoFlipV,
                    onImportPhotoRef = onImportPhotoRef,
                    onClearPhotoRef = onClearPhotoRef,
                    onPhotoOpacityChange = onPhotoOpacityChange,
                    onTogglePhotoFlipH = onTogglePhotoFlipH,
                    onTogglePhotoFlipV = onTogglePhotoFlipV,
                    onImportVideoUnderlay = onImportVideoUnderlay
                )

                PaintingDrawerTab.CANVAS -> CanvasAndStylusTabContent(
                    paperPreset = paperPreset,
                    onSelectPaperPreset = onSelectPaperPreset,
                    isGridEnabled = isGridEnabled,
                    gridType = gridType,
                    onSelectGrid = onSelectGrid,
                    isGuideEnabled = isGuideEnabled,
                    guideType = guideType,
                    onSelectGuide = onSelectGuide,
                    isShapeRecogEnabled = isShapeRecogEnabled,
                    onToggleShapeRecog = onToggleShapeRecog,
                    isMeasureEnabled = isMeasureEnabled,
                    onToggleMeasure = onToggleMeasure,
                    isCanvasLocked = isCanvasLocked,
                    onToggleCanvasLock = onToggleCanvasLock,
                    palmRejectionMode = palmRejectionMode,
                    onSetPalmRejection = onSetPalmRejection,
                    fingerTouchMode = fingerTouchMode,
                    onSetFingerTouchMode = onSetFingerTouchMode,
                    penButtonAction = penButtonAction,
                    onSetPenButtonAction = onSetPenButtonAction,
                    pressureCurve = pressureCurve,
                    onSetPressureCurve = onSetPressureCurve,
                    snapRightAngles = snapRightAngles,
                    onToggleSnapRightAngles = onToggleSnapRightAngles
                )
            }
        }
    }
}

@Composable
private fun LayersTabContent(
    project: AnimationProject,
    currentFrame: Int,
    activeLayerId: String,
    onSelectLayer: (String) -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onMergeLayerDown: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onClearCel: () -> Unit,
    onMoveLayer: (Int, Int) -> Unit,
    onToggleLayerVisibility: (String) -> Unit,
    onToggleLayerLock: (String) -> Unit,
    onToggleLayerAlphaLock: (String) -> Unit,
    onToggleLayerOnionPin: (String) -> Unit,
    onSetLayerOpacity: (String, Float) -> Unit,
    onSetLayerBlendMode: (String, BlendModeType) -> Unit
) {
    val thumbCache = remember { LayerThumbnailCache() }
    val activeLayer = project.layers.find { it.id == activeLayerId }
    val celsByLayer = remember(project.cels, currentFrame) {
        project.cels.filter { it.frameIndex == currentFrame }.associateBy { it.layerId }
    }
    // Display highest layer on top visually
    val reversedLayers = remember(project.layers) { project.layers.reversed() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DrawerActionChip("+ Layer", Icons.Default.Add, StudioTheme.CoralAccent, onAddLayer, Modifier.weight(1f))
            DrawerActionChip("Clear Cel", Icons.Default.Layers, StudioTheme.TextSecondary, onClearCel, Modifier.weight(1f))
        }

        // Selected Layer Opacity + Blend Mode Controls
        if (activeLayer != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioTheme.ObsidianBg)
                    .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activeLayer.name,
                        color = StudioTheme.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // Cycle Blend Mode Pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioTheme.VideoIndigo.copy(alpha = 0.2f))
                            .border(1.dp, StudioTheme.VideoIndigo.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .clickable {
                                val modes = BlendModeType.entries
                                val next = modes[(activeLayer.blendMode.ordinal + 1) % modes.size]
                                onSetLayerBlendMode(activeLayer.id, next)
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(activeLayer.blendMode.label, color = StudioTheme.TextPrimary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Opacity", color = StudioTheme.TextMuted, fontSize = 9.5.sp)
                    Slider(
                        value = activeLayer.opacity,
                        onValueChange = { onSetLayerOpacity(activeLayer.id, it) },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = StudioTheme.CoralAccent,
                            inactiveTrackColor = StudioTheme.FieldSurface
                        ),
                        modifier = Modifier.weight(1f).height(22.dp)
                    )
                    Text("${(activeLayer.opacity * 100).roundToInt()}%", color = StudioTheme.TextPrimary, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallToggleBadge(
                        label = "Alpha Lock",
                        active = activeLayer.isAlphaLocked,
                        accent = StudioTheme.AudioCyan,
                        onClick = { onToggleLayerAlphaLock(activeLayer.id) },
                        modifier = Modifier.weight(1f)
                    )
                    SmallToggleBadge(
                        label = "Onion Pin",
                        active = activeLayer.onionSkinPinned,
                        accent = StudioTheme.AudioEmerald,
                        onClick = { onToggleLayerOnionPin(activeLayer.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Layer Stack
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(reversedLayers, key = { _, l -> l.id }) { revIdx, layer ->
                val actualIdx = project.layers.size - 1 - revIdx
                val isSelected = layer.id == activeLayerId
                val cel = celsByLayer[layer.id]
                val thumb = thumbCache.get(layer, cel, project.canvasWidth, project.canvasHeight, currentFrame)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) StudioTheme.PanelElevated else StudioTheme.ObsidianBg.copy(alpha = 0.7f))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) StudioTheme.CoralAccent else StudioTheme.Hairline,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectLayer(layer.id) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Light-contrast Checkerboard + Live Raster Thumbnail
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 30.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFCBD5E1))
                            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(6.dp))
                    ) {
                        CheckerboardSwatchCanvas(modifier = Modifier.matchParentSize().let { it }, cellSize = 5.dp)
                        // Subtle light wash so both dark ink & bright colors read cleanly on layer thumb
                        Box(modifier = Modifier.matchParentSize().background(Color.White.copy(alpha = 0.25f)))
                        if (thumb != null) {
                            Image(
                                bitmap = thumb,
                                contentDescription = layer.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = layer.name,
                            color = if (layer.isVisible) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("${(layer.opacity * 100).roundToInt()}%")
                                if (layer.blendMode != BlendModeType.NORMAL) append(" · ${layer.blendMode.label}")
                                if (layer.isAlphaLocked) append(" · αLock")
                            },
                            color = StudioTheme.TextMuted,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Up / Down / Lock / Eye
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.KeyboardArrowUp,
                            contentDescription = "Move Up",
                            tint = if (actualIdx < project.layers.lastIndex) StudioTheme.TextSecondary else StudioTheme.Hairline,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(enabled = actualIdx < project.layers.lastIndex) {
                                    onMoveLayer(actualIdx, actualIdx + 1)
                                }
                        )
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "Move Down",
                            tint = if (actualIdx > 0) StudioTheme.TextSecondary else StudioTheme.Hairline,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(enabled = actualIdx > 0) {
                                    onMoveLayer(actualIdx, actualIdx - 1)
                                }
                        )
                    }
                    IconButton(onClick = { onToggleLayerLock(layer.id) }, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = "Lock",
                            tint = if (layer.isLocked) StudioTheme.WarnAmber else StudioTheme.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    IconButton(onClick = { onToggleLayerVisibility(layer.id) }, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Visibility",
                            tint = if (layer.isVisible) StudioTheme.TextPrimary else StudioTheme.TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Bottom Layer Ops for Active Layer
        if (activeLayer != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DrawerActionChip("Dup", Icons.Default.ContentCopy, StudioTheme.TextSecondary, { onDuplicateLayer(activeLayer.id) }, Modifier.weight(1f))
                DrawerActionChip("Merge", Icons.AutoMirrored.Filled.MergeType, StudioTheme.VideoIndigo, { onMergeLayerDown(activeLayer.id) }, Modifier.weight(1f))
                DrawerActionChip("Del", Icons.Default.Delete, StudioTheme.ErrorRed, { onDeleteLayer(activeLayer.id) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReferenceAndPdfTabContent(
    project: AnimationProject,
    hasRealPdf: Boolean,
    pdfCurrentPage: Int,
    onPdfPageChange: (Int) -> Unit,
    onImportPdf: () -> Unit,
    onLoadSamplePdf: () -> Unit,
    onTogglePdfTrack: () -> Unit,
    onSetPdfOpacity: (Float) -> Unit,
    onTogglePaintDirectlyOnPdf: () -> Unit,
    hasStagedPhoto: Boolean,
    photoOpacity: Float,
    photoFlipH: Boolean,
    photoFlipV: Boolean,
    onImportPhotoRef: () -> Unit,
    onClearPhotoRef: () -> Unit,
    onPhotoOpacityChange: (Float) -> Unit,
    onTogglePhotoFlipH: () -> Unit,
    onTogglePhotoFlipV: () -> Unit,
    onImportVideoUnderlay: () -> Unit
) {
    val pdfTrack = project.pdfTrack
    val totalPages = pdfTrack.totalDocumentPages.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. PDF Study / Diagram Reference
        SectionBox("PDF Study & Diagram Reference", Icons.Default.PictureAsPdf, StudioTheme.WarnAmber) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onImportPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.CoralAccent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import PDF", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onLoadSamplePdf,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.FieldSurface),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Sample", color = StudioTheme.TextPrimary, fontSize = 10.5.sp)
                }
            }

            if (hasRealPdf || pdfTrack.pageIndices.isNotEmpty()) {
                Text(
                    text = pdfTrack.documentTitle.ifBlank { "PDF Track" },
                    color = StudioTheme.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onPdfPageChange((pdfCurrentPage - 1).coerceAtLeast(1)) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Prev Page", tint = StudioTheme.TextPrimary)
                    }
                    Text(
                        text = "Page $pdfCurrentPage / $totalPages",
                        color = StudioTheme.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    IconButton(onClick = { onPdfPageChange((pdfCurrentPage + 1).coerceAtMost(totalPages)) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Next Page", tint = StudioTheme.TextPrimary)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show PDF on Stage", color = StudioTheme.TextSecondary, fontSize = 10.5.sp)
                    Switch(
                        checked = pdfTrack.isEnabled,
                        onCheckedChange = { onTogglePdfTrack() },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = StudioTheme.CoralAccent)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Opacity", color = StudioTheme.TextMuted, fontSize = 9.5.sp)
                    Slider(
                        value = pdfTrack.opacity,
                        onValueChange = onSetPdfOpacity,
                        valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f).height(22.dp)
                    )
                    Text("${(pdfTrack.opacity * 100).roundToInt()}%", color = StudioTheme.TextPrimary, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
                }
                SmallToggleBadge(
                    label = if (pdfTrack.isUnderlay) "Underlay (Draw Above PDF)" else "Overlay (Above Strokes)",
                    active = pdfTrack.isUnderlay,
                    accent = StudioTheme.AudioCyan,
                    onClick = onTogglePaintDirectlyOnPdf,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. Photo Reference Tracer
        SectionBox("Photo Trace Reference", Icons.Default.PhotoLibrary, StudioTheme.AudioCyan) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onImportPhotoRef,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.FieldSurface),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (hasStagedPhoto) "Replace Photo" else "Pick Photo", color = StudioTheme.TextPrimary, fontSize = 10.5.sp)
                }
                if (hasStagedPhoto) {
                    Button(
                        onClick = onClearPhotoRef,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.ErrorRed.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Clear", color = StudioTheme.ErrorRed, fontSize = 10.5.sp)
                    }
                }
            }
            if (hasStagedPhoto) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Opacity", color = StudioTheme.TextMuted, fontSize = 9.5.sp)
                    Slider(
                        value = photoOpacity,
                        onValueChange = onPhotoOpacityChange,
                        valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f).height(22.dp)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallToggleBadge("Flip H", photoFlipH, StudioTheme.AudioCyan, onTogglePhotoFlipH, Modifier.weight(1f))
                    SmallToggleBadge("Flip V", photoFlipV, StudioTheme.AudioCyan, onTogglePhotoFlipV, Modifier.weight(1f))
                }
            }
        }

        // 3. Video Rotoscoping Underlay
        SectionBox("Video Rotoscope Underlay", Icons.Default.MovieCreation, StudioTheme.VideoIndigo) {
            Button(
                onClick = onImportVideoUnderlay,
                colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.VideoIndigo),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Import Underlay MP4", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
            if (project.videoTrack.clips.any { it.isCustomVideo }) {
                Text(
                    text = "Active Underlay: ${project.videoTrack.clips.firstOrNull()?.title ?: "Video"}",
                    color = StudioTheme.AudioEmerald,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun CanvasAndStylusTabContent(
    paperPreset: CanvasPaperPreset,
    onSelectPaperPreset: (CanvasPaperPreset) -> Unit,
    isGridEnabled: Boolean,
    gridType: GridType,
    onSelectGrid: (Boolean, GridType) -> Unit,
    isGuideEnabled: Boolean,
    guideType: GuideType,
    onSelectGuide: (Boolean, GuideType) -> Unit,
    isShapeRecogEnabled: Boolean,
    onToggleShapeRecog: (Boolean) -> Unit,
    isMeasureEnabled: Boolean,
    onToggleMeasure: (Boolean) -> Unit,
    isCanvasLocked: Boolean,
    onToggleCanvasLock: () -> Unit,
    palmRejectionMode: PalmRejectionMode,
    onSetPalmRejection: (PalmRejectionMode) -> Unit,
    fingerTouchMode: FingerTouchMode,
    onSetFingerTouchMode: (FingerTouchMode) -> Unit,
    penButtonAction: PenButtonAction,
    onSetPenButtonAction: (PenButtonAction) -> Unit,
    pressureCurve: PressureCurve,
    onSetPressureCurve: (PressureCurve) -> Unit,
    snapRightAngles: Boolean,
    onToggleSnapRightAngles: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Paper Surface", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CanvasPaperPreset.entries.forEach { preset ->
                SmallToggleBadge(preset.label, paperPreset == preset, StudioTheme.CoralAccent, { onSelectPaperPreset(preset) })
            }
        }

        Text("Precision Grid", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GridType.entries.forEach { g ->
                val active = (g == GridType.NO_GRID && !isGridEnabled) || (isGridEnabled && gridType == g)
                SmallToggleBadge(g.label, active, StudioTheme.AudioCyan, {
                    onSelectGrid(g != GridType.NO_GRID, g)
                })
            }
        }

        Text("Drawing Guide", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallToggleBadge("Off", !isGuideEnabled, StudioTheme.TextSecondary, { onSelectGuide(false, guideType) })
            GuideType.entries.forEach { g ->
                SmallToggleBadge(g.label, isGuideEnabled && guideType == g, StudioTheme.WarnAmber, {
                    onSelectGuide(true, g)
                })
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallToggleBadge("Shape Snap", isShapeRecogEnabled, StudioTheme.CoralAccent, { onToggleShapeRecog(!isShapeRecogEnabled) }, Modifier.weight(1f))
            SmallToggleBadge("Measure", isMeasureEnabled, StudioTheme.AudioCyan, { onToggleMeasure(!isMeasureEnabled) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallToggleBadge(if (isCanvasLocked) "View Locked" else "View Free", isCanvasLocked, StudioTheme.WarnAmber, onToggleCanvasLock, Modifier.weight(1f))
            SmallToggleBadge("90° Rot Snap", snapRightAngles, StudioTheme.AudioEmerald, { onToggleSnapRightAngles(!snapRightAngles) }, Modifier.weight(1f))
        }

        StudioHairlineHorizontal()

        Text("Palm Rejection", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PalmRejectionMode.entries.forEach { mode ->
                SmallToggleBadge(mode.label, palmRejectionMode == mode, StudioTheme.CoralAccent, { onSetPalmRejection(mode) }, Modifier.fillMaxWidth())
            }
        }

        Text("Single Finger Touch", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FingerTouchMode.entries.forEach { m ->
                SmallToggleBadge(m.label, fingerTouchMode == m, StudioTheme.VideoIndigo, { onSetFingerTouchMode(m) }, Modifier.weight(1f))
            }
        }

        Text("Stylus Barrel Button", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PenButtonAction.entries.forEach { a ->
                SmallToggleBadge(a.label, penButtonAction == a, StudioTheme.AudioCyan, { onSetPenButtonAction(a) }, Modifier.weight(1f))
            }
        }

        Text("Pressure Curve", color = StudioTheme.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PressureCurve.entries.forEach { c ->
                SmallToggleBadge(c.name, pressureCurve == c, StudioTheme.CoralAccent, { onSetPressureCurve(c) })
            }
        }
    }
}

@Composable
private fun SectionBox(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioTheme.ObsidianBg)
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Text(title, color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun DrawerActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(StudioTheme.FieldSurface)
            .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(13.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, color = StudioTheme.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SmallToggleBadge(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.2f) else StudioTheme.FieldSurface)
            .border(
                width = 1.dp,
                color = if (active) accent else StudioTheme.Hairline,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
            fontSize = 9.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
