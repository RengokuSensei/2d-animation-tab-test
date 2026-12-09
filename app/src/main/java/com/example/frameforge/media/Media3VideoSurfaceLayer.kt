package com.example.frameforge.media

import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.VideoRotoscopingTrack
import kotlin.math.min
import kotlin.math.roundToInt

data class VideoStageSurfaceParams(
    val activeClip: A2VideoClip,
    val track: VideoRotoscopingTrack,
    val docWidth: Int,
    val docHeight: Int,
    val containerWidthPx: Float,
    val containerHeightPx: Float,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val rotationAngle: Float,
    val isUnderlay: Boolean
)

/**
 * Pure aspect-fit sizing math shared by Media3 preview and export compositing.
 * Fits [srcWidth]x[srcHeight] inside [boundsWidth]x[boundsHeight] without distortion.
 */
fun computeFittedSize(
    srcWidth: Int,
    srcHeight: Int,
    boundsWidth: Int,
    boundsHeight: Int
): Pair<Int, Int> {
    val safeSrcW = srcWidth.coerceAtLeast(1)
    val safeSrcH = srcHeight.coerceAtLeast(1)
    val safeBoundsW = boundsWidth.coerceAtLeast(1)
    val safeBoundsH = boundsHeight.coerceAtLeast(1)
    val fitScale = min(safeBoundsW.toFloat() / safeSrcW, safeBoundsH.toFloat() / safeSrcH)
    val fitW = (safeSrcW * fitScale).roundToInt().coerceIn(1, safeBoundsW)
    val fitH = (safeSrcH * fitScale).roundToInt().coerceIn(1, safeBoundsH)
    return fitW to fitH
}

/**
 * Renders the hardware-accelerated Media3 [TextureView] video surface cleanly aligned with
 * [com.example.frameforge.ui.StudioCanvas]'s zoom/pan/rotation matrix.
 * Sizes the [TextureView] directly to the fitted aspect-ratio box inside [docWidth]x[docHeight]
 * (eliminating matrix stretch/bleed) and displays the retained last-valid frame only when the
 * live GPU surface is awaiting first render.
 */
@Composable
fun Media3VideoSurfaceLayer(
    renderer: ExoPlayerVideoRenderer,
    params: VideoStageSurfaceParams
) {
    val lastValidBitmap by renderer.lastValidBitmap.collectAsState()
    val renderedFirstFrame by renderer.renderedCurrentClipFirstFrame.collectAsState()
    val videoSize by renderer.activeVideoSize.collectAsState()

    val docW = params.docWidth.coerceAtLeast(1)
    val docH = params.docHeight.coerceAtLeast(1)
    val track = params.track
    val clip = params.activeClip
    val isUnderlay = params.isUnderlay
    val videoAlpha = track.opacity.coerceIn(0.05f, 1f)

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = params.offsetX
                translationY = params.offsetY
                scaleX = params.scale
                scaleY = params.scale
                rotationZ = params.rotationAngle
                transformOrigin = TransformOrigin.Center
            },
        content = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                val targetLeft: Int
                val targetTop: Int
                val targetW: Int
                val targetH: Int
                if (isUnderlay) {
                    targetLeft = 0
                    targetTop = 0
                    targetW = docW
                    targetH = docH
                } else {
                    val pipW = track.pipTransform.width.coerceIn(120f, docW.toFloat())
                    val pipH = track.pipTransform.height.coerceIn(80f, docH.toFloat())
                    val pipX = track.pipTransform.x.coerceIn(0f, (docW - pipW).coerceAtLeast(0f))
                    val pipY = track.pipTransform.y.coerceIn(0f, (docH - pipH).coerceAtLeast(0f))
                    targetLeft = pipX.roundToInt()
                    targetTop = pipY.roundToInt()
                    targetW = pipW.roundToInt().coerceAtLeast(1)
                    targetH = pipH.roundToInt().coerceAtLeast(1)
                }

                val backupBmp = lastValidBitmap?.takeIf { !it.isRecycled }
                val knownW = (videoSize?.first ?: backupBmp?.width ?: targetW).coerceAtLeast(1)
                val knownH = (videoSize?.second ?: backupBmp?.height ?: targetH).coerceAtLeast(1)
                val (fitW, fitH) = computeFittedSize(knownW, knownH, targetW, targetH)

                val showLiveSurface = renderedFirstFrame && videoSize != null

                Layout(
                    content = {
                        val shape = if (isUnderlay) RoundedCornerShape(0.dp) else RoundedCornerShape(14.dp)
                        val borderColor = Color(clip.colorHex)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(shape)
                                .background(
                                    if (isUnderlay) Color.Black.copy(alpha = videoAlpha)
                                    else Color(210 shl 24 or 0x0F172A)
                                )
                                .then(
                                    if (!isUnderlay) Modifier.border(2.5.dp, borderColor, shape)
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            // Centered aspect-locked viewport containing EITHER fallback snapshot OR live GPU TextureView
                            Layout(
                                content = {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (!showLiveSurface && backupBmp != null) {
                                            Image(
                                                bitmap = backupBmp.asImageBitmap(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                alpha = videoAlpha,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }

                                        AndroidView(
                                            factory = { ctx ->
                                                TextureView(ctx).apply {
                                                    isOpaque = false
                                                    renderer.attachTextureView(this)
                                                }
                                            },
                                            update = { tv ->
                                                renderer.attachTextureView(tv)
                                            },
                                            onRelease = { tv ->
                                                renderer.detachTextureView(tv)
                                            },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    alpha = if (showLiveSurface) videoAlpha else 0f
                                                }
                                        )
                                    }
                                },
                                measurePolicy = { measurables, _ ->
                                    val p = measurables.first().measure(Constraints.fixed(fitW, fitH))
                                    layout(targetW, targetH) {
                                        p.place((targetW - fitW) / 2, (targetH - fitH) / 2)
                                    }
                                }
                            )

                            if (!isUnderlay) {
                                Text(
                                    text = "${clip.title} [${clip.speed}x]",
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .background(Color(0x99000000), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    },
                    measurePolicy = { measurables, _ ->
                        val placeable = measurables.first().measure(Constraints.fixed(targetW, targetH))
                        layout(docW, docH) {
                            placeable.place(targetLeft, targetTop)
                        }
                    }
                )
            }
        },
        measurePolicy = { measurables, constraints ->
            val placeable = measurables.first().measure(Constraints.fixed(docW, docH))
            val cw = params.containerWidthPx.roundToInt().coerceAtLeast(constraints.minWidth)
            val ch = params.containerHeightPx.roundToInt().coerceAtLeast(constraints.minHeight)
            val x = (cw - docW) / 2
            val y = (ch - docH) / 2
            layout(cw, ch) {
                placeable.place(x, y)
            }
        }
    )
}
