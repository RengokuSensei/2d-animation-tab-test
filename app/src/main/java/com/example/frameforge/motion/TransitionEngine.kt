// SPDX-License-Identifier: AGPL-3.0-only
// ForwardedOverlaySettings 6-getter explicit forwarding adapted from klipp BlendOverlay
// commit 329107d3 (https://github.com/Flabbjaxaren/klipp, GPL-3.0-only).
// Cut-point transition timing UX inspired by klipp EdgeTransition.kt (GPL-3.0-only).
package com.example.frameforge.motion

import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleClipTransition
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransitionKind
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Explicit [OverlaySettings] wrapper forwarding all 6 Java interface `default` methods manually.
 * Kotlin interface delegation (`by base`) fails to forward Java `default` methods in
 * Media3's [OverlaySettings], silently resetting scale, anchors, rotation, and alpha.
 *
 * Adapted from `klipp` commit `329107d3` (`BlendOverlay`).
 */
@OptIn(UnstableApi::class)
open class ForwardedOverlaySettings(
    private val base: OverlaySettings,
    private val alphaMultiplier: Float = 1.0f,
    private val anchorOffsetX: Float = 0.0f,
    private val anchorOffsetY: Float = 0.0f,
    private val scaleMultiplierX: Float = 1.0f,
    private val scaleMultiplierY: Float = 1.0f,
    private val rotationOffsetDeg: Float = 0.0f
) : OverlaySettings {
    override fun getAlphaScale(): Float = (base.alphaScale * alphaMultiplier).coerceIn(0f, 1f)

    override fun getBackgroundFrameAnchor(): android.util.Pair<Float, Float> {
        val anchor = base.backgroundFrameAnchor
        return android.util.Pair(anchor.first + anchorOffsetX, anchor.second + anchorOffsetY)
    }

    override fun getOverlayFrameAnchor(): android.util.Pair<Float, Float> = base.overlayFrameAnchor

    override fun getScale(): android.util.Pair<Float, Float> {
        val scale = base.scale
        return android.util.Pair(scale.first * scaleMultiplierX, scale.second * scaleMultiplierY)
    }

    override fun getRotationDegrees(): Float = base.rotationDegrees + rotationOffsetDeg

    override fun getHdrLuminanceMultiplier(): Float = base.hdrLuminanceMultiplier
}

data class TransitionEvaluation(
    val outgoingClip: NleVisualClip,
    val incomingClip: NleVisualClip,
    val transition: NleClipTransition,
    val cutMs: Long,
    val startMs: Long,
    val endMs: Long,
    val progress: Float
)

data class AudioTransitionEvaluation(
    val outgoingClip: NleAudioClip,
    val incomingClip: NleAudioClip,
    val transition: NleClipTransition,
    val cutMs: Long,
    val startMs: Long,
    val endMs: Long,
    val progress: Float
)

object TransitionEngine {

    fun smoothStep01(raw: Float): Float {
        val t = raw.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun computeEffectiveHalfWindowMs(
        outgoingDurationMs: Long,
        incomingDurationMs: Long,
        requestedDurationMs: Long
    ): Long {
        val maxHalfOut = (outgoingDurationMs / 2L).coerceAtLeast(1L)
        val maxHalfIn = (incomingDurationMs / 2L).coerceAtLeast(1L)
        val halfReq = (requestedDurationMs / 2L).coerceAtLeast(1L)
        return minOf(halfReq, maxHalfOut, maxHalfIn).coerceAtLeast(1L)
    }

    fun evaluateTrackCutTransition(
        track: NleVideoTrack,
        timelineMs: Long
    ): TransitionEvaluation? {
        val pairs = NleTimelineEngine.findTouchingCutPairs(track)
        for ((clipA, clipB) in pairs) {
            val tr = clipB.inTransition ?: continue
            if (tr.kind.isAudio || tr.durationMs <= 0L) continue
            val halfDur = computeEffectiveHalfWindowMs(
                outgoingDurationMs = clipA.durationMs,
                incomingDurationMs = clipB.durationMs,
                requestedDurationMs = tr.durationMs
            )
            val cutMs = clipB.timelineStartMs
            val startMs = cutMs - halfDur
            val endMs = cutMs + halfDur
            if (timelineMs in startMs..endMs) {
                val span = (endMs - startMs).coerceAtLeast(1L).toFloat()
                val raw = ((timelineMs - startMs).toFloat() / span).coerceIn(0f, 1f)
                return TransitionEvaluation(
                    outgoingClip = clipA,
                    incomingClip = clipB,
                    transition = tr,
                    cutMs = cutMs,
                    startMs = startMs,
                    endMs = endMs,
                    progress = smoothStep01(raw)
                )
            }
        }
        return null
    }

    fun evaluateAudioTrackCutTransition(
        track: NleAudioTrack,
        timelineMs: Long
    ): AudioTransitionEvaluation? {
        val pairs = NleTimelineEngine.findTouchingAudioCutPairs(track)
        for ((clipA, clipB) in pairs) {
            val tr = clipB.inTransition ?: continue
            if (tr.durationMs <= 0L) continue
            val halfDur = computeEffectiveHalfWindowMs(
                outgoingDurationMs = clipA.durationMs,
                incomingDurationMs = clipB.durationMs,
                requestedDurationMs = tr.durationMs
            )
            val cutMs = clipB.timelineStartMs
            val startMs = cutMs - halfDur
            val endMs = cutMs + halfDur
            if (timelineMs in startMs..endMs) {
                val span = (endMs - startMs).coerceAtLeast(1L).toFloat()
                val raw = ((timelineMs - startMs).toFloat() / span).coerceIn(0f, 1f)
                return AudioTransitionEvaluation(
                    outgoingClip = clipA,
                    incomingClip = clipB,
                    transition = tr,
                    cutMs = cutMs,
                    startMs = startMs,
                    endMs = endMs,
                    progress = raw
                )
            }
        }
        return null
    }

    /**
     * Equal-power sin/cos gain multiplier around a cut boundary for live preview and audio scrubbing.
     */
    fun computeAudioCutGainMultiplier(
        track: NleAudioTrack,
        activeClip: NleAudioClip,
        timelineMs: Long
    ): Float {
        val eval = evaluateAudioTrackCutTransition(track, timelineMs) ?: return 1.0f
        return when (activeClip.id) {
            eval.outgoingClip.id -> {
                val halfSpan = (eval.cutMs - eval.startMs).coerceAtLeast(1L).toFloat()
                val frac = ((timelineMs - eval.startMs).toFloat() / halfSpan).coerceIn(0f, 1f)
                cos(frac * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
            }
            eval.incomingClip.id -> {
                val halfSpan = (eval.endMs - eval.cutMs).coerceAtLeast(1L).toFloat()
                val frac = ((timelineMs - eval.cutMs).toFloat() / halfSpan).coerceIn(0f, 1f)
                sin(frac * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
            }
            else -> 1.0f
        }
    }
}

/**
 * Hardware Media3 OpenGL shader effect executing between-clip transition animations during export
 * (`CROSS_DISSOLVE`, `DIP_BLACK`, `SLIDE_*`, `PUSH_*`, `WIPE_*`, `CLOCK_WIPE`, `ZOOM_BLUR`).
 */
@OptIn(UnstableApi::class)
class TransitionGlEffect(
    private val kind: NleTransitionKind,
    private val cutUs: Long,
    private val halfDurUs: Long,
    private val isOutgoing: Boolean
) : GlEffect {

    override fun toGlShaderProgram(context: android.content.Context, useHdr: Boolean): GlShaderProgram {
        return TransitionShaderProgram(
            useHdr = useHdr,
            kind = kind,
            cutUs = cutUs,
            halfDurUs = halfDurUs.coerceAtLeast(1_000L),
            isOutgoing = isOutgoing
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TransitionGlEffect) return false
        return kind == other.kind &&
            cutUs == other.cutUs &&
            halfDurUs == other.halfDurUs &&
            isOutgoing == other.isOutgoing
    }

    override fun hashCode(): Int {
        var result = kind.hashCode()
        result = 31 * result + cutUs.hashCode()
        result = 31 * result + halfDurUs.hashCode()
        result = 31 * result + isOutgoing.hashCode()
        return result
    }
}

@OptIn(UnstableApi::class)
private class TransitionShaderProgram(
    useHdr: Boolean,
    private val kind: NleTransitionKind,
    private val cutUs: Long,
    private val halfDurUs: Long,
    private val isOutgoing: Boolean
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 2) {

    private var outWidth = 1280
    private var outHeight = 720
    private var glProgram: GlProgram? = null

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        outWidth = inputWidth.coerceAtLeast(1)
        outHeight = inputHeight.coerceAtLeast(1)
        if (glProgram == null) {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
                setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                )
                setBufferAttribute(
                    "aTexSamplingCoord",
                    GlUtil.getTextureCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                )
            }
        }
        return Size(outWidth, outHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: throw VideoFrameProcessingException("TransitionShaderProgram not configured")
        val startUs = cutUs - halfDurUs
        val endUs = cutUs + halfDurUs
        val globalProgress = if (presentationTimeUs in startUs..endUs) {
            val raw = (presentationTimeUs - startUs).toFloat() / (2f * halfDurUs.toFloat())
            TransitionEngine.smoothStep01(raw)
        } else if (isOutgoing && presentationTimeUs > cutUs) {
            0.5f
        } else if (!isOutgoing && presentationTimeUs < cutUs) {
            0.5f
        } else {
            if (isOutgoing) 0f else 1f
        }

        val modeCode = when (kind) {
            NleTransitionKind.DIP_BLACK -> 0
            NleTransitionKind.CROSS_DISSOLVE -> 1
            NleTransitionKind.SLIDE_LEFT,
            NleTransitionKind.SLIDE_RIGHT,
            NleTransitionKind.SLIDE_UP,
            NleTransitionKind.SLIDE_DOWN,
            NleTransitionKind.PUSH_LEFT,
            NleTransitionKind.PUSH_RIGHT -> 2
            NleTransitionKind.WIPE_LEFT,
            NleTransitionKind.WIPE_RIGHT,
            NleTransitionKind.WIPE_UP,
            NleTransitionKind.WIPE_DOWN -> 3
            NleTransitionKind.CLOCK_WIPE -> 4
            NleTransitionKind.ZOOM_BLUR -> 5
            NleTransitionKind.CONSTANT_POWER -> 1
        }
        val (dirX, dirY) = when (kind) {
            NleTransitionKind.SLIDE_LEFT, NleTransitionKind.PUSH_LEFT, NleTransitionKind.WIPE_LEFT -> -1f to 0f
            NleTransitionKind.SLIDE_RIGHT, NleTransitionKind.PUSH_RIGHT, NleTransitionKind.WIPE_RIGHT -> 1f to 0f
            NleTransitionKind.SLIDE_UP, NleTransitionKind.WIPE_UP -> 0f to 1f
            NleTransitionKind.SLIDE_DOWN, NleTransitionKind.WIPE_DOWN -> 0f to -1f
            else -> 0f to 0f
        }
        val slideDimOutgoing = when (kind) {
            NleTransitionKind.SLIDE_LEFT,
            NleTransitionKind.SLIDE_RIGHT,
            NleTransitionKind.SLIDE_UP,
            NleTransitionKind.SLIDE_DOWN -> 1f
            else -> 0f
        }

        try {
            GLES20.glViewport(0, 0, outWidth, outHeight)
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setIntUniform("uMode", modeCode)
            program.setFloatUniform("uProgress", globalProgress)
            program.setFloatUniform("uIsOutgoing", if (isOutgoing) 1f else 0f)
            program.setFloatUniform("uDirX", dirX)
            program.setFloatUniform("uDirY", dirY)
            program.setFloatUniform("uSlideDim", slideDimOutgoing)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram?.delete()
        } catch (_: Exception) {
        } finally {
            glProgram = null
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            attribute vec4 aTexSamplingCoord;
            varying vec2 vTexSamplingCoord;
            void main() {
              gl_Position = aFramePosition;
              vTexSamplingCoord = aTexSamplingCoord.xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform int uMode;
            uniform float uProgress;
            uniform float uIsOutgoing;
            uniform float uDirX;
            uniform float uDirY;
            uniform float uSlideDim;
            varying vec2 vTexSamplingCoord;

            void main() {
              vec2 uv = vTexSamplingCoord;
              float localT = (uIsOutgoing > 0.5)
                ? clamp(uProgress * 2.0, 0.0, 1.0)
                : clamp((1.0 - uProgress) * 2.0, 0.0, 1.0);

              if (localT <= 0.0005) {
                gl_FragColor = texture2D(uTexSampler, uv);
                return;
              }

              if (uMode == 0) {
                vec4 c = texture2D(uTexSampler, uv);
                gl_FragColor = vec4(c.rgb * (1.0 - localT), c.a);
                return;
              }

              if (uMode == 1) {
                vec4 c = texture2D(uTexSampler, uv);
                float gain = 1.0 - localT * 0.72;
                gl_FragColor = vec4(c.rgb * gain, c.a);
                return;
              }

              if (uMode == 2) {
                vec2 dir = vec2(uDirX, uDirY);
                float shiftAmt = (uIsOutgoing > 0.5 && uSlideDim > 0.5) ? (localT * 0.28) : localT;
                vec2 sampleUv = (uIsOutgoing > 0.5)
                  ? (uv - dir * shiftAmt)
                  : (uv + dir * shiftAmt);
                if (sampleUv.x < 0.0 || sampleUv.x > 1.0 || sampleUv.y < 0.0 || sampleUv.y > 1.0) {
                  gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                  return;
                }
                vec4 c = texture2D(uTexSampler, sampleUv);
                float dim = (uIsOutgoing > 0.5 && uSlideDim > 0.5) ? (1.0 - localT * 0.65) : 1.0;
                gl_FragColor = vec4(c.rgb * dim, c.a);
                return;
              }

              if (uMode == 3) {
                float axis = uv.x;
                if (uDirX > 0.5) axis = 1.0 - uv.x;
                else if (uDirX < -0.5) axis = uv.x;
                else if (uDirY > 0.5) axis = uv.y;
                else if (uDirY < -0.5) axis = 1.0 - uv.y;

                float edge = 1.0 - uProgress;
                float mask = (uIsOutgoing > 0.5)
                  ? (1.0 - smoothstep(edge - 0.02, edge + 0.02, axis))
                  : smoothstep(edge - 0.02, edge + 0.02, axis);
                vec4 c = texture2D(uTexSampler, uv);
                gl_FragColor = vec4(c.rgb * clamp(mask, 0.0, 1.0), c.a);
                return;
              }

              if (uMode == 4) {
                float ang = mod(atan(uv.x - 0.5, 0.5 - uv.y) + 6.2831853, 6.2831853) / 6.2831853;
                float mask = (uIsOutgoing > 0.5)
                  ? smoothstep(uProgress - 0.025, uProgress + 0.025, ang)
                  : (1.0 - smoothstep(uProgress - 0.025, uProgress + 0.025, ang));
                vec4 c = texture2D(uTexSampler, uv);
                gl_FragColor = vec4(c.rgb * clamp(mask, 0.0, 1.0), c.a);
                return;
              }

              // Mode 5: Zoom Blur radial multi-tap
              vec2 center = vec2(0.5, 0.5);
              vec4 accum = vec4(0.0);
              for (int i = 0; i < 5; i++) {
                float fi = float(i) / 4.0;
                float scale = 1.0 + localT * (0.28 * fi);
                vec2 zUv = center + (uv - center) / scale;
                accum += texture2D(uTexSampler, clamp(zUv, 0.0, 1.0));
              }
              accum /= 5.0;
              float zGain = 1.0 - localT * 0.25;
              gl_FragColor = vec4(accum.rgb * zGain, accum.a);
            }
        """
    }
}
