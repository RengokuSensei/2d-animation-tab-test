package com.example.frameforge.media

import android.content.Context
import android.graphics.Bitmap
import com.example.BuildConfig
import com.example.frameforge.cinema.ColorGradingState
import com.example.frameforge.engine.DrawingEngine
import com.example.frameforge.export.ProjectStorage
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import java.io.File

/**
 * Clean boundary between StudioViewModel and underlying MP4 encoders.
 * - VIDEO projects with imported clips route through Media3 [Media3ExportEngine] when
 *   [BuildConfig.USE_MEDIA3_EXPORT] is enabled (Phase 3B-2A).
 * - Drawing-only projects and fallback paths continue through verified [com.example.frameforge.export.Mp4Encoder].
 * - DRAW projects with video underlay upgrade to frame-synced CelTimelineOverlayEffect in Phase 3B-2B.
 */
object ExportRouter {

    fun shouldUseMedia3VideoExport(
        project: AnimationProject,
        useMedia3Export: Boolean = BuildConfig.USE_MEDIA3_EXPORT
    ): Boolean {
        if (!useMedia3Export) return false
        val hasNleClips = project.resolvedVideoTracks().any { track ->
            track.isVisible && track.clips.any { it.kind == VisualClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
        }
        val hasAudioClips = project.resolvedAudioTracks().any { t ->
            t.clips.any { it.audioUri.isNotBlank() }
        }
        val hasStickers = project.resolvedVideoTracks().any { track ->
            track.isVisible && track.clips.any {
                (it.kind == VisualClipKind.DRAWING_STICKER && !it.sourceUri.isNullOrBlank()) ||
                    (it.kind == VisualClipKind.TEXT && it.textStyle != null)
            }
        }
        val hasLegacyClips = project.videoTrack.clips.any { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        if (!hasNleClips && !hasLegacyClips && !hasAudioClips && !hasStickers) return false
        return project.projectType == ProjectType.VIDEO
    }

    fun shouldUseMedia3DrawUnderlayExport(
        project: AnimationProject,
        useMedia3Export: Boolean = BuildConfig.USE_MEDIA3_EXPORT
    ): Boolean {
        if (!useMedia3Export) return false
        val hasRealClips = project.videoTrack.clips.any { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        if (!hasRealClips) return false
        return project.projectType == ProjectType.DRAW
    }

    suspend fun exportProjectToMp4(
        context: Context,
        project: AnimationProject,
        storage: ProjectStorage,
        colorGradingState: ColorGradingState,
        stickerBitmap: Bitmap? = null,
        stickerOpacity: Float = 1.0f,
        stickerFlipH: Boolean = false,
        stickerFlipV: Boolean = false,
        includeUnderlayAudio: Boolean = true,
        outputFpsMultiple: Int = 1,
        useMedia3Export: Boolean = BuildConfig.USE_MEDIA3_EXPORT,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): File? {
        val hwProfile = HardwareDiagnosticsBridge.profileFlow.value

        if (shouldUseMedia3VideoExport(project, useMedia3Export)) {
            val exportDir = File(context.cacheDir, "frameforge_exports").apply { mkdirs() }
            val outFile = File(exportDir, "frameforge_${System.currentTimeMillis()}.mp4")
            val total = project.totalFrames.coerceAtLeast(1)
            val ok = Media3ExportEngine.exportVideoProject(
                context = context,
                project = project,
                outputFile = outFile,
                hardwareProfile = hwProfile,
                stickerBitmap = stickerBitmap,
                stickerOpacity = stickerOpacity,
                stickerFlipH = stickerFlipH,
                stickerFlipV = stickerFlipV,
                onProgress = { fraction ->
                    onProgress?.invoke((fraction * total).toInt().coerceIn(0, total), total)
                }
            )
            if (ok) return outFile
        } else if (shouldUseMedia3DrawUnderlayExport(project, useMedia3Export)) {
            val exportDir = File(context.cacheDir, "frameforge_exports").apply { mkdirs() }
            val outFile = File(exportDir, "frameforge_${System.currentTimeMillis()}.mp4")
            val total = project.totalFrames.coerceAtLeast(1)
            val stats = Media3ExportEngine.exportDrawProjectWithUnderlay(
                context = context,
                project = project,
                outputFile = outFile,
                hardwareProfile = hwProfile,
                colorGradingState = colorGradingState,
                includeUnderlayAudio = includeUnderlayAudio,
                outputFpsMultiple = outputFpsMultiple,
                onProgress = { fraction ->
                    onProgress?.invoke((fraction * total).toInt().coerceIn(0, total), total)
                }
            )
            if (stats.success) return outFile
        }

        // Legacy / Drawing-only verified Mp4Encoder streaming path (also fallback when flag disabled)
        return storage.exportMp4Streaming(
            width = project.canvasWidth,
            height = project.canvasHeight,
            fps = project.fps,
            totalFrames = project.totalFrames,
            onProgress = onProgress
        ) { frameIndex ->
            DrawingEngine.compositeFrame(
                width = project.canvasWidth,
                height = project.canvasHeight,
                frameIndex = frameIndex,
                layers = project.layers,
                cels = project.cels,
                backgroundColor = project.resolvedBackgroundColorInt(),
                pdfTrack = project.pdfTrack,
                totalFrames = project.totalFrames,
                videoTrack = project.videoTrack,
                colorGradingState = colorGradingState,
                context = context,
                objectTracks = project.objectTracks,
                fps = project.fps
            )
        }
    }
}
