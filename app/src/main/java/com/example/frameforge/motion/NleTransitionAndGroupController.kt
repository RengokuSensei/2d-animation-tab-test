// FrameForge (AGPL-3.0-only).
// Dedicated controller for Phase 5B NLE Track Group/Merge & Between-Clip Cut Transitions.

package com.example.frameforge.motion

import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleClipTransition
import com.example.frameforge.model.NleTimelineEngine

/**
 * StudioViewModel delegate handling Track Group/Merge and Cut-Point Transitions so
 * `StudioViewModel.kt` stays minimal and modular.
 */
class NleTransitionAndGroupController(
    private val getProject: () -> AnimationProject,
    private val setProject: (AnimationProject) -> Unit,
    private val pushHistory: () -> Unit,
    private val showStatus: (String) -> Unit,
    private val onSelectClip: (String?) -> Unit
) {
    fun mergeTrackDown(trackId: String) {
        val cur = getProject()
        val next = NleTimelineEngine.mergeTrackDown(cur, trackId)
        if (next !== cur) {
            pushHistory()
            setProject(next)
            showStatus("Merged track down (${next.resolvedVideoTracks().size} track(s))")
        } else {
            showStatus("Cannot merge locked or base track")
        }
    }

    fun groupVisibleTracks() {
        val cur = getProject()
        val next = NleTimelineEngine.groupTracksToSingleTrack(cur)
        if (next !== cur) {
            pushHistory()
            setProject(next)
            onSelectClip(next.resolvedVideoTracks().firstOrNull()?.clips?.firstOrNull()?.id)
            showStatus("Grouped tracks into 1 compound clip")
        } else {
            showStatus("Need 2+ unlocked non-empty tracks to group")
        }
    }

    fun ungroupClip(clipId: String) {
        val cur = getProject()
        val next = NleTimelineEngine.ungroupClip(cur, clipId)
        if (next !== cur) {
            pushHistory()
            setProject(next)
            onSelectClip(null)
            showStatus("Ungrouped into ${next.resolvedVideoTracks().size} track(s)")
        }
    }

    fun setVisualCutTransition(clipId: String, transition: NleClipTransition?) {
        val cur = getProject()
        val next = NleTimelineEngine.setClipInTransition(cur, clipId, transition)
        if (next !== cur) {
            pushHistory()
            setProject(next)
            showStatus(
                if (transition == null) "Removed cut transition"
                else "Transition: ${transition.kind.label} (${transition.durationMs}ms)"
            )
        }
    }

    fun setAudioCutTransition(clipId: String, transition: NleClipTransition?) {
        val cur = getProject()
        val next = NleTimelineEngine.setAudioClipInTransition(cur, clipId, transition)
        if (next !== cur) {
            pushHistory()
            setProject(next)
            showStatus(
                if (transition == null) "Removed audio crossfade"
                else "Audio crossfade: ${transition.durationMs}ms"
            )
        }
    }
}
