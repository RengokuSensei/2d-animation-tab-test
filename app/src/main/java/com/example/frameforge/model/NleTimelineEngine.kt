package com.example.frameforge.model

import com.example.frameforge.motion.MotionKeyframeEngine
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * Pure Kotlin multi-track NLE editing engine for Schema v3 (`videoTracks`).
 * Handles track lifecycle, magnetic snapping, split, trim, move, speed, and transform updates
 * while syncing legacy `videoTrack` for backward compatibility.
 */
object NleTimelineEngine {

    const val MAX_VIDEO_TRACKS = 6
    const val MAX_AUDIO_TRACKS = 6
    const val MIN_CLIP_DURATION_MS = 200L

    fun ensureBaseTrack(project: AnimationProject): AnimationProject {
        val resolved = project.resolvedVideoTracks()
        val withBase = if (resolved.isEmpty()) {
            listOf(NleVideoTrack(id = "track_v1", name = "V1", zOrder = 0))
        } else {
            resolved
        }
        return finalizeMutation(project, withBase)
    }

    fun addVideoTrack(project: AnimationProject): AnimationProject {
        val current = ensureBaseTrack(project).videoTracks
        if (current.size >= MAX_VIDEO_TRACKS) return project
        val nextZ = (current.maxOfOrNull { it.zOrder } ?: -1) + 1
        val nextNum = current.size + 1
        val newTrack = NleVideoTrack(
            id = "track_v${nextNum}_${System.currentTimeMillis() % 10000}",
            name = "V$nextNum",
            zOrder = nextZ
        )
        return finalizeMutation(project, current + newTrack)
    }

    fun toggleTrackVisibility(project: AnimationProject, trackId: String): AnimationProject {
        val updated = ensureBaseTrack(project).videoTracks.map { t ->
            if (t.id == trackId) t.copy(isVisible = !t.isVisible) else t
        }
        return finalizeMutation(project, updated)
    }

    fun toggleTrackLock(project: AnimationProject, trackId: String): AnimationProject {
        val updated = ensureBaseTrack(project).videoTracks.map { t ->
            if (t.id == trackId) t.copy(isLocked = !t.isLocked) else t
        }
        return finalizeMutation(project, updated)
    }

    fun setTrackOpacity(project: AnimationProject, trackId: String, opacity: Float): AnimationProject {
        val clamped = opacity.coerceIn(0f, 1f)
        val updated = ensureBaseTrack(project).videoTracks.map { t ->
            if (t.id == trackId) t.copy(opacity = clamped) else t
        }
        return finalizeMutation(project, updated)
    }

    fun deleteEmptyTrack(project: AnimationProject, trackId: String): AnimationProject {
        val tracks = ensureBaseTrack(project).videoTracks
        if (tracks.size <= 1) return project
        val target = tracks.find { it.id == trackId } ?: return project
        if (target.clips.isNotEmpty()) return project
        val reindexed = tracks.filterNot { it.id == trackId }
            .sortedBy { it.zOrder }
            .mapIndexed { idx, t -> t.copy(zOrder = idx, name = "V${idx + 1}") }
        return finalizeMutation(project, reindexed)
    }

    fun appendClip(
        project: AnimationProject,
        trackId: String?,
        clip: NleVisualClip
    ): AnimationProject {
        val base = ensureBaseTrack(project)
        val tracks = base.videoTracks
        val target = tracks.find { it.id == trackId }
            ?: if (clip.kind == VisualClipKind.DRAWING_STICKER) {
                tracks.maxByOrNull { it.zOrder }
            } else {
                tracks.minByOrNull { it.zOrder }
            }
            ?: tracks.first()

        if (target.isLocked) return project

        val startMs = if (clip.timelineStartMs > 0L) {
            findNextFreeSlot(target.clips, clip.timelineStartMs, clip.durationMs)
        } else {
            target.clips.maxOfOrNull { it.timelineEndMs } ?: 0L
        }
        val placed = clip.copy(timelineStartMs = startMs.coerceAtLeast(0L))
        val updated = tracks.map { t ->
            if (t.id == target.id) t.copy(clips = (t.clips + placed).sortedBy { it.timelineStartMs }) else t
        }
        return finalizeMutation(base, updated)
    }

    fun findClip(project: AnimationProject, clipId: String?): Pair<NleVideoTrack, NleVisualClip>? {
        if (clipId.isNullOrBlank()) return null
        val tracks = project.resolvedVideoTracks()
        for (t in tracks) {
            val c = t.clips.find { it.id == clipId }
            if (c != null) return t to c
        }
        return null
    }

    fun splitClipAt(
        project: AnimationProject,
        clipId: String,
        atTimelineMs: Long
    ): Pair<AnimationProject, String?> {
        val base = ensureBaseTrack(project)
        val match = findClip(base, clipId) ?: return project to null
        val (track, clip) = match
        if (track.isLocked) return project to null

        val minInside = clip.timelineStartMs + MIN_CLIP_DURATION_MS
        val maxInside = clip.timelineEndMs - MIN_CLIP_DURATION_MS
        if (minInside >= maxInside) return project to null
        val splitMs = if (atTimelineMs in minInside..maxInside) {
            atTimelineMs
        } else {
            clip.timelineStartMs + (clip.durationMs / 2L)
        }

        val firstDur = (splitMs - clip.timelineStartMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val secondDur = (clip.timelineEndMs - splitMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val sourceAdvanceMs = if (clip.kind == VisualClipKind.VIDEO) {
            (firstDur * clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        } else 0L

        val (leftKfs, rightKfs) = MotionKeyframeEngine.splitKeyframes(clip, splitMs)
        val firstClip = clip.copy(durationMs = firstDur, transformKeyframes = leftKfs)
        val secondClip = clip.copy(
            id = java.util.UUID.randomUUID().toString(),
            title = if (clip.title.endsWith("_B")) clip.title else "${clip.title.substringBeforeLast('.')}_B",
            timelineStartMs = splitMs,
            durationMs = secondDur,
            sourceStartMs = clip.sourceStartMs + sourceAdvanceMs,
            transformKeyframes = rightKfs
        )

        val updatedTracks = base.videoTracks.map { t ->
            if (t.id == track.id) {
                t.copy(
                    clips = (t.clips.filterNot { it.id == clip.id } + firstClip + secondClip)
                        .sortedBy { it.timelineStartMs }
                )
            } else t
        }
        return finalizeMutation(base, updatedTracks) to secondClip.id
    }

    fun trimClipIn(
        project: AnimationProject,
        clipId: String,
        newTimelineStartMs: Long
    ): AnimationProject {
        val base = ensureBaseTrack(project)
        val (track, clip) = findClip(base, clipId) ?: return project
        if (track.isLocked) return project

        val maxStart = clip.timelineEndMs - MIN_CLIP_DURATION_MS
        val prevEnd = track.clips
            .filter { it.id != clip.id && it.timelineEndMs <= clip.timelineStartMs + 10L }
            .maxOfOrNull { it.timelineEndMs } ?: 0L
        val clampedStart = newTimelineStartMs.coerceIn(prevEnd, maxStart)
        val deltaTimelineMs = clampedStart - clip.timelineStartMs
        val sourceDeltaMs = if (clip.kind == VisualClipKind.VIDEO) {
            (deltaTimelineMs * clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        } else 0L
        val newSourceStart = (clip.sourceStartMs + sourceDeltaMs).coerceAtLeast(0L)
        val actualDeltaSource = newSourceStart - clip.sourceStartMs
        val actualDeltaTimeline = if (clip.kind == VisualClipKind.VIDEO) {
            (actualDeltaSource / clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        } else deltaTimelineMs

        val finalStart = (clip.timelineStartMs + actualDeltaTimeline).coerceIn(prevEnd, maxStart)
        val finalDuration = (clip.timelineEndMs - finalStart).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val updatedClip = clip.copy(
            timelineStartMs = finalStart,
            durationMs = finalDuration,
            sourceStartMs = newSourceStart,
            transformKeyframes = MotionKeyframeEngine.rebaseKeyframesOnTrimIn(
                keyframes = clip.transformKeyframes,
                deltaTimelineMs = finalStart - clip.timelineStartMs,
                newDurationMs = finalDuration
            )
        )
        return replaceClip(base, track.id, updatedClip)
    }

    fun trimClipOut(
        project: AnimationProject,
        clipId: String,
        newTimelineEndMs: Long
    ): AnimationProject {
        val base = ensureBaseTrack(project)
        val (track, clip) = findClip(base, clipId) ?: return project
        if (track.isLocked) return project

        val minEnd = clip.timelineStartMs + MIN_CLIP_DURATION_MS
        val nextStart = track.clips
            .filter { it.id != clip.id && it.timelineStartMs >= clip.timelineEndMs - 10L }
            .minOfOrNull { it.timelineStartMs } ?: Long.MAX_VALUE
        val maxBySource = if (clip.kind == VisualClipKind.VIDEO && clip.sourceDurationMs > clip.sourceStartMs + 100L) {
            val availSource = clip.sourceDurationMs - clip.sourceStartMs
            clip.timelineStartMs + (availSource / clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        } else {
            Long.MAX_VALUE
        }
        val maxEnd = minOf(nextStart, maxBySource).coerceAtLeast(minEnd)
        val finalEnd = newTimelineEndMs.coerceIn(minEnd, maxEnd)
        val finalDuration = (finalEnd - clip.timelineStartMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val updatedClip = clip.copy(
            durationMs = finalDuration,
            transformKeyframes = MotionKeyframeEngine.clampKeyframesOnTrimOut(
                keyframes = clip.transformKeyframes,
                newDurationMs = finalDuration
            )
        )
        return replaceClip(base, track.id, updatedClip)
    }

    data class ClipMovePreview(
        val targetTrackId: String,
        val targetTrackName: String,
        val resolvedStartMs: Long,
        val snapGuideMs: Long?,
        val isTargetLocked: Boolean
    )

    fun previewMoveClip(
        project: AnimationProject,
        clipId: String,
        targetTrackId: String?,
        requestedStartMs: Long,
        magneticSnap: Boolean,
        playheadMs: Long,
        snapThresholdMs: Long = 160L
    ): ClipMovePreview? {
        val base = ensureBaseTrack(project)
        val (srcTrack, clip) = findClip(base, clipId) ?: return null
        val dstTrack = base.videoTracks.find { it.id == targetTrackId } ?: srcTrack
        val isLocked = srcTrack.isLocked || dstTrack.isLocked

        val snapTargets = if (magneticSnap) {
            buildSet {
                add(0L)
                add(playheadMs.coerceAtLeast(0L))
                base.videoTracks.forEach { t ->
                    t.clips.filter { it.id != clip.id }.forEach { other ->
                        add(other.timelineStartMs)
                        add(other.timelineEndMs)
                    }
                }
            }
        } else emptySet()

        val (candidateStart, snappedGuideMs) = applyMagneticSnap(
            requestedStartMs = requestedStartMs,
            durationMs = clip.durationMs,
            snapTargets = snapTargets,
            magneticSnap = magneticSnap,
            snapThresholdMs = snapThresholdMs
        )
        val othersOnDst = dstTrack.clips.filter { it.id != clip.id }.map { it.timelineStartMs to it.timelineEndMs }
        val nonOverlappingStart = resolveNearestNonOverlappingSlot(
            others = othersOnDst,
            candidateStartMs = candidateStart,
            durationMs = clip.durationMs
        )
        return ClipMovePreview(
            targetTrackId = dstTrack.id,
            targetTrackName = dstTrack.name,
            resolvedStartMs = nonOverlappingStart,
            snapGuideMs = snappedGuideMs,
            isTargetLocked = isLocked
        )
    }

    fun moveClip(
        project: AnimationProject,
        clipId: String,
        targetTrackId: String?,
        requestedStartMs: Long,
        magneticSnap: Boolean,
        playheadMs: Long,
        snapThresholdMs: Long = 160L
    ): Pair<AnimationProject, Long?> {
        val base = ensureBaseTrack(project)
        val (srcTrack, clip) = findClip(base, clipId) ?: return project to null
        val preview = previewMoveClip(
            project = base,
            clipId = clipId,
            targetTrackId = targetTrackId,
            requestedStartMs = requestedStartMs,
            magneticSnap = magneticSnap,
            playheadMs = playheadMs,
            snapThresholdMs = snapThresholdMs
        ) ?: return project to null
        if (preview.isTargetLocked) return project to null

        val dstTrack = base.videoTracks.find { it.id == preview.targetTrackId } ?: srcTrack
        val movedClip = clip.copy(timelineStartMs = preview.resolvedStartMs)

        val updatedTracks = base.videoTracks.map { t ->
            when {
                t.id == srcTrack.id && t.id == dstTrack.id ->
                    t.copy(clips = (t.clips.filterNot { it.id == clip.id } + movedClip).sortedBy { it.timelineStartMs })
                t.id == srcTrack.id ->
                    t.copy(clips = t.clips.filterNot { it.id == clip.id })
                t.id == dstTrack.id ->
                    t.copy(clips = (t.clips.filterNot { it.id == clip.id } + movedClip).sortedBy { it.timelineStartMs })
                else -> t
            }
        }
        return finalizeMutation(base, updatedTracks) to preview.snapGuideMs
    }

    fun duplicateClip(
        project: AnimationProject,
        clipId: String
    ): Pair<AnimationProject, String?> {
        val base = ensureBaseTrack(project)
        val (track, clip) = findClip(base, clipId) ?: return project to null
        if (track.isLocked) return project to null

        val existing = track.clips.map { it.timelineStartMs to it.timelineEndMs }
        val nextSlotMs = resolveNearestNonOverlappingSlot(
            others = existing,
            candidateStartMs = clip.timelineEndMs,
            durationMs = clip.durationMs,
            minAllowedStartMs = clip.timelineEndMs
        )
        val cloned = clip.copy(
            id = java.util.UUID.randomUUID().toString(),
            title = formatDuplicateTitle(clip.title),
            timelineStartMs = nextSlotMs,
            transform = clip.transform.copy(),
            transformKeyframes = clip.transformKeyframes.map { it.copy(transform = it.transform.copy()) }
        )
        val updatedTracks = base.videoTracks.map { t ->
            if (t.id == track.id) {
                t.copy(clips = (t.clips + cloned).sortedBy { it.timelineStartMs })
            } else t
        }
        return finalizeMutation(base, updatedTracks) to cloned.id
    }

    fun deleteClip(
        project: AnimationProject,
        clipId: String,
        ripple: Boolean = false
    ): AnimationProject {
        val base = ensureBaseTrack(project)
        val (track, clip) = findClip(base, clipId) ?: return project
        if (track.isLocked) return project

        val remaining = track.clips.filterNot { it.id == clip.id }.map { c ->
            if (ripple && c.timelineStartMs >= clip.timelineEndMs - 10L) {
                c.copy(timelineStartMs = (c.timelineStartMs - clip.durationMs).coerceAtLeast(0L))
            } else c
        }.sortedBy { it.timelineStartMs }

        val updatedTracks = base.videoTracks.map { t ->
            if (t.id == track.id) t.copy(clips = remaining) else t
        }
        return finalizeMutation(base, updatedTracks)
    }

    fun setClipSpeed(
        project: AnimationProject,
        clipId: String,
        newSpeed: Float
    ): AnimationProject {
        val base = ensureBaseTrack(project)
        val (track, clip) = findClip(base, clipId) ?: return project
        if (track.isLocked || clip.kind != VisualClipKind.VIDEO) return project

        val clampedSpeed = newSpeed.coerceIn(0.25f, 4.0f)
        val oldSourceSpan = (clip.durationMs * clip.speed.coerceIn(0.25f, 4.0f)).roundToLong()
        val availSource = if (clip.sourceDurationMs > clip.sourceStartMs + 50L) {
            minOf(oldSourceSpan, clip.sourceDurationMs - clip.sourceStartMs)
        } else {
            oldSourceSpan
        }
        val newDurationMs = (availSource / clampedSpeed).roundToLong().coerceAtLeast(MIN_CLIP_DURATION_MS)
        val updated = clip.copy(speed = clampedSpeed, durationMs = newDurationMs)
        return replaceClip(base, track.id, updated)
    }

    fun updateClipTransform(
        project: AnimationProject,
        clipId: String,
        transform: NleTransform
    ): AnimationProject {
        val base = ensureBaseTrack(project)
        val (track, clip) = findClip(base, clipId) ?: return project
        if (track.isLocked) return project

        val clamped = transform.copy(
            xPct = transform.xPct.coerceIn(-0.5f, 1.5f),
            yPct = transform.yPct.coerceIn(-0.5f, 1.5f),
            scaleX = transform.scaleX.coerceIn(0.1f, 5.0f),
            scaleY = transform.scaleY.coerceIn(0.1f, 5.0f),
            opacity = transform.opacity.coerceIn(0f, 1f)
        )
        return replaceClip(base, track.id, clip.copy(transform = clamped))
    }

    fun activeClipsAtTime(
        project: AnimationProject,
        timeMs: Long
    ): List<Pair<NleVideoTrack, NleVisualClip>> {
        val safeTime = timeMs.coerceAtLeast(0L)
        return project.resolvedVideoTracks()
            .filter { it.isVisible }
            .sortedBy { it.zOrder }
            .mapNotNull { track ->
                val active = track.clips
                    .sortedBy { it.timelineStartMs }
                    .firstOrNull { safeTime in it.timelineStartMs until it.timelineEndMs }
                active?.let { track to it }
            }
    }

    private fun replaceClip(
        project: AnimationProject,
        trackId: String,
        updatedClip: NleVisualClip
    ): AnimationProject {
        val updatedTracks = project.videoTracks.map { t ->
            if (t.id == trackId) {
                t.copy(
                    clips = t.clips.map { if (it.id == updatedClip.id) updatedClip else it }
                        .sortedBy { it.timelineStartMs }
                )
            } else t
        }
        return finalizeMutation(project, updatedTracks)
    }

    private fun findNextFreeSlot(
        existing: List<NleVisualClip>,
        desiredStartMs: Long,
        durationMs: Long
    ): Long {
        return resolveNearestNonOverlappingSlot(
            others = existing.map { it.timelineStartMs to it.timelineEndMs },
            candidateStartMs = desiredStartMs.coerceAtLeast(0L),
            durationMs = durationMs
        )
    }

    private fun applyMagneticSnap(
        requestedStartMs: Long,
        durationMs: Long,
        snapTargets: Set<Long>,
        magneticSnap: Boolean,
        snapThresholdMs: Long
    ): Pair<Long, Long?> {
        var candidateStart = requestedStartMs.coerceAtLeast(0L)
        if (!magneticSnap || snapTargets.isEmpty()) return candidateStart to null

        var bestDist = snapThresholdMs + 1L
        var bestStart = candidateStart
        var guideMs: Long? = null
        for (target in snapTargets) {
            val distStart = abs(candidateStart - target)
            if (distStart < bestDist) {
                bestDist = distStart
                bestStart = target
                guideMs = target
            }
            val candidateEnd = candidateStart + durationMs
            val distEnd = abs(candidateEnd - target)
            if (distEnd < bestDist && target >= durationMs) {
                bestDist = distEnd
                bestStart = target - durationMs
                guideMs = target
            }
        }
        return if (bestDist <= snapThresholdMs) {
            bestStart.coerceAtLeast(0L) to guideMs
        } else {
            candidateStart to null
        }
    }

    /**
     * Collision placement rule (used by both ghost preview and committed drop):
     * - If `[desired, desired + durationMs)` overlaps no clip on the destination track, keep `desired`.
     * - Otherwise enumerate every non-overlapping slot `>= minAllowedStartMs` (0/min start, left-adjacent
     *   `otherStart - durationMs`, and right-adjacent `otherEnd`) and pick the slot nearest to `desired`
     *   (ties broken forward toward `slot >= desired`).
     */
    internal fun resolveNearestNonOverlappingSlot(
        others: List<Pair<Long, Long>>,
        candidateStartMs: Long,
        durationMs: Long,
        minAllowedStartMs: Long = 0L
    ): Long {
        val desired = candidateStartMs.coerceAtLeast(minAllowedStartMs)
        val sorted = others.sortedBy { it.first }
        fun isFree(start: Long): Boolean {
            if (start < minAllowedStartMs) return false
            val end = start + durationMs
            return sorted.none { (oStart, oEnd) -> start < oEnd && end > oStart }
        }
        if (isFree(desired)) return desired

        val validCandidates = mutableListOf<Long>()
        if (isFree(minAllowedStartMs)) validCandidates.add(minAllowedStartMs)
        for ((oStart, oEnd) in sorted) {
            val before = oStart - durationMs
            if (isFree(before)) validCandidates.add(before)
            if (isFree(oEnd)) validCandidates.add(oEnd)
        }
        if (validCandidates.isEmpty()) {
            return maxOf(minAllowedStartMs, sorted.maxOfOrNull { it.second } ?: minAllowedStartMs)
        }
        return validCandidates.minWith(
            compareBy<Long> { abs(it - desired) }.thenBy { if (it >= desired) 0 else 1 }.thenBy { it }
        )
    }

    private fun formatDuplicateTitle(title: String): String {
        val trimmed = title.removeSuffix(" Copy").ifBlank { "Clip" }
        return "$trimmed Copy"
    }

    private fun finalizeMutation(
        project: AnimationProject,
        tracks: List<NleVideoTrack>
    ): AnimationProject {
        val safeFps = project.fps.coerceAtLeast(1)
        val maxEndMs = tracks.flatMap { it.clips }.maxOfOrNull { it.timelineEndMs } ?: 0L
        val neededFrames = if (maxEndMs > 0L) {
            ceil((maxEndMs * safeFps) / 1_000.0).toInt().coerceAtLeast(project.totalFrames)
        } else {
            project.totalFrames
        }
        val syncedLegacy = NleSchemaMigration.syncLegacyVideoTrackFromNle(
            tracks = tracks,
            existingLegacy = project.videoTrack,
            totalFrames = neededFrames,
            fps = safeFps
        )
        return project.copy(
            schemaVersion = maxOf(project.schemaVersion, 3),
            totalFrames = neededFrames,
            videoTracks = tracks,
            videoTrack = syncedLegacy,
            updatedAt = System.currentTimeMillis()
        )
    }

    // --- MULTI-TRACK AUDIO ENGINE (A1..An, UI-2B) ---

    fun ensureAudioBaseTrack(project: AnimationProject): AnimationProject {
        val current = project.audioTracks.ifEmpty {
            listOf(NleAudioTrack(id = "track_a1", name = "A1"))
        }
        return finalizeAudioMutation(project, current)
    }

    fun addAudioTrack(project: AnimationProject): AnimationProject {
        val current = ensureAudioBaseTrack(project).audioTracks
        if (current.size >= MAX_AUDIO_TRACKS) return project
        val num = current.size + 1
        val newTrack = NleAudioTrack(
            id = "track_a${num}_${System.currentTimeMillis() % 10000}",
            name = "A$num"
        )
        return finalizeAudioMutation(project, current + newTrack)
    }

    fun toggleAudioTrackMute(project: AnimationProject, trackId: String): AnimationProject {
        val tracks = ensureAudioBaseTrack(project).audioTracks.map { t ->
            if (t.id == trackId) t.copy(isMuted = !t.isMuted) else t
        }
        return finalizeAudioMutation(project, tracks)
    }

    fun toggleAudioTrackSolo(project: AnimationProject, trackId: String): AnimationProject {
        val tracks = ensureAudioBaseTrack(project).audioTracks.map { t ->
            if (t.id == trackId) t.copy(isSolo = !t.isSolo) else t
        }
        return finalizeAudioMutation(project, tracks)
    }

    fun setAudioTrackVolume(project: AnimationProject, trackId: String, volume: Float): AnimationProject {
        val clamped = volume.coerceIn(0f, 2f)
        val tracks = ensureAudioBaseTrack(project).audioTracks.map { t ->
            if (t.id == trackId) t.copy(volume = clamped) else t
        }
        return finalizeAudioMutation(project, tracks)
    }

    fun setAudioTrackPan(project: AnimationProject, trackId: String, pan: Float): AnimationProject {
        val clamped = pan.coerceIn(-1f, 1f)
        val tracks = ensureAudioBaseTrack(project).audioTracks.map { t ->
            if (t.id == trackId) t.copy(pan = clamped) else t
        }
        return finalizeAudioMutation(project, tracks)
    }

    fun deleteEmptyAudioTrack(project: AnimationProject, trackId: String): AnimationProject {
        val tracks = ensureAudioBaseTrack(project).audioTracks
        if (tracks.size <= 1) return project
        val target = tracks.find { it.id == trackId } ?: return project
        if (target.clips.isNotEmpty()) return project
        val renamed = tracks.filterNot { it.id == trackId }
            .mapIndexed { idx, t -> t.copy(name = "A${idx + 1}") }
        return finalizeAudioMutation(project, renamed)
    }

    fun findAudioClip(project: AnimationProject, clipId: String?): Pair<NleAudioTrack, NleAudioClip>? {
        if (clipId.isNullOrBlank()) return null
        val tracks = project.resolvedAudioTracks()
        for (t in tracks) {
            val c = t.clips.find { it.id == clipId }
            if (c != null) return t to c
        }
        return null
    }

    fun appendAudioClip(
        project: AnimationProject,
        trackId: String?,
        clip: NleAudioClip
    ): AnimationProject {
        val base = ensureAudioBaseTrack(project)
        val tracks = base.audioTracks
        val target = tracks.find { it.id == trackId } ?: tracks.first()
        val desiredStart = if (clip.timelineStartMs >= 0L) clip.timelineStartMs else (target.clips.maxOfOrNull { it.timelineEndMs } ?: 0L)
        val freeStart = resolveNearestNonOverlappingSlot(
            others = target.clips.map { it.timelineStartMs to it.timelineEndMs },
            candidateStartMs = desiredStart,
            durationMs = clip.durationMs
        )
        val placed = clip.copy(timelineStartMs = freeStart)
        val updated = tracks.map { t ->
            if (t.id == target.id) t.copy(clips = (t.clips + placed).sortedBy { it.timelineStartMs }) else t
        }
        return finalizeAudioMutation(base, updated)
    }

    fun splitAudioClipAt(
        project: AnimationProject,
        clipId: String,
        atTimelineMs: Long
    ): Pair<AnimationProject, String?> {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project to null
        val minInside = clip.timelineStartMs + MIN_CLIP_DURATION_MS
        val maxInside = clip.timelineEndMs - MIN_CLIP_DURATION_MS
        if (minInside >= maxInside) return project to null
        val splitMs = if (atTimelineMs in minInside..maxInside) atTimelineMs else clip.timelineStartMs + clip.durationMs / 2L
        val firstDur = (splitMs - clip.timelineStartMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val secondDur = (clip.timelineEndMs - splitMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val srcAdvanceMs = (firstDur * clip.speed.coerceIn(0.25f, 4f)).roundToLong()

        val first = clip.copy(durationMs = firstDur)
        val second = clip.copy(
            id = java.util.UUID.randomUUID().toString(),
            title = if (clip.title.endsWith("_B")) clip.title else "${clip.title.substringBeforeLast('.')}_B",
            timelineStartMs = splitMs,
            durationMs = secondDur,
            sourceStartMs = clip.sourceStartMs + srcAdvanceMs
        )
        val updated = base.audioTracks.map { t ->
            if (t.id == track.id) {
                t.copy(clips = (t.clips.filterNot { it.id == clip.id } + first + second).sortedBy { it.timelineStartMs })
            } else t
        }
        return finalizeAudioMutation(base, updated) to second.id
    }

    fun trimAudioClipIn(project: AnimationProject, clipId: String, newStartMs: Long): AnimationProject {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project
        val prevEnd = track.clips
            .filter { it.id != clip.id && it.timelineEndMs <= clip.timelineStartMs + 10L }
            .maxOfOrNull { it.timelineEndMs } ?: 0L
        val maxStart = clip.timelineEndMs - MIN_CLIP_DURATION_MS
        val clampedStart = newStartMs.coerceIn(prevEnd, maxStart)
        val deltaTimelineMs = clampedStart - clip.timelineStartMs
        val srcDelta = (deltaTimelineMs * clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        val newSrcStart = (clip.sourceStartMs + srcDelta).coerceAtLeast(0L)
        val actualSrcDelta = newSrcStart - clip.sourceStartMs
        val actualTimelineDelta = (actualSrcDelta / clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        val finalStart = (clip.timelineStartMs + actualTimelineDelta).coerceIn(prevEnd, maxStart)
        val finalDur = (clip.timelineEndMs - finalStart).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val updated = clip.copy(
            timelineStartMs = finalStart,
            durationMs = finalDur,
            sourceStartMs = newSrcStart,
            fadeInMs = clip.fadeInMs.coerceAtMost(finalDur / 2L),
            fadeOutMs = clip.fadeOutMs.coerceAtMost(finalDur / 2L)
        )
        return replaceAudioClip(base, track.id, updated)
    }

    fun trimAudioClipOut(project: AnimationProject, clipId: String, newEndMs: Long): AnimationProject {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project
        val minEnd = clip.timelineStartMs + MIN_CLIP_DURATION_MS
        val nextStart = track.clips
            .filter { it.id != clip.id && it.timelineStartMs >= clip.timelineEndMs - 10L }
            .minOfOrNull { it.timelineStartMs } ?: Long.MAX_VALUE
        val maxBySource = if (clip.sourceDurationMs > clip.sourceStartMs + 100L) {
            clip.timelineStartMs + ((clip.sourceDurationMs - clip.sourceStartMs) / clip.speed.coerceIn(0.25f, 4f)).roundToLong()
        } else {
            Long.MAX_VALUE
        }
        val finalEnd = newEndMs.coerceIn(minEnd, minOf(nextStart, maxBySource).coerceAtLeast(minEnd))
        val finalDur = (finalEnd - clip.timelineStartMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
        val updated = clip.copy(
            durationMs = finalDur,
            fadeInMs = clip.fadeInMs.coerceAtMost(finalDur / 2L),
            fadeOutMs = clip.fadeOutMs.coerceAtMost(finalDur / 2L)
        )
        return replaceAudioClip(base, track.id, updated)
    }

    fun previewMoveAudioClip(
        project: AnimationProject,
        clipId: String,
        targetTrackId: String?,
        requestedStartMs: Long,
        magneticSnap: Boolean,
        playheadMs: Long,
        snapThresholdMs: Long = 160L
    ): ClipMovePreview? {
        val base = ensureAudioBaseTrack(project)
        val (srcTrack, clip) = findAudioClip(base, clipId) ?: return null
        val dstTrack = base.audioTracks.find { it.id == targetTrackId } ?: srcTrack

        val snapTargets = if (magneticSnap) {
            buildSet {
                add(0L)
                add(playheadMs.coerceAtLeast(0L))
                base.resolvedVideoTracks().flatMap { it.clips }.forEach {
                    add(it.timelineStartMs)
                    add(it.timelineEndMs)
                }
                base.audioTracks.flatMap { it.clips }.filter { it.id != clip.id }.forEach {
                    add(it.timelineStartMs)
                    add(it.timelineEndMs)
                }
            }
        } else emptySet()

        val (candidate, guideMs) = applyMagneticSnap(
            requestedStartMs = requestedStartMs,
            durationMs = clip.durationMs,
            snapTargets = snapTargets,
            magneticSnap = magneticSnap,
            snapThresholdMs = snapThresholdMs
        )
        val others = dstTrack.clips.filter { it.id != clip.id }.map { it.timelineStartMs to it.timelineEndMs }
        val placedStart = resolveNearestNonOverlappingSlot(
            others = others,
            candidateStartMs = candidate,
            durationMs = clip.durationMs
        )
        return ClipMovePreview(
            targetTrackId = dstTrack.id,
            targetTrackName = dstTrack.name,
            resolvedStartMs = placedStart,
            snapGuideMs = guideMs,
            isTargetLocked = false
        )
    }

    fun moveAudioClip(
        project: AnimationProject,
        clipId: String,
        targetTrackId: String?,
        requestedStartMs: Long,
        magneticSnap: Boolean,
        playheadMs: Long,
        snapThresholdMs: Long = 160L
    ): Pair<AnimationProject, Long?> {
        val base = ensureAudioBaseTrack(project)
        val (srcTrack, clip) = findAudioClip(base, clipId) ?: return project to null
        val preview = previewMoveAudioClip(
            project = base,
            clipId = clipId,
            targetTrackId = targetTrackId,
            requestedStartMs = requestedStartMs,
            magneticSnap = magneticSnap,
            playheadMs = playheadMs,
            snapThresholdMs = snapThresholdMs
        ) ?: return project to null

        val dstTrack = base.audioTracks.find { it.id == preview.targetTrackId } ?: srcTrack
        val moved = clip.copy(timelineStartMs = preview.resolvedStartMs)
        val updated = base.audioTracks.map { t ->
            when {
                t.id == srcTrack.id && t.id == dstTrack.id ->
                    t.copy(clips = (t.clips.filterNot { it.id == clip.id } + moved).sortedBy { it.timelineStartMs })
                t.id == srcTrack.id ->
                    t.copy(clips = t.clips.filterNot { it.id == clip.id })
                t.id == dstTrack.id ->
                    t.copy(clips = (t.clips.filterNot { it.id == clip.id } + moved).sortedBy { it.timelineStartMs })
                else -> t
            }
        }
        return finalizeAudioMutation(base, updated) to preview.snapGuideMs
    }

    fun duplicateAudioClip(project: AnimationProject, clipId: String): Pair<AnimationProject, String?> {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project to null
        val existing = track.clips.map { it.timelineStartMs to it.timelineEndMs }
        val nextSlot = resolveNearestNonOverlappingSlot(
            others = existing,
            candidateStartMs = clip.timelineEndMs,
            durationMs = clip.durationMs,
            minAllowedStartMs = clip.timelineEndMs
        )
        val cloned = clip.copy(
            id = java.util.UUID.randomUUID().toString(),
            title = formatDuplicateTitle(clip.title),
            timelineStartMs = nextSlot
        )
        val updated = base.audioTracks.map { t ->
            if (t.id == track.id) t.copy(clips = (t.clips + cloned).sortedBy { it.timelineStartMs }) else t
        }
        return finalizeAudioMutation(base, updated) to cloned.id
    }

    fun deleteAudioClip(project: AnimationProject, clipId: String, ripple: Boolean = false): AnimationProject {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project
        val remaining = track.clips.filterNot { it.id == clip.id }.map { c ->
            if (ripple && c.timelineStartMs >= clip.timelineEndMs - 10L) {
                c.copy(timelineStartMs = (c.timelineStartMs - clip.durationMs).coerceAtLeast(0L))
            } else c
        }.sortedBy { it.timelineStartMs }
        val updated = base.audioTracks.map { t ->
            if (t.id == track.id) t.copy(clips = remaining) else t
        }
        return finalizeAudioMutation(base, updated)
    }

    fun updateAudioClipParams(
        project: AnimationProject,
        clipId: String,
        gain: Float? = null,
        fadeInMs: Long? = null,
        fadeOutMs: Long? = null,
        speed: Float? = null
    ): AnimationProject {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project
        val newSpeed = (speed ?: clip.speed).coerceIn(0.25f, 4.0f)
        val newDur = if (speed != null && abs(newSpeed - clip.speed) > 0.01f) {
            val srcSpan = (clip.durationMs * clip.speed.coerceIn(0.25f, 4f)).roundToLong()
            val avail = if (clip.sourceDurationMs > clip.sourceStartMs + 50L) {
                minOf(srcSpan, clip.sourceDurationMs - clip.sourceStartMs)
            } else srcSpan
            (avail / newSpeed).roundToLong().coerceAtLeast(MIN_CLIP_DURATION_MS)
        } else {
            clip.durationMs
        }
        val updated = clip.copy(
            gain = (gain ?: clip.gain).coerceIn(0f, 2f),
            fadeInMs = (fadeInMs ?: clip.fadeInMs).coerceIn(0L, newDur / 2L),
            fadeOutMs = (fadeOutMs ?: clip.fadeOutMs).coerceIn(0L, newDur / 2L),
            speed = newSpeed,
            durationMs = newDur
        )
        return replaceAudioClip(base, track.id, updated)
    }

    fun updateAudioClipWaveform(project: AnimationProject, clipId: String, peaks: List<Float>): AnimationProject {
        val base = ensureAudioBaseTrack(project)
        val (track, clip) = findAudioClip(base, clipId) ?: return project
        return replaceAudioClip(base, track.id, clip.copy(waveformPeaks = peaks.take(256)))
    }

    fun effectiveAudioTrackGain(track: NleAudioTrack, allTracks: List<NleAudioTrack>): Float {
        if (track.isMuted) return 0f
        val anySolo = allTracks.any { it.isSolo }
        if (anySolo && !track.isSolo) return 0f
        return track.volume.coerceIn(0f, 2f)
    }

    private fun replaceAudioClip(project: AnimationProject, trackId: String, updated: NleAudioClip): AnimationProject {
        val tracks = project.audioTracks.map { t ->
            if (t.id == trackId) {
                t.copy(clips = t.clips.map { if (it.id == updated.id) updated else it }.sortedBy { it.timelineStartMs })
            } else t
        }
        return finalizeAudioMutation(project, tracks)
    }

    private fun finalizeAudioMutation(project: AnimationProject, tracks: List<NleAudioTrack>): AnimationProject {
        val safeFps = project.fps.coerceAtLeast(1)
        val maxEndMs = maxOf(
            project.resolvedVideoTracks().flatMap { it.clips }.maxOfOrNull { it.timelineEndMs } ?: 0L,
            tracks.flatMap { it.clips }.maxOfOrNull { it.timelineEndMs } ?: 0L
        )
        val neededFrames = if (maxEndMs > 0L) {
            ceil((maxEndMs * safeFps) / 1_000.0).toInt().coerceAtLeast(project.totalFrames)
        } else {
            project.totalFrames
        }
        return project.copy(
            schemaVersion = maxOf(project.schemaVersion, 3),
            totalFrames = neededFrames,
            audioTracks = tracks,
            updatedAt = System.currentTimeMillis()
        )
    }
}
