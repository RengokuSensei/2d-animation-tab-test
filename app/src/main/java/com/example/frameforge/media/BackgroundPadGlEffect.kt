package com.example.frameforge.media

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * Fits an arbitrary-aspect input video texture inside `[outWidth] x [outHeight]`, fills empty
 * pillarbox/letterbox areas with [backgroundColorArgb], and optionally outputs exact CFR frames at
 * [targetFps] up to [targetFrameCount] without dropping the trailing frame or overflowing input credits.
 */
@OptIn(UnstableApi::class)
class BackgroundPadGlEffect(
    private val outWidth: Int,
    private val outHeight: Int,
    private val backgroundColorArgb: Int,
    private val targetFps: Int = 0,
    private val targetFrameCount: Int = 0,
    private val streamEndFrames: IntArray = if (targetFrameCount > 0) intArrayOf(targetFrameCount) else intArrayOf()
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        val safeW = outWidth.coerceAtLeast(2)
        val safeH = outHeight.coerceAtLeast(2)
        return if (targetFps <= 0 || targetFrameCount <= 0) {
            SimpleBackgroundPadShaderProgram(
                useHdr = useHdr,
                outWidth = safeW,
                outHeight = safeH,
                backgroundColorArgb = backgroundColorArgb
            )
        } else {
            BackgroundPadAndPacerShaderProgram(
                useHdr = useHdr,
                outWidth = safeW,
                outHeight = safeH,
                backgroundColorArgb = backgroundColorArgb,
                targetFps = targetFps,
                targetFrameCount = targetFrameCount,
                streamEndFrames = streamEndFrames
            )
        }
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = false

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackgroundPadGlEffect) return false
        return outWidth == other.outWidth &&
            outHeight == other.outHeight &&
            backgroundColorArgb == other.backgroundColorArgb &&
            targetFps == other.targetFps &&
            targetFrameCount == other.targetFrameCount &&
            streamEndFrames.contentEquals(other.streamEndFrames)
    }

    override fun hashCode(): Int {
        var result = outWidth
        result = 31 * result + outHeight
        result = 31 * result + backgroundColorArgb
        result = 31 * result + targetFps
        result = 31 * result + targetFrameCount
        result = 31 * result + streamEndFrames.contentHashCode()
        return result
    }

    companion object {
        fun computeFittedViewport(
            inputWidth: Int,
            inputHeight: Int,
            outWidth: Int,
            outHeight: Int
        ): IntArray {
            val (fitW, fitH) = computeFittedSize(inputWidth, inputHeight, outWidth, outHeight)
            val left = ((outWidth - fitW) / 2f).roundToInt().coerceIn(0, outWidth - 1)
            val bottom = ((outHeight - fitH) / 2f).roundToInt().coerceIn(0, outHeight - 1)
            return intArrayOf(left, bottom, fitW.coerceIn(1, outWidth), fitH.coerceIn(1, outHeight))
        }

        internal const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            attribute vec4 aTexSamplingCoord;
            varying vec2 vTexSamplingCoord;
            void main() {
              gl_Position = aFramePosition;
              vTexSamplingCoord = aTexSamplingCoord.xy;
            }
        """

        internal const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            varying vec2 vTexSamplingCoord;
            void main() {
              gl_FragColor = texture2D(uTexSampler, vTexSamplingCoord);
            }
        """

        internal fun createQuadGlProgram(): GlProgram {
            return GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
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
    }
}

@OptIn(UnstableApi::class)
private class SimpleBackgroundPadShaderProgram(
    useHdr: Boolean,
    private val outWidth: Int,
    private val outHeight: Int,
    backgroundColorArgb: Int
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 2) {

    private val bgR = Color.red(backgroundColorArgb) / 255f
    private val bgG = Color.green(backgroundColorArgb) / 255f
    private val bgB = Color.blue(backgroundColorArgb) / 255f
    private var fitViewport = intArrayOf(0, 0, outWidth, outHeight)
    private var glProgram: GlProgram? = null

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        fitViewport = BackgroundPadGlEffect.computeFittedViewport(inputWidth, inputHeight, outWidth, outHeight)
        if (glProgram == null) {
            glProgram = BackgroundPadGlEffect.createQuadGlProgram()
        }
        return Size(outWidth, outHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: throw VideoFrameProcessingException("SimpleBackgroundPadShaderProgram not configured")
        try {
            GLES20.glViewport(0, 0, outWidth, outHeight)
            GLES20.glClearColor(bgR, bgG, bgB, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glViewport(fitViewport[0], fitViewport[1], fitViewport[2], fitViewport[3])
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glViewport(0, 0, outWidth, outHeight)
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
}

@OptIn(UnstableApi::class)
private class BackgroundPadAndPacerShaderProgram(
    private val useHdr: Boolean,
    private val outWidth: Int,
    private val outHeight: Int,
    backgroundColorArgb: Int,
    private val targetFps: Int,
    private val targetFrameCount: Int,
    streamEndFrames: IntArray
) : GlShaderProgram {

    private val bgR = Color.red(backgroundColorArgb) / 255f
    private val bgG = Color.green(backgroundColorArgb) / 255f
    private val bgB = Color.blue(backgroundColorArgb) / 255f
    private val frameDeltaUs = 1_000_000.0 / targetFps.coerceAtLeast(1).toDouble()
    private val normalizedStreamEndFrames: IntArray = buildNormalizedBoundaries(streamEndFrames, targetFrameCount)

    private var currentStreamIdx = 0

    private var inputListener: GlShaderProgram.InputListener = object : GlShaderProgram.InputListener {}
    private var outputListener: GlShaderProgram.OutputListener = object : GlShaderProgram.OutputListener {}
    private var errorListenerExecutor: Executor = MoreExecutors.directExecutor()
    private var errorListener = GlShaderProgram.ErrorListener { }

    private var glProgram: GlProgram? = null
    private val freeOutputs = ArrayDeque<GlTextureInfo>()
    private val inUseOutputs = HashSet<GlTextureInfo>()
    private var poolConfigured = false

    private var heldFrameTex: GlTextureInfo? = null
    private var stagedNextTex: GlTextureInfo? = null
    private var hasHeldFrame = false
    private var stagedNextPtsUs: Long = -1L
    private var hasStagedNext = false
    private var nextEmitFrameIdx: Int = 0
    private var inputStreamEnded = false
    private var notifiedOutputEnd = false
    private var awaitingInputFrame = false
    private var lastInputW = -1
    private var lastInputH = -1
    private var fitViewport = intArrayOf(0, 0, outWidth, outHeight)

    private fun currentStreamEndFrame(): Int =
        normalizedStreamEndFrames.getOrElse(currentStreamIdx) { targetFrameCount }.coerceAtMost(targetFrameCount)

    private fun isFinalStream(): Boolean = currentStreamIdx >= normalizedStreamEndFrames.lastIndex

    private fun requestNextInputFrameIfIdle() {
        if (!awaitingInputFrame && !hasStagedNext && !inputStreamEnded) {
            awaitingInputFrame = true
            inputListener.onReadyToAcceptInputFrame()
        }
    }

    override fun setInputListener(inputListener: GlShaderProgram.InputListener) {
        this.inputListener = inputListener
        awaitingInputFrame = false
        requestNextInputFrameIfIdle()
    }

    override fun setOutputListener(outputListener: GlShaderProgram.OutputListener) {
        this.outputListener = outputListener
    }

    override fun setErrorListener(
        executor: Executor,
        errorListener: GlShaderProgram.ErrorListener
    ) {
        this.errorListenerExecutor = executor
        this.errorListener = errorListener
    }

    override fun queueInputFrame(
        glObjectsProvider: GlObjectsProvider,
        inputTexture: GlTextureInfo,
        presentationTimeUs: Long
    ) {
        awaitingInputFrame = false
        try {
            if (notifiedOutputEnd) {
                inputListener.onInputFrameProcessed(inputTexture)
                return
            }
            ensureConfigured(glObjectsProvider, inputTexture.width, inputTexture.height)

            if (!hasHeldFrame) {
                val held = heldFrameTex ?: createOutTexture(glObjectsProvider).also { heldFrameTex = it }
                drawFittedOntoTarget(inputTexture.texId, held, fitViewport, clearWithBg = true)
                hasHeldFrame = true
                inputListener.onInputFrameProcessed(inputTexture)
                val currentEnd = currentStreamEndFrame()
                if (nextEmitFrameIdx < currentEnd && freeOutputs.isNotEmpty()) {
                    emitSingleFrameFrom(held, targetPtsUs(nextEmitFrameIdx))
                    nextEmitFrameIdx++
                }
                requestNextInputFrameIfIdle()
                return
            }

            val staged = stagedNextTex ?: createOutTexture(glObjectsProvider).also { stagedNextTex = it }
            drawFittedOntoTarget(inputTexture.texId, staged, fitViewport, clearWithBg = true)
            stagedNextPtsUs = presentationTimeUs
            hasStagedNext = true
            inputListener.onInputFrameProcessed(inputTexture)

            drainPendingFrames()
        } catch (e: Exception) {
            dispatchError(e)
        }
    }

    override fun releaseOutputFrame(outputTexture: GlTextureInfo) {
        if (!inUseOutputs.remove(outputTexture)) return
        freeOutputs.addLast(outputTexture)
        try {
            drainPendingFrames()
        } catch (e: Exception) {
            dispatchError(e)
        }
    }

    override fun signalEndOfCurrentInputStream() {
        inputStreamEnded = true
        try {
            drainPendingFrames()
        } catch (e: Exception) {
            dispatchError(e)
        }
    }

    override fun flush() {
        freeOutputs.addAll(inUseOutputs)
        inUseOutputs.clear()
        currentStreamIdx = 0
        hasHeldFrame = false
        hasStagedNext = false
        stagedNextPtsUs = -1L
        nextEmitFrameIdx = 0
        inputStreamEnded = false
        notifiedOutputEnd = false
        awaitingInputFrame = false
        inputListener.onFlush()
        requestNextInputFrameIfIdle()
    }

    override fun release() {
        try {
            freeOutputs.forEach { it.release() }
            freeOutputs.clear()
            inUseOutputs.forEach { it.release() }
            inUseOutputs.clear()
            heldFrameTex?.release()
            heldFrameTex = null
            stagedNextTex?.release()
            stagedNextTex = null
            glProgram?.delete()
            glProgram = null
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private fun drainPendingFrames() {
        val currentEnd = currentStreamEndFrame()
        if (hasStagedNext && hasHeldFrame) {
            val held = heldFrameTex!!
            val toleranceUs = (frameDeltaUs * 0.25).roundToInt().toLong()
            while (nextEmitFrameIdx < currentEnd &&
                targetPtsUs(nextEmitFrameIdx) + toleranceUs < stagedNextPtsUs
            ) {
                if (freeOutputs.isEmpty()) return
                emitSingleFrameFrom(held, targetPtsUs(nextEmitFrameIdx))
                nextEmitFrameIdx++
            }
            val promoted = stagedNextTex
            stagedNextTex = heldFrameTex
            heldFrameTex = promoted
            hasStagedNext = false
            requestNextInputFrameIfIdle()
        }

        if (inputStreamEnded && !notifiedOutputEnd) {
            val finalSource = heldFrameTex
            if (finalSource != null && hasHeldFrame) {
                while (nextEmitFrameIdx < currentEnd) {
                    if (freeOutputs.isEmpty()) return
                    emitSingleFrameFrom(finalSource, targetPtsUs(nextEmitFrameIdx))
                    nextEmitFrameIdx++
                }
            }
            if (isFinalStream()) {
                notifiedOutputEnd = true
                outputListener.onCurrentOutputStreamEnded()
            } else {
                // Advance to next EditedMediaItem in the sequence without prematurely padding remaining clips.
                currentStreamIdx++
                inputStreamEnded = false
                hasHeldFrame = false
                hasStagedNext = false
                stagedNextPtsUs = -1L
                awaitingInputFrame = false
                outputListener.onCurrentOutputStreamEnded()
            }
        }
    }

    companion object {
        private fun buildNormalizedBoundaries(raw: IntArray, targetFrameCount: Int): IntArray {
            val safeTotal = targetFrameCount.coerceAtLeast(1)
            if (raw.isEmpty()) return intArrayOf(safeTotal)
            val out = IntArray(raw.size)
            var prev = 0
            for (i in raw.indices) {
                val clamped = if (i == raw.lastIndex) safeTotal else raw[i].coerceIn(prev, safeTotal)
                out[i] = clamped
                prev = clamped
            }
            return out
        }
    }

    private fun emitSingleFrameFrom(src: GlTextureInfo, outPtsUs: Long) {
        val outTex = freeOutputs.removeFirst()
        inUseOutputs.add(outTex)
        val fullViewport = intArrayOf(0, 0, outWidth, outHeight)
        drawFittedOntoTarget(
            srcTexId = src.texId,
            dst = outTex,
            viewport = fullViewport,
            clearWithBg = false
        )
        outputListener.onOutputFrameAvailable(outTex, outPtsUs)
    }

    private fun targetPtsUs(frameIdx: Int): Long {
        val safeFps = targetFps.coerceAtLeast(1)
        return (frameIdx.toLong() * 1_000_000L) / safeFps.toLong()
    }

    private fun ensureConfigured(glObjectsProvider: GlObjectsProvider, inW: Int, inH: Int) {
        if (inW != lastInputW || inH != lastInputH) {
            lastInputW = inW
            lastInputH = inH
            fitViewport = BackgroundPadGlEffect.computeFittedViewport(inW, inH, outWidth, outHeight)
        }
        if (glProgram == null) {
            glProgram = BackgroundPadGlEffect.createQuadGlProgram()
        }
        if (!poolConfigured) {
            repeat(3) {
                freeOutputs.addLast(createOutTexture(glObjectsProvider))
            }
            poolConfigured = true
        }
    }

    private fun createOutTexture(glObjectsProvider: GlObjectsProvider): GlTextureInfo {
        val texId = GlUtil.createTexture(outWidth, outHeight, useHdr)
        return glObjectsProvider.createBuffersForTexture(texId, outWidth, outHeight)
    }

    private fun drawFittedOntoTarget(
        srcTexId: Int,
        dst: GlTextureInfo,
        viewport: IntArray,
        clearWithBg: Boolean
    ) {
        val program = glProgram ?: throw VideoFrameProcessingException("Shader program uninitialized")
        GlUtil.focusFramebufferUsingCurrentContext(dst.fboId, dst.width, dst.height)
        if (clearWithBg) {
            GLES20.glViewport(0, 0, dst.width, dst.height)
            GLES20.glClearColor(bgR, bgG, bgB, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }
        GLES20.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
        program.use()
        program.setSamplerTexIdUniform("uTexSampler", srcTexId, 0)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glViewport(0, 0, dst.width, dst.height)
        GlUtil.checkGlError()
    }

    private fun dispatchError(t: Exception) {
        val ex = VideoFrameProcessingException.from(t)
        errorListenerExecutor.execute {
            errorListener.onError(ex)
        }
    }
}
