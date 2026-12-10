package com.example.frameforge.motion

import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.MotionEasingPreset
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleTransformKeyframe
import com.example.frameforge.model.NleVisualClip
import kotlin.math.abs

/**
 * Pure keyframe interpolation and immutable timeline editing operations for Video Editor clip
 * and sticker transforms (`xPct`, `yPct`, `scaleX`, `scaleY`, `rotationDeg`, `opacity`).
 */
object MotionKeyframeEngine {

    const val KEYFRAME_SNAP_WINDOW_MS: Long = 45L

    fun evaluateTransformAt(clip: NleVisualClip, timelineMs: Long): NleTransform {
        val kfs = clip.transformKeyframes
        if (kfs.isEmpty()) return clip.transform

        val sorted = if (isSortedByTime(kfs)) kfs else kfs.sortedBy { it.timeOffsetMs }
        val localMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))

        val first = sorted.first()
        if (localMs <= first.timeOffsetMs || sorted.size == 1) {
            return first.transform
        }
        val last = sorted.last()
        if (localMs >= last.timeOffsetMs) {
            return last.transform
        }

        for (i in 0 until sorted.size - 1) {
            val k0 = sorted[i]
            val k1 = sorted[i + 1]
            if (localMs in k0.timeOffsetMs..k1.timeOffsetMs) {
                val span = (k1.timeOffsetMs - k0.timeOffsetMs).coerceAtLeast(1L)
                val fraction = (localMs - k0.timeOffsetMs).toFloat() / span.toFloat()
                val eased = CubicBezierSolver.evaluateValue(
                    fractionX = fraction,
                    cx1 = k0.bezierX1,
                    cy1 = k0.bezierY1,
                    cx2 = k0.bezierX2,
                    cy2 = k0.bezierY2
                )
                return lerpTransform(k0.transform, k1.transform, eased)
            }
        }
        return last.transform
    }

    fun lerpTransform(a: NleTransform, b: NleTransform, t: Float): NleTransform {
        val clampScale: (Float) -> Float = { v -> v.coerceIn(0.05f, 6.0f) }
        return NleTransform(
            xPct = a.xPct + (b.xPct - a.xPct) * t,
            yPct = a.yPct + (b.yPct - a.yPct) * t,
            scaleX = clampScale(a.scaleX + (b.scaleX - a.scaleX) * t),
            scaleY = clampScale(a.scaleY + (b.scaleY - a.scaleY) * t),
            rotationDeg = a.rotationDeg + (b.rotationDeg - a.rotationDeg) * t,
            opacity = (a.opacity + (b.opacity - a.opacity) * t).coerceIn(0f, 1f),
            flipH = if (t >= 0.5f) b.flipH else a.flipH,
            flipV = if (t >= 0.5f) b.flipV else a.flipV
        )
    }

    fun findKeyframeAtOrNear(
        clip: NleVisualClip,
        timelineMs: Long,
        toleranceMs: Long = KEYFRAME_SNAP_WINDOW_MS
    ): NleTransformKeyframe? {
        if (clip.transformKeyframes.isEmpty()) return null
        val localMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        return clip.transformKeyframes
            .minByOrNull { abs(it.timeOffsetMs - localMs) }
            ?.takeIf { abs(it.timeOffsetMs - localMs) <= toleranceMs }
    }

    /**
     * Resolves the outgoing segment `(activeKeyframe, nextKeyframe)` around [timelineMs] so the
     * Inspector's Bezier curve editor knows which easing curve governs playback at playhead.
     */
    fun activeSegmentAt(
        clip: NleVisualClip,
        timelineMs: Long
    ): Pair<NleTransformKeyframe, NleTransformKeyframe?>? {
        val kfs = clip.transformKeyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) return null
        val localMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        for (i in 0 until kfs.size - 1) {
            if (localMs in kfs[i].timeOffsetMs until kfs[i + 1].timeOffsetMs) {
                return kfs[i] to kfs[i + 1]
            }
        }
        val near = findKeyframeAtOrNear(clip, timelineMs)
        if (near != null) {
            val idx = kfs.indexOfFirst { it.timeOffsetMs == near.timeOffsetMs }.coerceAtLeast(0)
            return kfs[idx] to kfs.getOrNull(idx + 1)
        }
        return if (kfs.size >= 2 && localMs >= kfs.last().timeOffsetMs) {
            kfs[kfs.size - 2] to kfs.last()
        } else {
            kfs.first() to kfs.getOrNull(1)
        }
    }

    fun previousKeyframeTimelineMs(clip: NleVisualClip, timelineMs: Long): Long? {
        val localMs = timelineMs - clip.timelineStartMs
        val target = clip.transformKeyframes
            .sortedBy { it.timeOffsetMs }
            .lastOrNull { it.timeOffsetMs < localMs - KEYFRAME_SNAP_WINDOW_MS }
            ?: return null
        return clip.timelineStartMs + target.timeOffsetMs
    }

    fun nextKeyframeTimelineMs(clip: NleVisualClip, timelineMs: Long): Long? {
        val localMs = timelineMs - clip.timelineStartMs
        val target = clip.transformKeyframes
            .sortedBy { it.timeOffsetMs }
            .firstOrNull { it.timeOffsetMs > localMs + KEYFRAME_SNAP_WINDOW_MS }
            ?: return null
        return clip.timelineStartMs + target.timeOffsetMs
    }

    fun upsertKeyframe(
        project: AnimationProject,
        clipId: String,
        timelineMs: Long,
        transform: NleTransform? = null,
        preset: MotionEasingPreset? = null
    ): AnimationProject {
        val base = NleTimelineEngine.ensureBaseTrack(project)
        val (track, clip) = NleTimelineEngine.findClip(base, clipId) ?: return project
        if (track.isLocked) return project

        val localMs = (timelineMs - clip.timelineStartMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val existing = findKeyframeAtOrNear(clip, timelineMs)
        val evaluated = transform ?: evaluateTransformAt(clip, timelineMs)
        val resolvedPreset = preset ?: existing?.easing ?: MotionEasingPreset.EASE_IN_OUT

        val updatedKf = if (existing != null) {
            existing.copy(
                transform = evaluated,
                easing = resolvedPreset,
                bezierX1 = if (preset != null) preset.cx1 else existing.bezierX1,
                bezierY1 = if (preset != null) preset.cy1 else existing.bezierY1,
                bezierX2 = if (preset != null) preset.cx2 else existing.bezierX2,
                bezierY2 = if (preset != null) preset.cy2 else existing.bezierY2
            )
        } else {
            NleTransformKeyframe(
                timeOffsetMs = localMs,
                transform = evaluated,
                easing = resolvedPreset
            )
        }

        val merged = (clip.transformKeyframes.filterNot {
            existing != null && it.timeOffsetMs == existing.timeOffsetMs
        } + updatedKf).sortedBy { it.timeOffsetMs }

        val updatedClip = clip.copy(
            transform = if (merged.size == 1) evaluated else clip.transform,
            transformKeyframes = merged
        )
        return replaceClip(base, track.id, updatedClip)
    }

    fun removeKeyframeAt(
        project: AnimationProject,
        clipId: String,
        timelineMs: Long
    ): AnimationProject {
        val base = NleTimelineEngine.ensureBaseTrack(project)
        val (track, clip) = NleTimelineEngine.findClip(base, clipId) ?: return project
        if (track.isLocked || clip.transformKeyframes.isEmpty()) return project

        val existing = findKeyframeAtOrNear(clip, timelineMs) ?: return project
        val remaining = clip.transformKeyframes.filterNot { it.timeOffsetMs == existing.timeOffsetMs }
        val fallbackTransform = if (remaining.isEmpty()) evaluateTransformAt(clip, timelineMs) else clip.transform
        val updatedClip = clip.copy(transform = fallbackTransform, transformKeyframes = remaining)
        return replaceClip(base, track.id, updatedClip)
    }

    fun clearAllKeyframes(project: AnimationProject, clipId: String, holdAtTimelineMs: Long? = null): AnimationProject {
        val base = NleTimelineEngine.ensureBaseTrack(project)
        val (track, clip) = NleTimelineEngine.findClip(base, clipId) ?: return project
        if (track.isLocked || clip.transformKeyframes.isEmpty()) return project
        val held = holdAtTimelineMs?.let { evaluateTransformAt(clip, it) } ?: clip.transform
        val updatedClip = clip.copy(transform = held, transformKeyframes = emptyList())
        return replaceClip(base, track.id, updatedClip)
    }

    fun updateKeyframeCurve(
        project: AnimationProject,
        clipId: String,
        targetOffsetMs: Long,
        preset: MotionEasingPreset,
        cx1: Float = preset.cx1,
        cy1: Float = preset.cy1,
        cx2: Float = preset.cx2,
        cy2: Float = preset.cy2
    ): AnimationProject {
        val base = NleTimelineEngine.ensureBaseTrack(project)
        val (track, clip) = NleTimelineEngine.findClip(base, clipId) ?: return project
        if (track.isLocked || clip.transformKeyframes.isEmpty()) return project

        val x1 = cx1.coerceIn(0f, 1f)
        val y1 = cy1.coerceIn(-0.5f, 1.5f)
        val x2 = cx2.coerceIn(0f, 1f)
        val y2 = cy2.coerceIn(-0.5f, 1.5f)

        val updatedList = clip.transformKeyframes.map { kf ->
            if (kf.timeOffsetMs == targetOffsetMs) {
                kf.copy(
                    easing = preset,
                    bezierX1 = x1,
                    bezierY1 = y1,
                    bezierX2 = x2,
                    bezierY2 = y2
                )
            } else kf
        }
        return replaceClip(base, track.id, clip.copy(transformKeyframes = updatedList))
    }

    /**
     * Preserves motion continuity when splitting an animated clip into left & right segments.
     */
    fun splitKeyframes(
        clip: NleVisualClip,
        splitTimelineMs: Long
    ): Pair<List<NleTransformKeyframe>, List<NleTransformKeyframe>> {
        if (clip.transformKeyframes.isEmpty()) return emptyList<NleTransformKeyframe>() to emptyList()
        val firstDurMs = (splitTimelineMs - clip.timelineStartMs).coerceAtLeast(1L)
        val secondDurMs = (clip.timelineEndMs - splitTimelineMs).coerceAtLeast(1L)
        val boundaryTransform = evaluateTransformAt(clip, splitTimelineMs)

        val sorted = clip.transformKeyframes.sortedBy { it.timeOffsetMs }
        val leftBefore = sorted.filter { it.timeOffsetMs < firstDurMs }
        val rightAfter = sorted.filter { it.timeOffsetMs > firstDurMs }.map {
            it.copy(timeOffsetMs = (it.timeOffsetMs - firstDurMs).coerceIn(0L, secondDurMs))
        }

        val leftHasEnd = sorted.any { abs(it.timeOffsetMs - firstDurMs) <= 2L }
        val leftResult = if (leftBefore.isNotEmpty() || leftHasEnd) {
            val endKf = sorted.find { abs(it.timeOffsetMs - firstDurMs) <= 2L }
                ?.copy(timeOffsetMs = firstDurMs)
                ?: NleTransformKeyframe(firstDurMs, boundaryTransform)
            (leftBefore + endKf).distinctBy { it.timeOffsetMs }.sortedBy { it.timeOffsetMs }
        } else {
            listOf(NleTransformKeyframe(0L, evaluateTransformAt(clip, clip.timelineStartMs)), NleTransformKeyframe(firstDurMs, boundaryTransform))
        }

        val rightHasStart = sorted.any { abs(it.timeOffsetMs - firstDurMs) <= 2L }
        val rightResult = if (rightAfter.isNotEmpty() || rightHasStart) {
            val startKf = sorted.find { abs(it.timeOffsetMs - firstDurMs) <= 2L }
                ?.copy(timeOffsetMs = 0L)
                ?: NleTransformKeyframe(0L, boundaryTransform)
            (listOf(startKf) + rightAfter).distinctBy { it.timeOffsetMs }.sortedBy { it.timeOffsetMs }
        } else {
            emptyList()
        }
        return leftResult to rightResult
    }

    fun rebaseKeyframesOnTrimIn(
        keyframes: List<NleTransformKeyframe>,
        deltaTimelineMs: Long,
        newDurationMs: Long
    ): List<NleTransformKeyframe> {
        if (keyframes.isEmpty()) return emptyList()
        return keyframes.mapNotNull { kf ->
            val shifted = kf.timeOffsetMs - deltaTimelineMs
            if (shifted in 0L..newDurationMs) kf.copy(timeOffsetMs = shifted) else null
        }
    }

    fun clampKeyframesOnTrimOut(
        keyframes: List<NleTransformKeyframe>,
        newDurationMs: Long
    ): List<NleTransformKeyframe> {
        if (keyframes.isEmpty()) return emptyList()
        return keyframes.filter { it.timeOffsetMs <= newDurationMs }
    }

    fun isTransformIdentity(tr: NleTransform): Boolean {
        return abs(tr.xPct - 0.5f) < 1e-4f &&
            abs(tr.yPct - 0.5f) < 1e-4f &&
            abs(tr.scaleX - 1.0f) < 1e-4f &&
            abs(tr.scaleY - 1.0f) < 1e-4f &&
            abs(tr.rotationDeg) < 0.01f &&
            abs(tr.opacity - 1.0f) < 1e-4f &&
            !tr.flipH &&
            !tr.flipV
    }

    private fun isSortedByTime(list: List<NleTransformKeyframe>): Boolean {
        for (i in 0 until list.size - 1) {
            if (list[i].timeOffsetMs > list[i + 1].timeOffsetMs) return false
        }
        return true
    }

    private fun replaceClip(
        project: AnimationProject,
        trackId: String,
        updatedClip: NleVisualClip
    ): AnimationProject {
        val tracks = project.videoTracks.map { t ->
            if (t.id == trackId) {
                t.copy(clips = t.clips.map { if (it.id == updatedClip.id) updatedClip else it })
            } else t
        }
        return project.copy(videoTracks = tracks)
    }
}
