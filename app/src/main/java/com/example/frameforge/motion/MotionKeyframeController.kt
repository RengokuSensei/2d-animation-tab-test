package com.example.frameforge.motion

import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.MotionEasingPreset
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform

/**
 * StudioViewModel delegate handling Video Editor clip/sticker keyframe mutations so
 * `StudioViewModel.kt` remains compact and modular.
 */
class MotionKeyframeController(
    private val getProject: () -> AnimationProject,
    private val setProject: (AnimationProject) -> Unit,
    private val pushHistory: () -> Unit,
    private val showStatus: (String) -> Unit
) {

    fun updateTransformAtPlayhead(clipId: String, timelineMs: Long, transform: NleTransform) {
        val cur = getProject()
        val (_, clip) = NleTimelineEngine.findClip(cur, clipId) ?: return
        if (clip.transformKeyframes.isNotEmpty()) {
            setProject(MotionKeyframeEngine.upsertKeyframe(cur, clipId, timelineMs, transform = transform))
        } else {
            setProject(NleTimelineEngine.updateClipTransform(cur, clipId, transform))
        }
    }

    fun toggleKeyframeAtPlayhead(clipId: String, timelineMs: Long) {
        val cur = getProject()
        val (_, clip) = NleTimelineEngine.findClip(cur, clipId) ?: return
        pushHistory()
        val existing = MotionKeyframeEngine.findKeyframeAtOrNear(clip, timelineMs)
        if (existing != null) {
            setProject(MotionKeyframeEngine.removeKeyframeAt(cur, clipId, timelineMs))
            showStatus("Removed keyframe")
        } else {
            val evaluated = MotionKeyframeEngine.evaluateTransformAt(clip, timelineMs)
            setProject(MotionKeyframeEngine.upsertKeyframe(cur, clipId, timelineMs, transform = evaluated))
            showStatus("Added transform keyframe")
        }
    }

    fun addOrUpdateKeyframeAtPlayhead(clipId: String, timelineMs: Long) {
        val cur = getProject()
        val (_, clip) = NleTimelineEngine.findClip(cur, clipId) ?: return
        pushHistory()
        val evaluated = MotionKeyframeEngine.evaluateTransformAt(clip, timelineMs)
        setProject(MotionKeyframeEngine.upsertKeyframe(cur, clipId, timelineMs, transform = evaluated))
        showStatus("Set keyframe")
    }

    fun clearClipKeyframes(clipId: String, holdAtTimelineMs: Long) {
        val cur = getProject()
        pushHistory()
        setProject(MotionKeyframeEngine.clearAllKeyframes(cur, clipId, holdAtTimelineMs))
        showStatus("Cleared clip keyframes")
    }

    fun updateSegmentCurve(
        clipId: String,
        targetOffsetMs: Long,
        preset: MotionEasingPreset,
        cx1: Float = preset.cx1,
        cy1: Float = preset.cy1,
        cx2: Float = preset.cx2,
        cy2: Float = preset.cy2
    ) {
        setProject(
            MotionKeyframeEngine.updateKeyframeCurve(
                project = getProject(),
                clipId = clipId,
                targetOffsetMs = targetOffsetMs,
                preset = preset,
                cx1 = cx1,
                cy1 = cy1,
                cx2 = cx2,
                cy2 = cy2
            )
        )
    }

    fun resetTransformAtPlayhead(clipId: String, timelineMs: Long) {
        pushHistory()
        updateTransformAtPlayhead(clipId, timelineMs, NleTransform())
    }
}
