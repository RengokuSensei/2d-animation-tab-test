package com.example.frameforge.painting

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.engine.RotoscopingEngine
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.BlendModeType
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.ToolType
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM cache invalidation policy ported from BangniDraw's SandwichPolicy.
 * Ensures Below/Above sandwich halves stay consistent across structural layer operations
 * while allowing O(1) 3-blit rendering during 120Hz/144Hz stylus drawing.
 */
object SandwichPolicy {

    data class Stale(val below: Boolean, val above: Boolean) {
        val any: Boolean get() = below || above

        companion object {
            val NEITHER = Stale(below = false, above = false)
            val BOTH = Stale(below = true, above = true)
            val BELOW = Stale(below = true, above = false)
            val ABOVE = Stale(below = false, above = true)
        }
    }

    sealed interface Op {
        data class Select(val index: Int) : Op
        data class SetCompositingProperty(val index: Int) : Op
        data object SetInertProperty : Op
        data class Move(val from: Int, val to: Int) : Op
        data object Add : Op
        data class Duplicate(val index: Int) : Op
        data class Delete(val index: Int) : Op
        data class MergeDown(val index: Int) : Op
        data class Clear(val index: Int) : Op
        data object PaperColor : Op
        data object UndoRedo : Op
        data object StrokeCommit : Op
        data class PixelEdit(val index: Int) : Op
    }

    fun stale(op: Op, activeIndex: Int): Stale = when (op) {
        is Op.Select -> if (op.index == activeIndex) Stale.NEITHER else Stale.BOTH
        is Op.SetCompositingProperty -> when {
            op.index < activeIndex -> Stale.BELOW
            op.index > activeIndex -> Stale.ABOVE
            else -> Stale.NEITHER
        }
        Op.SetInertProperty -> Stale.NEITHER
        is Op.Move -> if (op.from == activeIndex && op.to == activeIndex) Stale.NEITHER else Stale.BOTH
        Op.Add -> Stale.BELOW
        is Op.Duplicate -> if (op.index == activeIndex) Stale.BELOW else Stale.BOTH
        is Op.Delete -> when {
            op.index == activeIndex -> Stale.BOTH
            op.index < activeIndex -> Stale.BELOW
            else -> Stale.ABOVE
        }
        is Op.MergeDown -> when {
            op.index == activeIndex -> Stale.BELOW
            op.index - 1 == activeIndex -> Stale.ABOVE
            else -> Stale.BOTH
        }
        is Op.Clear -> when {
            op.index < activeIndex -> Stale.BELOW
            op.index > activeIndex -> Stale.ABOVE
            else -> Stale.NEITHER
        }
        Op.PaperColor -> Stale.BELOW
        Op.UndoRedo -> Stale.BOTH
        Op.StrokeCommit -> Stale.NEITHER
        is Op.PixelEdit -> when {
            op.index < activeIndex -> Stale.BELOW
            op.index > activeIndex -> Stale.ABOVE
            else -> Stale.NEITHER
        }
    }

    /**
     * Above layers can only be collapsed into a single pre-composited transparent bitmap
     * when every visible layer above [activeIndex] uses NORMAL blend mode.
     * Non-normal layers above active must blend directly over (Below + Active + Stroke).
     */
    fun aboveIsCacheable(layers: List<AnimationLayer>, activeIndex: Int): Boolean {
        if (activeIndex < 0 || activeIndex >= layers.lastIndex) return true
        for (i in (activeIndex + 1) until layers.size) {
            val l = layers[i]
            if (l.isVisible && l.blendMode != BlendModeType.NORMAL) {
                return false
            }
        }
        return true
    }
}

/**
 * Reusable 3-tier Sandwich Layer Cache (`Below -> Active ⊕ LiveStrokeBuffer -> Above`).
 * Keeps total bitmap RAM bounded (`maxCacheLongEdge = 1920`) and isolates Erasers / Alpha Lock
 * strictly inside the active layer so `CLEAR` never punches holes through Paper, Underlays, or lower layers.
 */
class LayerSandwichCache(
    private val maxCacheLongEdge: Int = 1920
) {
    private var cacheW = 0
    private var cacheH = 0
    private var docScale = 1f

    private var belowBitmap: Bitmap? = null
    private var activeBitmap: Bitmap? = null
    private var aboveBitmap: Bitmap? = null
    private var strokeBufferBitmap: Bitmap? = null

    private var belowKey: Int = 0
    private var activeKey: Int = 0
    private var aboveKey: Int = 0
    private var aboveCached: Boolean = true

    private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    fun invalidateAll() {
        belowKey = 0
        activeKey = 0
        aboveKey = 0
    }

    fun release() {
        belowBitmap?.recycle()
        activeBitmap?.recycle()
        aboveBitmap?.recycle()
        strokeBufferBitmap?.recycle()
        belowBitmap = null
        activeBitmap = null
        aboveBitmap = null
        strokeBufferBitmap = null
        cacheW = 0
        cacheH = 0
        invalidateAll()
    }

    private fun ensureBackingBuffers(docW: Int, docH: Int) {
        val safeW = docW.coerceAtLeast(1)
        val safeH = docH.coerceAtLeast(1)
        val longEdge = max(safeW, safeH)
        val scale = if (longEdge > maxCacheLongEdge) maxCacheLongEdge.toFloat() / longEdge else 1f
        val targetW = (safeW * scale).toInt().coerceAtLeast(1)
        val targetH = (safeH * scale).toInt().coerceAtLeast(1)

        if (targetW == cacheW && targetH == cacheH &&
            belowBitmap != null && activeBitmap != null && aboveBitmap != null && strokeBufferBitmap != null
        ) {
            docScale = scale
            return
        }
        release()
        cacheW = targetW
        cacheH = targetH
        docScale = scale
        belowBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        activeBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        aboveBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        strokeBufferBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    }

    /**
     * Renders all layers (below, active + live strokes with BufferMode.Max, above) cleanly
     * into [targetCanvas] in document coordinates `(0..project.canvasWidth, 0..project.canvasHeight)`.
     */
    fun drawCompositedLayers(
        targetCanvas: Canvas,
        project: AnimationProject,
        currentFrame: Int,
        activeLayerId: String,
        liveStrokes: List<DrawingStroke>,
        stagedPhotoBitmap: Bitmap? = null,
        photoOpacity: Float = 0.85f,
        photoFlipH: Boolean = false,
        photoFlipV: Boolean = false,
        useGpuSurfacePreview: Boolean = false,
        context: Context? = null,
        backgroundFillArgb: Int? = null
    ) {
        ensureBackingBuffers(project.canvasWidth, project.canvasHeight)
        val layers = project.layers
        val activeIdx = layers.indexOfFirst { it.id == activeLayerId }.let {
            if (it >= 0) it else layers.lastIndex.coerceAtLeast(0)
        }
        val activeLayer = layers.getOrNull(activeIdx)
        val frameCels = project.cels.filter { it.frameIndex == currentFrame }.associateBy { it.layerId }

        val belowLayers = if (activeIdx > 0) layers.subList(0, activeIdx) else emptyList()
        val aboveLayers = if (activeIdx + 1 < layers.size) layers.subList(activeIdx + 1, layers.size) else emptyList()
        val canCacheAbove = SandwichPolicy.aboveIsCacheable(layers, activeIdx)

        val nextBelowKey = computeSegmentKey(
            project = project,
            frame = currentFrame,
            layers = belowLayers,
            celsByLayer = frameCels,
            includeUnderlays = true,
            backgroundFillArgb = backgroundFillArgb,
            stagedPhotoHash = stagedPhotoBitmap?.hashCode() ?: 0,
            photoOpacity = photoOpacity,
            photoFlipH = photoFlipH,
            photoFlipV = photoFlipV,
            useGpuSurface = useGpuSurfacePreview
        )
        val nextActiveKey = if (activeLayer != null) {
            computeSegmentKey(
                project = project,
                frame = currentFrame,
                layers = listOf(activeLayer),
                celsByLayer = frameCels,
                includeUnderlays = false,
                backgroundFillArgb = null,
                stagedPhotoHash = 0,
                photoOpacity = 1f,
                photoFlipH = false,
                photoFlipV = false,
                useGpuSurface = false
            )
        } else 0
        val nextAboveKey = computeSegmentKey(
            project = project,
            frame = currentFrame,
            layers = aboveLayers,
            celsByLayer = frameCels,
            includeUnderlays = false,
            backgroundFillArgb = null,
            stagedPhotoHash = 0,
            photoOpacity = 1f,
            photoFlipH = false,
            photoFlipV = false,
            useGpuSurface = false
        )

        if (nextBelowKey != belowKey) {
            rebuildBelowBitmap(
                project = project,
                currentFrame = currentFrame,
                belowLayers = belowLayers,
                celsByLayer = frameCels,
                stagedPhotoBitmap = stagedPhotoBitmap,
                photoOpacity = photoOpacity,
                photoFlipH = photoFlipH,
                photoFlipV = photoFlipV,
                useGpuSurfacePreview = useGpuSurfacePreview,
                context = context,
                backgroundFillArgb = backgroundFillArgb
            )
            belowKey = nextBelowKey
        }

        if (nextActiveKey != activeKey) {
            rebuildActiveBitmap(
                project = project,
                currentFrame = currentFrame,
                activeLayer = activeLayer,
                cel = activeLayer?.let { frameCels[it.id] }
            )
            activeKey = nextActiveKey
        }

        if (canCacheAbove && (nextAboveKey != aboveKey || !aboveCached)) {
            rebuildAboveBitmap(
                project = project,
                currentFrame = currentFrame,
                aboveLayers = aboveLayers,
                celsByLayer = frameCels
            )
            aboveKey = nextAboveKey
        }
        aboveCached = canCacheAbove

        val destRect = RectF(0f, 0f, project.canvasWidth.toFloat(), project.canvasHeight.toFloat())

        // 1. Draw Below Half
        belowBitmap?.let { bmp ->
            targetCanvas.drawBitmap(bmp, null, destRect, blitPaint)
        }

        // 2. Draw Active Layer + Live Stroke Buffer (isolated so Eraser & Alpha-Lock stay strictly on Active)
        if (activeLayer != null && activeLayer.isVisible) {
            drawActiveWithLiveBuffer(
                targetCanvas = targetCanvas,
                destRect = destRect,
                project = project,
                activeLayer = activeLayer,
                liveStrokes = liveStrokes
            )
        }

        // 3. Draw Above Half
        if (canCacheAbove) {
            if (aboveLayers.any { it.isVisible && frameCels[it.id]?.strokes?.isNotEmpty() == true }) {
                aboveBitmap?.let { bmp ->
                    targetCanvas.drawBitmap(bmp, null, destRect, blitPaint)
                }
            }
        } else {
            for (layer in aboveLayers) {
                if (!layer.isVisible) continue
                val cel = frameCels[layer.id] ?: continue
                DrawingEngine.renderIsolatedLayer(
                    canvas = targetCanvas,
                    width = project.canvasWidth,
                    height = project.canvasHeight,
                    layer = layer,
                    cel = cel,
                    frameIndex = currentFrame,
                    objectTracks = project.objectTracks
                )
            }
        }
    }

    private fun drawActiveWithLiveBuffer(
        targetCanvas: Canvas,
        destRect: RectF,
        project: AnimationProject,
        activeLayer: AnimationLayer,
        liveStrokes: List<DrawingStroke>
    ) {
        val activeBmp = activeBitmap ?: return
        val mode = DrawingEngine.resolvePorterDuffMode(activeLayer.blendMode)
        val activePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (activeLayer.opacity * 255).toInt().coerceIn(0, 255)
            if (mode != null) {
                xfermode = PorterDuffXfermode(mode)
            }
        }

        if (liveStrokes.isEmpty()) {
            targetCanvas.drawBitmap(activeBmp, null, destRect, activePaint)
            return
        }

        val firstLive = liveStrokes.first()
        val isEraser = firstLive.toolType == ToolType.ERASER || firstLive.toolType == ToolType.SOFT_ERASER

        // Isolate Active Layer + Live Stroke inside a single saveLayer so CLEAR/DST_OUT/SRC_ATOP
        // never leaks into Below layers, Underlay, or Paper!
        val saveId = targetCanvas.saveLayer(destRect, activePaint)
        try {
            targetCanvas.drawBitmap(activeBmp, null, destRect, blitPaint)

            if (isEraser) {
                for (s in liveStrokes) {
                    DrawingEngine.renderStroke(targetCanvas, s.copy(isAlphaClipped = false))
                }
            } else {
                // BufferMode.Max: paint dabs into isolated strokeBuffer at 1.0 opacity,
                // then composite once onto Active with stroke opacity (no dab overlap buildup).
                val buf = strokeBufferBitmap
                if (buf != null) {
                    val bufCanvas = Canvas(buf)
                    bufCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    bufCanvas.save()
                    bufCanvas.scale(docScale, docScale)
                    for (s in liveStrokes) {
                        DrawingEngine.renderStroke(
                            bufCanvas,
                            s.copy(opacity = 1.0f, isAlphaClipped = false)
                        )
                    }
                    bufCanvas.restore()

                    val strokeMergePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                        alpha = (firstLive.opacity * 255).toInt().coerceIn(0, 255)
                        if (activeLayer.isAlphaLocked) {
                            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                        }
                    }
                    targetCanvas.drawBitmap(buf, null, destRect, strokeMergePaint)
                } else {
                    for (s in liveStrokes) {
                        DrawingEngine.renderStroke(
                            targetCanvas,
                            s.copy(isAlphaClipped = activeLayer.isAlphaLocked)
                        )
                    }
                }
            }
        } finally {
            targetCanvas.restoreToCount(saveId)
        }
    }

    /**
     * Produces a crisp bitmap snapshot for [ScanlineFillEngine] (either active layer alone or full visible composite).
     */
    fun buildFillReferenceBitmap(
        project: AnimationProject,
        currentFrame: Int,
        activeLayerId: String,
        sampleAllVisibleLayers: Boolean,
        backgroundFillArgb: Int?
    ): Bitmap {
        ensureBackingBuffers(project.canvasWidth, project.canvasHeight)
        val out = Bitmap.createBitmap(cacheW, cacheH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.scale(docScale, docScale)

        val frameCels = project.cels.filter { it.frameIndex == currentFrame }.associateBy { it.layerId }
        if (sampleAllVisibleLayers) {
            if (backgroundFillArgb != null) {
                canvas.drawColor(backgroundFillArgb)
            }
            for (layer in project.layers) {
                if (!layer.isVisible) continue
                val cel = frameCels[layer.id] ?: continue
                DrawingEngine.renderIsolatedLayer(
                    canvas = canvas,
                    width = project.canvasWidth,
                    height = project.canvasHeight,
                    layer = layer,
                    cel = cel,
                    frameIndex = currentFrame,
                    objectTracks = project.objectTracks
                )
            }
        } else {
            val activeLayer = project.layers.find { it.id == activeLayerId }
            val cel = activeLayer?.let { frameCels[it.id] }
            if (activeLayer != null && cel != null) {
                DrawingEngine.renderIsolatedLayer(
                    canvas = canvas,
                    width = project.canvasWidth,
                    height = project.canvasHeight,
                    layer = activeLayer,
                    cel = cel,
                    frameIndex = currentFrame,
                    objectTracks = project.objectTracks
                )
            }
        }
        return out
    }

    /**
     * Samples the composited pixel color at document coordinates `(docX, docY)` for Eyedropper / PipetteLoupe.
     */
    fun sampleCompositeColor(
        project: AnimationProject,
        currentFrame: Int,
        activeLayerId: String,
        docX: Float,
        docY: Float,
        backgroundFillArgb: Int?
    ): Int? {
        ensureBackingBuffers(project.canvasWidth, project.canvasHeight)
        if (cacheW <= 0 || cacheH <= 0) return null
        val px = ((docX / project.canvasWidth.coerceAtLeast(1)) * cacheW).toInt().coerceIn(0, cacheW - 1)
        val py = ((docY / project.canvasHeight.coerceAtLeast(1)) * cacheH).toInt().coerceIn(0, cacheH - 1)

        val tmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        return try {
            val c = Canvas(tmp)
            c.translate(-px.toFloat(), -py.toFloat())
            c.scale(docScale, docScale)
            if (backgroundFillArgb != null) {
                c.drawColor(backgroundFillArgb)
            }
            drawCompositedLayers(
                targetCanvas = c,
                project = project,
                currentFrame = currentFrame,
                activeLayerId = activeLayerId,
                liveStrokes = emptyList(),
                backgroundFillArgb = backgroundFillArgb
            )
            val sampled = tmp.getPixel(0, 0)
            if (Color.alpha(sampled) == 0) backgroundFillArgb ?: Color.WHITE else sampled
        } finally {
            tmp.recycle()
        }
    }

    private fun rebuildBelowBitmap(
        project: AnimationProject,
        currentFrame: Int,
        belowLayers: List<AnimationLayer>,
        celsByLayer: Map<String, DrawingCel>,
        stagedPhotoBitmap: Bitmap?,
        photoOpacity: Float,
        photoFlipH: Boolean,
        photoFlipV: Boolean,
        useGpuSurfacePreview: Boolean,
        context: Context?,
        backgroundFillArgb: Int?
    ) {
        val bmp = belowBitmap ?: return
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.save()
        canvas.scale(docScale, docScale)

        if (backgroundFillArgb != null) {
            canvas.drawColor(backgroundFillArgb)
        }

        if (stagedPhotoBitmap != null && !stagedPhotoBitmap.isRecycled) {
            canvas.save()
            val photoPaint = Paint().apply {
                alpha = (photoOpacity * 255).toInt().coerceIn(10, 255)
                isFilterBitmap = true
            }
            val docW = project.canvasWidth.toFloat()
            val docH = project.canvasHeight.toFloat()
            val scaleFactor = min(docW / stagedPhotoBitmap.width, docH / stagedPhotoBitmap.height)
            val pw = stagedPhotoBitmap.width * scaleFactor
            val ph = stagedPhotoBitmap.height * scaleFactor
            val left = (docW - pw) / 2f
            val top = (docH - ph) / 2f
            if (photoFlipH || photoFlipV) {
                canvas.scale(if (photoFlipH) -1f else 1f, if (photoFlipV) -1f else 1f, docW / 2f, docH / 2f)
            }
            canvas.drawBitmap(stagedPhotoBitmap, null, RectF(left, top, left + pw, top + ph), photoPaint)
            canvas.restore()
        }

        if (!useGpuSurfacePreview && project.videoTrack.isEnabled &&
            project.videoTrack.isUnderlay && project.videoTrack.pipTransform.isUnderlayMode
        ) {
            RotoscopingEngine.renderVideoStagePiP(
                canvas = canvas,
                docWidth = project.canvasWidth,
                docHeight = project.canvasHeight,
                frameIndex = currentFrame,
                totalFrames = project.totalFrames,
                fps = project.fps,
                track = project.videoTrack,
                context = context
            )
        }

        if (project.pdfTrack.isEnabled && project.pdfTrack.isUnderlay) {
            DrawingEngine.renderPdfTrackFrame(
                canvas = canvas,
                docWidth = project.canvasWidth,
                docHeight = project.canvasHeight,
                frameIndex = currentFrame,
                totalFrames = project.totalFrames,
                track = project.pdfTrack
            )
        }

        for (layer in belowLayers) {
            if (!layer.isVisible) continue
            val cel = celsByLayer[layer.id] ?: continue
            DrawingEngine.renderIsolatedLayer(
                canvas = canvas,
                width = project.canvasWidth,
                height = project.canvasHeight,
                layer = layer,
                cel = cel,
                frameIndex = currentFrame,
                objectTracks = project.objectTracks
            )
        }

        canvas.restore()
    }

    private fun rebuildActiveBitmap(
        project: AnimationProject,
        currentFrame: Int,
        activeLayer: AnimationLayer?,
        cel: DrawingCel?
    ) {
        val bmp = activeBitmap ?: return
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (activeLayer == null || cel == null) return

        canvas.save()
        canvas.scale(docScale, docScale)
        // Render active layer strokes in isolation at opacity=1, NORMAL blend;
        // Layer opacity & blendMode apply once at final drawActiveWithLiveBuffer blit!
        DrawingEngine.renderIsolatedLayer(
            canvas = canvas,
            width = project.canvasWidth,
            height = project.canvasHeight,
            layer = activeLayer.copy(opacity = 1.0f, blendMode = BlendModeType.NORMAL),
            cel = cel,
            frameIndex = currentFrame,
            objectTracks = project.objectTracks
        )
        canvas.restore()
    }

    private fun rebuildAboveBitmap(
        project: AnimationProject,
        currentFrame: Int,
        aboveLayers: List<AnimationLayer>,
        celsByLayer: Map<String, DrawingCel>
    ) {
        val bmp = aboveBitmap ?: return
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.save()
        canvas.scale(docScale, docScale)
        for (layer in aboveLayers) {
            if (!layer.isVisible) continue
            val cel = celsByLayer[layer.id] ?: continue
            DrawingEngine.renderIsolatedLayer(
                canvas = canvas,
                width = project.canvasWidth,
                height = project.canvasHeight,
                layer = layer,
                cel = cel,
                frameIndex = currentFrame,
                objectTracks = project.objectTracks
            )
        }
        canvas.restore()
    }

    private fun computeSegmentKey(
        project: AnimationProject,
        frame: Int,
        layers: List<AnimationLayer>,
        celsByLayer: Map<String, DrawingCel>,
        includeUnderlays: Boolean,
        backgroundFillArgb: Int?,
        stagedPhotoHash: Int,
        photoOpacity: Float,
        photoFlipH: Boolean,
        photoFlipV: Boolean,
        useGpuSurface: Boolean
    ): Int {
        var h = 17
        h = 31 * h + frame
        h = 31 * h + project.canvasWidth
        h = 31 * h + project.canvasHeight
        if (includeUnderlays) {
            h = 31 * h + (backgroundFillArgb ?: 0)
            h = 31 * h + stagedPhotoHash
            h = 31 * h + photoOpacity.toBits()
            h = 31 * h + if (photoFlipH) 1 else 0
            h = 31 * h + if (photoFlipV) 2 else 0
            h = 31 * h + if (useGpuSurface) 4 else 0
            h = 31 * h + project.pdfTrack.hashCode()
            h = 31 * h + project.videoTrack.hashCode()
        }
        for (layer in layers) {
            h = 31 * h + layer.hashCode()
            val cel = celsByLayer[layer.id]
            h = 31 * h + (cel?.strokes?.hashCode() ?: 0)
            val kf = project.objectTracks.find { it.objectId == layer.id }?.keyframes?.find { it.frameIndex == frame }
            h = 31 * h + (kf?.hashCode() ?: 0)
        }
        return if (h == 0) 1 else h
    }
}
