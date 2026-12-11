package com.example.frameforge.ui.painting

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.PorterDuff
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.OnionSkinConfig
import com.example.frameforge.model.PlaybackMode
import com.example.frameforge.ui.settings.studioNavigationBarPadding
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.roundToInt

private class CelFrameThumbnailCache {
    private val cache = HashMap<Int, Pair<Int, ImageBitmap>>()

    fun get(project: AnimationProject, frameIndex: Int): ImageBitmap? {
        val frameCels = project.cels.filter { it.frameIndex == frameIndex }
        val digest = frameCels.hashCode() * 31 + project.layers.hashCode()
        cache[frameIndex]?.let { (saved, img) ->
            if (saved == digest) return img
        }
        val w = 76
        val h = ((76f * project.canvasHeight) / project.canvasWidth.coerceAtLeast(1)).roundToInt().coerceIn(38, 60)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paperColor = project.resolvedNullableBackgroundColorInt()
        if (paperColor != null) {
            canvas.drawColor(paperColor)
        } else {
            canvas.drawColor(AndroidColor.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }
        if (frameCels.any { it.strokes.isNotEmpty() }) {
            val scaleX = w.toFloat() / project.canvasWidth.coerceAtLeast(1)
            val scaleY = h.toFloat() / project.canvasHeight.coerceAtLeast(1)
            val minDocSize = 2.4f / scaleX.coerceAtLeast(0.01f)
            canvas.scale(scaleX, scaleY)
            for (layer in project.layers) {
                if (!layer.isVisible) continue
                val cel = frameCels.find { it.layerId == layer.id } ?: continue
                val thumbCel = cel.copy(
                    strokes = cel.strokes.map { s ->
                        if (s.toolType == com.example.frameforge.model.ToolType.FILL) s
                        else s.copy(size = s.size.coerceAtLeast(minDocSize))
                    }
                )
                DrawingEngine.renderIsolatedLayer(
                    canvas = canvas,
                    width = project.canvasWidth,
                    height = project.canvasHeight,
                    layer = layer,
                    cel = thumbCel,
                    frameIndex = frameIndex
                )
            }
        }
        val img = bmp.asImageBitmap()
        cache[frameIndex] = digest to img
        return img
    }
}

/**
 * Slim Foldable Flipbook & Cel Timeline Bar for UI-3 (`navigationBarsPadding()` + `systemGestureExclusion()`).
 * Folded mode keeps ~94% of screen height free for pure illustration; expanded mode shows live F1..Fn thumbnails.
 */
@Composable
fun PaintingTimelineBar(
    project: AnimationProject,
    currentFrame: Int,
    isPlaying: Boolean,
    playbackMode: PlaybackMode,
    onionSkinConfig: OnionSkinConfig,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectFrame: (Int) -> Unit,
    onStepFrame: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onSetFps: (Int) -> Unit,
    onToggleOnionSkin: () -> Unit,
    onCycleOnionRange: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onCycleHoldDuration: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbCache = remember { CelFrameThumbnailCache() }
    val listState = rememberLazyListState()

    LaunchedEffect(currentFrame, isExpanded) {
        if (isExpanded && currentFrame in 0 until project.totalFrames) {
            listState.animateScrollToItem(currentFrame)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .studioNavigationBarPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (!isExpanded) {
            // Compact Folded Flipbook Pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioTheme.PanelSurface.copy(alpha = 0.90f),
                tonalElevation = 12.dp,
                modifier = Modifier
                    .systemGestureExclusion()
                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { onStepFrame(-1) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Prev Frame", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(StudioTheme.CoralAccent)
                            .clickable { onTogglePlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = { onStepFrame(1) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next Frame", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = "F${currentFrame + 1}/${project.totalFrames}",
                        color = StudioTheme.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioTheme.FieldSurface)
                            .clickable { onAddFrame() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Cel", tint = StudioTheme.CoralAccent, modifier = Modifier.size(13.dp))
                        Text("Cel", color = StudioTheme.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = onToggleExpanded, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.ExpandLess, contentDescription = "Expand Timeline", tint = StudioTheme.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        } else {
            // Expanded Slim Flipbook Cel Strip (~98dp height)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .systemGestureExclusion()
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(18.dp)),
                color = StudioTheme.PanelSurface.copy(alpha = 0.92f),
                tonalElevation = 14.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Slim Top Transport & Cel Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(onClick = { onStepFrame(-1) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(StudioTheme.CoralAccent)
                                    .clickable { onTogglePlay() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = { onStepFrame(1) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = "F${currentFrame + 1}/${project.totalFrames}",
                                color = StudioTheme.TextPrimary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            MiniTimelinePill(
                                label = playbackMode.name.lowercase().replaceFirstChar { it.uppercase() },
                                active = true,
                                accent = StudioTheme.VideoIndigo,
                                onClick = onCyclePlaybackMode
                            )
                            MiniTimelinePill(
                                label = "${project.fps}fps",
                                active = false,
                                accent = StudioTheme.TextSecondary,
                                onClick = {
                                    val nextFps = when (project.fps) {
                                        12 -> 24
                                        24 -> 30
                                        else -> 12
                                    }
                                    onSetFps(nextFps)
                                }
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MiniTimelinePill(
                                label = if (onionSkinConfig.enabled) "Onion -${onionSkinConfig.prevFramesCount}/+${onionSkinConfig.nextFramesCount}" else "Onion Off",
                                active = onionSkinConfig.enabled,
                                accent = StudioTheme.AudioCyan,
                                onClick = onToggleOnionSkin
                            )
                            if (onionSkinConfig.enabled) {
                                MiniTimelinePill(
                                    label = "±Range",
                                    active = false,
                                    accent = StudioTheme.AudioCyan,
                                    onClick = onCycleOnionRange
                                )
                            }
                            MiniTimelinePill("+ Cel", true, StudioTheme.CoralAccent, onAddFrame)
                            MiniTimelinePill("Dup", false, StudioTheme.TextPrimary, onDuplicateFrame)
                            val hold = project.cels.find { it.frameIndex == currentFrame }?.holdDuration ?: 1
                            MiniTimelinePill("Hold x$hold", hold > 1, StudioTheme.AudioEmerald, onCycleHoldDuration)
                            IconButton(onClick = onDeleteFrame, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Frame", tint = StudioTheme.ErrorRed, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = onToggleExpanded, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.ExpandMore, contentDescription = "Fold Timeline", tint = StudioTheme.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // Horizontal Flipbook Cel Thumbnail Strip
                    LazyRow(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(project.totalFrames) { frameIdx ->
                            val isSelected = frameIdx == currentFrame
                            val hasContent = project.cels.any { it.frameIndex == frameIdx && it.strokes.isNotEmpty() }
                            val hold = project.cels.find { it.frameIndex == frameIdx }?.holdDuration ?: 1
                            val thumb = thumbCache.get(project, frameIdx)

                            Box(
                                modifier = Modifier
                                    .size(width = (68 + (hold - 1) * 12).coerceAtMost(112).dp, height = 46.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) StudioTheme.PanelElevated else StudioTheme.ObsidianBg)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) StudioTheme.CoralAccent else if (hasContent) StudioTheme.HairlineBright else StudioTheme.Hairline,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onSelectFrame(frameIdx) }
                            ) {
                                if (thumb != null && hasContent) {
                                    Image(
                                        bitmap = thumb,
                                        contentDescription = "Frame ${frameIdx + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(2.dp)
                                    )
                                }
                                Text(
                                    text = "${frameIdx + 1}",
                                    color = if (isSelected) StudioTheme.CoralAccent else StudioTheme.TextMuted,
                                    fontSize = 8.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                                if (hold > 1) {
                                    Text(
                                        text = "x$hold",
                                        color = StudioTheme.AudioEmerald,
                                        fontSize = 8.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniTimelinePill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent.copy(alpha = 0.2f) else StudioTheme.FieldSurface)
            .border(1.dp, if (active) accent else StudioTheme.Hairline, RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (active) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
