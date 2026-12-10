package com.example.frameforge.painting

import android.graphics.Color
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.engine.PenButtonAction
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.StrokePoint
import com.example.frameforge.model.SymmetryMode
import com.example.frameforge.model.ToolType
import com.example.frameforge.preflight.EngineThreads
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Kotlin symmetry generator for live brush preview and final stroke commit.
 */
object SymmetryMath {

    fun generateMirroredStrokes(
        base: DrawingStroke,
        docWidth: Int,
        docHeight: Int,
        mode: SymmetryMode
    ): List<DrawingStroke> {
        if (mode == SymmetryMode.NONE || base.points.isEmpty()) return listOf(base)
        val cx = docWidth / 2f
        val cy = docHeight / 2f

        return when (mode) {
            SymmetryMode.NONE -> listOf(base)
            SymmetryMode.VERTICAL -> listOf(
                base,
                base.copy(
                    id = "${base.id}_mv",
                    points = base.points.map { it.copy(x = 2f * cx - it.x) }
                )
            )
            SymmetryMode.HORIZONTAL -> listOf(
                base,
                base.copy(
                    id = "${base.id}_mh",
                    points = base.points.map { it.copy(y = 2f * cy - it.y) }
                )
            )
            SymmetryMode.QUADRANT -> listOf(
                base,
                base.copy(
                    id = "${base.id}_qx",
                    points = base.points.map { it.copy(x = 2f * cx - it.x) }
                ),
                base.copy(
                    id = "${base.id}_qy",
                    points = base.points.map { it.copy(y = 2f * cy - it.y) }
                ),
                base.copy(
                    id = "${base.id}_qxy",
                    points = base.points.map { it.copy(x = 2f * cx - it.x, y = 2f * cy - it.y) }
                )
            )
            SymmetryMode.RADIAL_6 -> {
                (0 until 6).map { sector ->
                    if (sector == 0) base
                    else {
                        val rad = sector * (PI / 3.0)
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        base.copy(
                            id = "${base.id}_r$sector",
                            points = base.points.map { pt ->
                                val dx = pt.x - cx
                                val dy = pt.y - cy
                                pt.copy(
                                    x = cx + dx * cosA - dy * sinA,
                                    y = cy + dx * sinA + dy * cosA
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Unified Undo/Redo history entries supporting lightweight per-cel stroke deltas
 * alongside structural project snapshots (preventing 30x full-project cloning on brush strokes).
 */
sealed interface HistoryEntry {
    val label: String

    data class CelDelta(
        val frameIndex: Int,
        val layerId: String,
        val previousStrokes: List<DrawingStroke>,
        val nextStrokes: List<DrawingStroke>,
        override val label: String = "Stroke"
    ) : HistoryEntry

    data class ProjectSnapshot(
        val snapshot: AnimationProject,
        override val label: String = "Edit"
    ) : HistoryEntry
}

/**
 * Focused controller for UI-3 2D Painting state, cel-scoped undo/redo deltas, symmetry mirroring,
 * scanline Close-Gap bucket fill, and stylus ergonomics. Owned and delegated by StudioViewModel.
 */
class PaintingController(
    private val maxHistoryEntries: Int = 48
) {
    private val undoStack = ArrayDeque<HistoryEntry>()
    private val redoStack = ArrayDeque<HistoryEntry>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _symmetryMode = MutableStateFlow(SymmetryMode.NONE)
    val symmetryMode: StateFlow<SymmetryMode> = _symmetryMode.asStateFlow()

    private val _fillTolerance = MutableStateFlow(32)
    val fillTolerance: StateFlow<Int> = _fillTolerance.asStateFlow()

    private val _fillCloseGapPx = MutableStateFlow(2)
    val fillCloseGapPx: StateFlow<Int> = _fillCloseGapPx.asStateFlow()

    private val _fillSampleAllLayers = MutableStateFlow(true)
    val fillSampleAllLayers: StateFlow<Boolean> = _fillSampleAllLayers.asStateFlow()

    private val _penButtonAction = MutableStateFlow(PenButtonAction.ERASER)
    val penButtonAction: StateFlow<PenButtonAction> = _penButtonAction.asStateFlow()

    private val _snapRightAngles = MutableStateFlow(true)
    val snapRightAngles: StateFlow<Boolean> = _snapRightAngles.asStateFlow()

    fun setSymmetryMode(mode: SymmetryMode) {
        _symmetryMode.value = mode
    }

    fun cycleSymmetryMode(): SymmetryMode {
        val entries = SymmetryMode.entries
        val next = entries[(_symmetryMode.value.ordinal + 1) % entries.size]
        _symmetryMode.value = next
        return next
    }

    fun setFillTolerance(tolerance: Int) {
        _fillTolerance.value = tolerance.coerceIn(0, 100)
    }

    fun setFillCloseGapPx(gapPx: Int) {
        _fillCloseGapPx.value = gapPx.coerceIn(0, 6)
    }

    fun setFillSampleAllLayers(sampleAll: Boolean) {
        _fillSampleAllLayers.value = sampleAll
    }

    fun setPenButtonAction(action: PenButtonAction) {
        _penButtonAction.value = action
    }

    fun setSnapRightAngles(enabled: Boolean) {
        _snapRightAngles.value = enabled
    }

    fun clearHistory() {
        undoStack.clear()
        redoStack.clear()
        syncFlags()
    }

    fun recordCelDelta(
        frameIndex: Int,
        layerId: String,
        previousStrokes: List<DrawingStroke>,
        nextStrokes: List<DrawingStroke>,
        label: String
    ) {
        if (previousStrokes == nextStrokes) return
        pushEntry(HistoryEntry.CelDelta(frameIndex, layerId, previousStrokes, nextStrokes, label))
    }

    fun recordProjectSnapshot(previous: AnimationProject, label: String = "Edit") {
        pushEntry(HistoryEntry.ProjectSnapshot(previous, label))
    }

    private fun pushEntry(entry: HistoryEntry) {
        undoStack.addLast(entry)
        redoStack.clear()
        while (undoStack.size > maxHistoryEntries) {
            undoStack.removeFirst()
        }
        syncFlags()
    }

    fun undo(current: AnimationProject): Pair<AnimationProject, String>? {
        if (undoStack.isEmpty()) return null
        val entry = undoStack.removeLast()
        val redoEntry = when (entry) {
            is HistoryEntry.CelDelta -> entry
            is HistoryEntry.ProjectSnapshot -> HistoryEntry.ProjectSnapshot(current, entry.label)
        }
        redoStack.addLast(redoEntry)
        syncFlags()
        val restored = when (entry) {
            is HistoryEntry.CelDelta -> replaceCelStrokes(current, entry.frameIndex, entry.layerId, entry.previousStrokes)
            is HistoryEntry.ProjectSnapshot -> entry.snapshot
        }
        return restored to entry.label
    }

    fun redo(current: AnimationProject): Pair<AnimationProject, String>? {
        if (redoStack.isEmpty()) return null
        val entry = redoStack.removeLast()
        val undoEntry = when (entry) {
            is HistoryEntry.CelDelta -> entry
            is HistoryEntry.ProjectSnapshot -> HistoryEntry.ProjectSnapshot(current, entry.label)
        }
        undoStack.addLast(undoEntry)
        syncFlags()
        val restored = when (entry) {
            is HistoryEntry.CelDelta -> replaceCelStrokes(current, entry.frameIndex, entry.layerId, entry.nextStrokes)
            is HistoryEntry.ProjectSnapshot -> entry.snapshot
        }
        return restored to entry.label
    }

    private fun syncFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    /**
     * Applies a stroke (plus any active symmetry mirrors) to `(frameIndex, layerId)` and records a lightweight
     * [HistoryEntry.CelDelta] instead of cloning the whole project.
     */
    fun commitStrokeWithHistory(
        project: AnimationProject,
        frameIndex: Int,
        layerId: String,
        baseStroke: DrawingStroke
    ): AnimationProject {
        val activeLayer = project.layers.find { it.id == layerId }
        if (activeLayer != null && activeLayer.isLocked) return project
        val shouldAlphaClip = activeLayer?.isAlphaLocked == true &&
            baseStroke.toolType != ToolType.ERASER &&
            baseStroke.toolType != ToolType.SOFT_ERASER

        val preparedBase = baseStroke.copy(isAlphaClipped = baseStroke.isAlphaClipped || shouldAlphaClip)
        val committed = if (preparedBase.toolType == ToolType.FILL) {
            listOf(preparedBase)
        } else {
            SymmetryMath.generateMirroredStrokes(
                base = preparedBase,
                docWidth = project.canvasWidth,
                docHeight = project.canvasHeight,
                mode = _symmetryMode.value
            )
        }

        val existingCel = project.cels.find { it.frameIndex == frameIndex && it.layerId == layerId }
        val prevStrokes = existingCel?.strokes ?: emptyList()
        val nextStrokes = prevStrokes + committed

        recordCelDelta(frameIndex, layerId, prevStrokes, nextStrokes, "Stroke")
        return replaceCelStrokes(project, frameIndex, layerId, nextStrokes)
    }

    /**
     * Clears the strokes of a single cel using a lightweight [HistoryEntry.CelDelta].
     */
    fun clearCelWithHistory(
        project: AnimationProject,
        frameIndex: Int,
        layerId: String
    ): AnimationProject {
        val existingCel = project.cels.find { it.frameIndex == frameIndex && it.layerId == layerId }
        val prevStrokes = existingCel?.strokes ?: emptyList()
        if (prevStrokes.isEmpty()) return project
        recordCelDelta(frameIndex, layerId, prevStrokes, emptyList(), "Clear Cel")
        return replaceCelStrokes(project, frameIndex, layerId, emptyList())
    }

    /**
     * Executes Close-Gap scanline flood fill off the UI thread on [EngineThreads.renderDispatcher]
     * and returns a persistent [DrawingStroke] (`ToolType.FILL`) ready to commit to the active cel.
     */
    suspend fun computeFloodFillStroke(
        project: AnimationProject,
        frameIndex: Int,
        activeLayerId: String,
        docX: Float,
        docY: Float,
        fillColorArgb: Int,
        opacity: Float
    ): DrawingStroke? = withContext(EngineThreads.renderDispatcher) {
        val activeLayer = project.layers.find { it.id == activeLayerId } ?: return@withContext null
        if (activeLayer.isLocked || !activeLayer.isVisible) return@withContext null

        val sandwich = LayerSandwichCache(maxCacheLongEdge = 1920)
        val refBmp = try {
            sandwich.buildFillReferenceBitmap(
                project = project,
                currentFrame = frameIndex,
                activeLayerId = activeLayerId,
                sampleAllVisibleLayers = _fillSampleAllLayers.value,
                backgroundFillArgb = project.resolvedNullableBackgroundColorInt()
            )
        } finally {
            sandwich.release()
        }

        val rects = try {
            ScanlineFillEngine.computeFillRects(
                referenceBitmap = refBmp,
                seedX = docX.toInt(),
                seedY = docY.toInt(),
                fillColor = fillColorArgb,
                tolerance = _fillTolerance.value,
                closeGapPx = _fillCloseGapPx.value,
                docWidth = project.canvasWidth,
                docHeight = project.canvasHeight
            )
        } finally {
            if (!refBmp.isRecycled) refBmp.recycle()
        }

        if (rects.isEmpty()) return@withContext null

        DrawingStroke(
            id = "fill_${UUID.randomUUID()}",
            points = listOf(StrokePoint(docX, docY, 1f)),
            colorArgb = fillColorArgb,
            toolType = ToolType.FILL,
            size = 1f,
            opacity = opacity.coerceIn(0.05f, 1f),
            smoothing = 0f,
            isAlphaClipped = activeLayer.isAlphaLocked,
            fillRects = rects
        )
    }

    companion object {
        fun replaceCelStrokes(
            project: AnimationProject,
            frameIndex: Int,
            layerId: String,
            newStrokes: List<DrawingStroke>
        ): AnimationProject {
            val idx = project.cels.indexOfFirst { it.frameIndex == frameIndex && it.layerId == layerId }
            val newCels = project.cels.toMutableList()
            if (idx >= 0) {
                newCels[idx] = newCels[idx].copy(strokes = newStrokes)
            } else {
                newCels.add(
                    DrawingCel(
                        frameIndex = frameIndex,
                        layerId = layerId,
                        strokes = newStrokes
                    )
                )
            }
            return project.copy(cels = newCels, updatedAt = System.currentTimeMillis())
        }

        fun reorderLayer(layers: List<AnimationLayer>, fromIndex: Int, toIndex: Int): List<AnimationLayer> {
            if (fromIndex !in layers.indices || toIndex !in layers.indices || fromIndex == toIndex) return layers
            val mutable = layers.toMutableList()
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            return mutable
        }
    }
}
