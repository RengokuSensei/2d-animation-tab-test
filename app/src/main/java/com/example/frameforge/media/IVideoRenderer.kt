package com.example.frameforge.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.VideoRotoscopingTrack
import kotlinx.coroutines.flow.StateFlow

enum class VideoPrepareState {
    IDLE,
    BUFFERING,
    READY,
    ERROR
}

data class VideoFrameSample(
    val bitmap: Bitmap?,
    val sourceTimeUs: Long,
    val state: VideoPrepareState,
    val isStaleLastValidFrame: Boolean
)

/**
 * Abstract video preview & stage-compositing boundary separating UI/effects from the underlying
 * playback engine ([com.example.frameforge.engine.RotoscopingEngine] fallback vs
 * Media3 ExoPlayer GPU surface renderer).
 */
interface IVideoRenderer {
    val prepareState: StateFlow<VideoPrepareState>
    val frameRevision: StateFlow<Long>
    val activeVideoSize: StateFlow<Pair<Int, Int>?>

    fun resolveActiveClip(
        frameIndex: Int,
        totalFrames: Int,
        track: VideoRotoscopingTrack
    ): A2VideoClip?

    fun computeSourceTimeUs(
        clip: A2VideoClip,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int
    ): Long

    fun getFrame(
        context: Context?,
        clip: A2VideoClip,
        sourceTimeUs: Long,
        syncForExport: Boolean = false
    ): VideoFrameSample

    fun renderVideoStagePiP(
        canvas: Canvas,
        docWidth: Int,
        docHeight: Int,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int,
        track: VideoRotoscopingTrack,
        context: Context? = null,
        syncForExport: Boolean = false
    )

    fun syncTimelineState(
        context: Context,
        track: VideoRotoscopingTrack,
        frameIndex: Int,
        totalFrames: Int,
        fps: Int,
        isPlaying: Boolean
    ) {}

    fun clearCache()

    fun release() = clearCache()
}
