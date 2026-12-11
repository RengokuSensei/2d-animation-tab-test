// FrameForge (AGPL-3.0-only).
// Phase 5C-1: Thin controller for Text / Lower Thirds clips & FontLibrary actions.

package com.example.frameforge.text

import android.content.Context
import android.net.Uri
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.NleTextPreset
import com.example.frameforge.model.NleTextStyle
import com.example.frameforge.model.NleTimelineEngine
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import java.util.UUID

class NleTextController(
    private val getProject: () -> AnimationProject,
    private val setProject: (AnimationProject) -> Unit,
    private val pushHistory: () -> Unit,
    private val showStatus: (String) -> Unit,
    private val onSelectClip: (String?) -> Unit
) {

    fun addTextClip(
        preset: NleTextPreset,
        timelineMs: Long,
        durationMs: Long = 3_000L
    ) {
        val cur = getProject()
        val tracks = cur.resolvedVideoTracks().toMutableList()
        if (tracks.size < 2 && tracks.size < NleTimelineEngine.MAX_VIDEO_TRACKS) {
            tracks += NleVideoTrack(
                id = "track_v${tracks.size + 1}",
                name = "V${tracks.size + 1}",
                zOrder = tracks.size
            )
        }
        val defaultStyle = defaultStyleForPreset(preset)
        val defaultTransform = if (preset.isLowerThird) {
            NleTransform(xPct = 0.34f, yPct = 0.80f, scaleX = 0.9f, scaleY = 0.9f)
        } else {
            NleTransform(xPct = 0.50f, yPct = 0.50f, scaleX = 1.0f, scaleY = 1.0f)
        }
        val newClip = NleVisualClip(
            id = UUID.randomUUID().toString(),
            kind = VisualClipKind.TEXT,
            title = defaultStyle.text.take(24),
            timelineStartMs = timelineMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(250L),
            transform = defaultTransform,
            textStyle = defaultStyle
        )

        // Find highest unlocked overlay track (prefer V2+) without overlapping an existing clip
        var targetIdx = tracks.indexOfLast { !it.isLocked && it.zOrder > 0 && hasNoOverlap(it, newClip) }
        if (targetIdx < 0 && tracks.size < NleTimelineEngine.MAX_VIDEO_TRACKS) {
            tracks += NleVideoTrack(
                id = "track_v${tracks.size + 1}",
                name = "V${tracks.size + 1}",
                zOrder = tracks.size
            )
            targetIdx = tracks.lastIndex
        }
        if (targetIdx < 0) {
            targetIdx = tracks.indexOfLast { !it.isLocked }
        }
        if (targetIdx < 0) {
            showStatus("All tracks are locked")
            return
        }

        val targetTrack = tracks[targetIdx]
        tracks[targetIdx] = targetTrack.copy(
            clips = (targetTrack.clips + newClip).sortedBy { it.timelineStartMs }
        )
        pushHistory()
        val nextTotalFrames = maxOf(
            cur.totalFrames,
            ((newClip.timelineEndMs / 1000.0) * cur.fps.coerceAtLeast(1)).toInt() + 1
        )
        setProject(
            cur.copy(
                videoTracks = tracks,
                totalFrames = nextTotalFrames
            )
        )
        onSelectClip(newClip.id)
        showStatus("Added ${preset.label}")
    }

    fun updateTextStyle(
        clipId: String,
        recordHistory: Boolean = false,
        updater: (NleTextStyle) -> NleTextStyle
    ) {
        val cur = getProject()
        val match = NleTimelineEngine.findClip(cur, clipId) ?: return
        val (track, clip) = match
        if (track.isLocked || clip.kind != VisualClipKind.TEXT) return
        val oldStyle = clip.textStyle ?: NleTextStyle()
        val newStyle = updater(oldStyle)
        if (newStyle == oldStyle) return

        if (recordHistory) pushHistory()
        val updatedClip = clip.copy(
            title = newStyle.text.ifBlank { "Text" }.take(24),
            textStyle = newStyle
        )
        val nextTracks = cur.resolvedVideoTracks().map { tr ->
            if (tr.id != track.id) tr
            else tr.copy(clips = tr.clips.map { if (it.id == clip.id) updatedClip else it })
        }
        setProject(cur.copy(videoTracks = nextTracks))
    }

    fun importCustomFont(context: Context, uri: Uri, displayName: String?, applyToClipId: String?) {
        val spec = FontLibrary.importFontFromUri(context, uri, displayName)
        if (spec == null) {
            showStatus("Invalid font file (.ttf / .otf expected)")
            return
        }
        if (applyToClipId != null) {
            updateTextStyle(applyToClipId, recordHistory = true) { it.copy(fontId = spec.id) }
        }
        showStatus("Imported font: ${spec.displayName}")
    }

    companion object {
        fun defaultStyleForPreset(preset: NleTextPreset): NleTextStyle = when (preset) {
            NleTextPreset.TITLE_CENTER -> NleTextStyle(
                text = "Main Title",
                subtitle = "",
                preset = preset,
                fontId = "sans_bold",
                fontSizeSp = 48f,
                textColorHex = 0xFFFFFFFF,
                shadowEnabled = true,
                align = 1
            )
            NleTextPreset.LOWER_THIRD_BAR -> NleTextStyle(
                text = "Speaker Name",
                subtitle = "Role or Chapter Title",
                preset = preset,
                fontId = "sans_bold",
                fontSizeSp = 32f,
                textColorHex = 0xFFFFFFFF,
                bgColorHex = 0xD912151E,
                accentColorHex = 0xFFFF6E61,
                align = 0
            )
            NleTextPreset.LOWER_THIRD_PILL -> NleTextStyle(
                text = "Key Insight",
                subtitle = "FrameForge Studio",
                preset = preset,
                fontId = "sans_condensed",
                fontSizeSp = 30f,
                textColorHex = 0xFFFFFFFF,
                bgColorHex = 0xE6222638,
                accentColorHex = 0xFF6C7BFF,
                align = 0
            )
            NleTextPreset.CAPTION_BOX -> NleTextStyle(
                text = "Caption text goes here",
                subtitle = "",
                preset = preset,
                fontId = "sans",
                fontSizeSp = 30f,
                textColorHex = 0xFFFFFFFF,
                bgColorHex = 0xCC0D0F14,
                align = 1
            )
            NleTextPreset.MINIMAL_OUTLINE -> NleTextStyle(
                text = "CHAPTER 01",
                subtitle = "",
                preset = preset,
                fontId = "sans_bold",
                fontSizeSp = 52f,
                textColorHex = 0xFFFFFFFF,
                strokeColorHex = 0xFF000000,
                strokeWidthPx = 4f,
                shadowEnabled = false,
                align = 1
            )
        }

        private fun hasNoOverlap(track: NleVideoTrack, candidate: NleVisualClip): Boolean {
            return track.clips.none { existing ->
                candidate.timelineStartMs < existing.timelineEndMs &&
                    existing.timelineStartMs < candidate.timelineEndMs
            }
        }
    }
}
