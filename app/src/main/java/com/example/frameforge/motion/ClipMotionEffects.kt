package com.example.frameforge.motion

import android.graphics.Bitmap
import android.opengl.Matrix as GlMatrix
import androidx.annotation.OptIn
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.GlMatrixTransformation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.StaticOverlaySettings
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleVisualClip
import kotlin.math.abs

/**
 * Hardware Media3 [GlMatrixTransformation] driving time-varying position, scale, flip, and
 * aspect-corrected rotation for Video Editor clips (`V1` / `V2..Vn`) in exact parity with
 * [VideoPreviewStage].
 */
@OptIn(UnstableApi::class)
class ClipTransformGlEffect(
    private val clip: NleVisualClip,
    private val outWidth: Int,
    private val outHeight: Int,
    private val flipOnly: Boolean = false
) : GlMatrixTransformation {

    private val safeAspect: Float =
        (outWidth.toFloat() / outHeight.coerceAtLeast(1).toFloat()).coerceIn(0.1f, 10f)
    private val matrix4x4 = FloatArray(16)

    override fun getGlMatrixArray(presentationTimeUs: Long): FloatArray {
        val tr = MotionKeyframeEngine.evaluateTransformAt(clip, presentationTimeUs / 1_000L)
        GlMatrix.setIdentityM(matrix4x4, 0)
        if (flipOnly) {
            val sx = if (tr.flipH) -1f else 1f
            val sy = if (tr.flipV) -1f else 1f
            GlMatrix.scaleM(matrix4x4, 0, sx, sy, 1f)
            return matrix4x4
        }
        // Applied to vertex right-to-left: Scale -> PixelAspect -> Rotate(-deg) -> InvAspect -> Translate
        GlMatrix.translateM(matrix4x4, 0, tr.xPct * 2f - 1f, 1f - tr.yPct * 2f, 0f)
        GlMatrix.scaleM(matrix4x4, 0, 1f / safeAspect, 1f, 1f)
        if (abs(tr.rotationDeg) > 0.01f) {
            GlMatrix.rotateM(matrix4x4, 0, -tr.rotationDeg, 0f, 0f, 1f)
        }
        GlMatrix.scaleM(matrix4x4, 0, safeAspect, 1f, 1f)
        val sx = tr.scaleX.coerceIn(0.05f, 6f) * if (tr.flipH) -1f else 1f
        val sy = tr.scaleY.coerceIn(0.05f, 6f) * if (tr.flipV) -1f else 1f
        GlMatrix.scaleM(matrix4x4, 0, sx, sy, 1f)
        return matrix4x4
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        if (clip.transformKeyframes.isNotEmpty()) return false
        val tr = clip.transform
        return if (flipOnly) {
            !tr.flipH && !tr.flipV
        } else {
            abs(tr.xPct - 0.5f) < 1e-4f &&
                abs(tr.yPct - 0.5f) < 1e-4f &&
                abs(tr.scaleX - 1f) < 1e-4f &&
                abs(tr.scaleY - 1f) < 1e-4f &&
                abs(tr.rotationDeg) < 0.01f &&
                !tr.flipH &&
                !tr.flipV
        }
    }
}

/**
 * Hardware Media3 [RgbMatrix] modulating per-frame clip opacity over the black stage background
 * on `V1` (`inputId == 0`) with zero per-frame shader recompilation.
 */
@OptIn(UnstableApi::class)
class ClipOpacityRgbEffect(
    private val clip: NleVisualClip,
    private val trackOpacity: Float
) : RgbMatrix {

    private val rgbMatrix4x4 = FloatArray(16)

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val tr = MotionKeyframeEngine.evaluateTransformAt(clip, presentationTimeUs / 1_000L)
        val a = (tr.opacity * trackOpacity).coerceIn(0f, 1f)
        rgbMatrix4x4.fill(0f)
        rgbMatrix4x4[0] = a
        rgbMatrix4x4[5] = a
        rgbMatrix4x4[10] = a
        rgbMatrix4x4[15] = 1f
        return rgbMatrix4x4
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return clip.transformKeyframes.isEmpty() &&
            (clip.transform.opacity * trackOpacity) >= 0.999f
    }
}

/**
 * GPU-accelerated time-varying [BitmapOverlay] for keyframed Drawing/Image Stickers.
 * Uploads the aspect-fitted sticker texture once and evaluates [OverlaySettings] every frame
 * using [MotionKeyframeEngine.evaluateTransformAt] in exact parity with [VideoPreviewStage].
 */
@OptIn(UnstableApi::class)
class KeyframedStickerBitmapOverlay(
    private val stickerBitmap: Bitmap,
    private val clip: NleVisualClip,
    private val trackOpacity: Float,
    private val baseFitScaleX: Float,
    private val baseFitScaleY: Float
) : BitmapOverlay() {

    private val startUs: Long = clip.timelineStartMs.coerceAtLeast(0L) * 1_000L
    private val endUs: Long = clip.timelineEndMs.coerceAtLeast(clip.timelineStartMs + 50L) * 1_000L
    private val hiddenSettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()

    override fun getBitmap(presentationTimeUs: Long): Bitmap = stickerBitmap

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        if (presentationTimeUs !in startUs until endUs) return hiddenSettings
        val tr = MotionKeyframeEngine.evaluateTransformAt(clip, presentationTimeUs / 1_000L)
        return buildStickerOverlaySettings(tr, trackOpacity, baseFitScaleX, baseFitScaleY)
    }

    companion object {
        fun buildStickerOverlaySettings(
            transform: NleTransform,
            trackOpacity: Float,
            baseFitScaleX: Float,
            baseFitScaleY: Float
        ): StaticOverlaySettings {
            val alpha = (transform.opacity * trackOpacity).coerceIn(0f, 1f)
            val sx = (baseFitScaleX * transform.scaleX).coerceIn(0.02f, 12f)
            val sy = (baseFitScaleY * transform.scaleY).coerceIn(0.02f, 12f)
            return StaticOverlaySettings.Builder()
                .setAlphaScale(alpha)
                .setBackgroundFrameAnchor(transform.xPct * 2f - 1f, 1f - transform.yPct * 2f)
                .setScale(sx, sy)
                .setRotationDegrees(-transform.rotationDeg)
                .build()
        }
    }
}
