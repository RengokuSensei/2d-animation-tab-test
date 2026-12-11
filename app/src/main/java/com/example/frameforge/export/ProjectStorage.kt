package com.example.frameforge.export

import android.content.Context
import android.graphics.Bitmap
import com.example.frameforge.model.A2VideoClip
import com.example.frameforge.model.AnimationLayer
import com.example.frameforge.model.AnimationProject
import com.example.frameforge.model.AudioTrack
import com.example.frameforge.model.BlendModeType
import com.example.frameforge.model.Bone
import com.example.frameforge.model.BoneKeyframe
import com.example.frameforge.model.BonePose
import com.example.frameforge.model.CanvasBackgroundPreset
import com.example.frameforge.model.DrawingCel
import com.example.frameforge.model.DrawingStroke
import com.example.frameforge.model.EasingCurve
import com.example.frameforge.model.FillRect
import com.example.frameforge.model.NleAudioClip
import com.example.frameforge.model.NleAudioTrack
import com.example.frameforge.model.NleClipTransition
import com.example.frameforge.model.NleSchemaMigration
import com.example.frameforge.model.NleTransform
import com.example.frameforge.model.NleTransitionKind
import com.example.frameforge.model.NleVideoTrack
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.ObjectTransformTrack
import com.example.frameforge.model.ProjectType
import com.example.frameforge.model.SkeletonRig
import com.example.frameforge.model.StrokePoint
import com.example.frameforge.model.ToolType
import com.example.frameforge.model.TransformKeyframe
import com.example.frameforge.model.VideoPipTransform
import com.example.frameforge.model.VideoRotoscopingTrack
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.pdf.PdfDocumentTrack
import com.example.frameforge.pdf.PdfImportMode
import com.example.frameforge.pdf.PdfResolutionPreset
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class SavedProjectSummary(
    val id: String,
    val name: String,
    val projectType: ProjectType,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val aspectRatioLabel: String,
    val fps: Int,
    val totalFrames: Int,
    val backgroundPreset: CanvasBackgroundPreset,
    val backgroundColorArgb: Long,
    val updatedAt: Long,
    val clipCount: Int,
    val strokeCount: Int
)

class ProjectStorage(private val context: Context) {

    private val projectsDir = File(context.filesDir, "frameforge_projects").apply { mkdirs() }
    private val exportDir = File(context.cacheDir, "frameforge_exports").apply { mkdirs() }

    fun listSavedProjects(): List<Pair<String, String>> {
        return listProjectSummaries().map { it.id to it.name }
    }

    fun listProjectSummaries(): List<SavedProjectSummary> {
        val files = projectsDir.listFiles { _, name -> name.endsWith(".ffproj") } ?: return emptyList()
        return files.sortedByDescending { it.lastModified() }.map { file ->
            val id = file.nameWithoutExtension
            try {
                val json = JSONObject(file.readText())
                val typeStr = json.optString("projectType", ProjectType.DRAW.name)
                val pType = try { ProjectType.valueOf(typeStr) } catch (_: Exception) { ProjectType.DRAW }
                val bgStr = json.optString("backgroundPreset", CanvasBackgroundPreset.STUDIO_PAPER.name)
                val bgPreset = try {
                    CanvasBackgroundPreset.valueOf(bgStr)
                } catch (_: Exception) {
                    CanvasBackgroundPreset.STUDIO_PAPER
                }
                val vObj = json.optJSONObject("videoTrack")
                val vTracksArr = json.optJSONArray("videoTracks")
                val vTracksClips = if (vTracksArr != null) {
                    var count = 0
                    for (i in 0 until vTracksArr.length()) {
                        count += vTracksArr.optJSONObject(i)?.optJSONArray("clips")?.length() ?: 0
                    }
                    count
                } else 0
                val clipsCount = maxOf(vObj?.optJSONArray("clips")?.length() ?: 0, vTracksClips)
                val celsArr = json.optJSONArray("cels")
                var strokes = 0
                if (celsArr != null) {
                    for (i in 0 until celsArr.length()) {
                        strokes += celsArr.optJSONObject(i)?.optJSONArray("strokes")?.length() ?: 0
                    }
                }
                SavedProjectSummary(
                    id = id,
                    name = json.optString("name", "Untitled"),
                    projectType = pType,
                    canvasWidth = json.optInt("width", 1920),
                    canvasHeight = json.optInt("height", 1080),
                    aspectRatioLabel = json.optString("aspectRatioLabel", "16:9"),
                    fps = json.optInt("fps", 24),
                    totalFrames = json.optInt("totalFrames", 24),
                    backgroundPreset = bgPreset,
                    backgroundColorArgb = json.optLong("backgroundColorArgb", bgPreset.colorArgb),
                    updatedAt = json.optLong("updatedAt", file.lastModified()),
                    clipCount = clipsCount,
                    strokeCount = strokes
                )
            } catch (_: Exception) {
                SavedProjectSummary(
                    id = id,
                    name = file.nameWithoutExtension,
                    projectType = ProjectType.DRAW,
                    canvasWidth = 1920,
                    canvasHeight = 1080,
                    aspectRatioLabel = "16:9",
                    fps = 24,
                    totalFrames = 24,
                    backgroundPreset = CanvasBackgroundPreset.STUDIO_PAPER,
                    backgroundColorArgb = CanvasBackgroundPreset.STUDIO_PAPER.colorArgb,
                    updatedAt = file.lastModified(),
                    clipCount = 0,
                    strokeCount = 0
                )
            }
        }
    }

    fun saveProject(project: AnimationProject): Boolean {
        return try {
            val targetFile = File(projectsDir, "${project.id}.ffproj")
            val tmpFile = File(projectsDir, "${project.id}.ffproj.tmp")
            val json = serializeProject(project)
            tmpFile.writeText(json.toString())
            if (targetFile.exists()) targetFile.delete()
            tmpFile.renameTo(targetFile) || run {
                targetFile.writeText(json.toString())
                tmpFile.delete()
                true
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun loadProject(projectId: String): AnimationProject? {
        return try {
            val file = File(projectsDir, "$projectId.ffproj")
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            deserializeProject(json)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun deleteProject(projectId: String): Boolean {
        ProjectMediaStore.deleteProjectMedia(context, projectId)
        val file = File(projectsDir, "$projectId.ffproj")
        return if (file.exists()) file.delete() else true
    }

    fun exportGif(frames: List<Bitmap>, fps: Int, loop: Boolean = true): File? {
        if (frames.isEmpty()) return null
        return exportGifStreaming(
            totalFrames = frames.size,
            fps = fps,
            loop = loop,
            recycleAfterFrame = false
        ) { index -> frames.getOrNull(index) }
    }

    fun exportGifStreaming(
        totalFrames: Int,
        fps: Int,
        loop: Boolean = true,
        recycleAfterFrame: Boolean = true,
        frameProvider: (Int) -> Bitmap?
    ): File? {
        if (totalFrames <= 0) return null
        return try {
            val encoder = GifEncoder()
            var started = false
            for (i in 0 until totalFrames) {
                val bmp = frameProvider(i) ?: continue
                if (!started) {
                    encoder.start(bmp.width, bmp.height, fps, loop)
                    started = true
                }
                encoder.addFrame(bmp)
                if (recycleAfterFrame && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
            if (!started) return null
            val gifBytes = encoder.finish()
            val outFile = File(exportDir, "animation_${System.currentTimeMillis()}.gif")
            FileOutputStream(outFile).use { it.write(gifBytes) }
            outFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun exportFrameSvg(project: AnimationProject, frameIndex: Int, includeBg: Boolean = true): File? {
        return try {
            val outFile = File(exportDir, "frame_${frameIndex + 1}_${System.currentTimeMillis()}.svg")
            val w = project.canvasWidth
            val h = project.canvasHeight
            val celsByLayer = project.cels.filter { it.frameIndex == frameIndex }.associateBy { it.layerId }

            val svg = buildString {
                appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
                appendLine("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $w $h" width="$w" height="$h">""")
                if (includeBg && !project.backgroundPreset.isTransparent) {
                    val bgHex = String.format("#%06X", project.resolvedBackgroundColorInt() and 0xFFFFFF)
                    appendLine("""  <rect x="0" y="0" width="$w" height="$h" fill="$bgHex" />""")
                }
                project.layers.filter { it.isVisible }.forEach { layer ->
                    val cel = celsByLayer[layer.id] ?: return@forEach
                    appendLine("""  <g id="${layer.id}" opacity="${layer.opacity}">""")
                    cel.strokes.forEach { stroke ->
                        if (stroke.toolType == ToolType.ERASER || stroke.toolType == ToolType.SOFT_ERASER) return@forEach
                        val hex = String.format("#%06X", stroke.colorArgb and 0xFFFFFF)
                        if (stroke.toolType == ToolType.FILL && stroke.fillRects.isNotEmpty()) {
                            val d = stroke.fillRects.joinToString(" ") { r ->
                                val rw = (r.right - r.left).coerceAtLeast(1)
                                val rh = (r.bottom - r.top).coerceAtLeast(1)
                                "M${r.left} ${r.top}h${rw}v${rh}h-${rw}Z"
                            }
                            appendLine(
                                """    <path d="$d" fill="$hex" fill-opacity="${stroke.opacity}" stroke="none" />"""
                            )
                            return@forEach
                        }
                        if (stroke.points.isEmpty()) return@forEach
                        val d = stroke.points.mapIndexed { idx, pt ->
                            val cmd = if (idx == 0) "M" else "L"
                            "$cmd${"%.2f".format(pt.x)} ${"%.2f".format(pt.y)}"
                        }.joinToString(" ")
                        appendLine(
                            """    <path d="$d" fill="none" stroke="$hex" stroke-width="${stroke.size}" stroke-linecap="round" stroke-linejoin="round" stroke-opacity="${stroke.opacity}" />"""
                        )
                    }
                    appendLine("  </g>")
                }
                appendLine("</svg>")
            }
            outFile.writeText(svg)
            outFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun exportMp4(frames: List<Bitmap>, fps: Int): File? {
        if (frames.isEmpty()) return null
        return try {
            val outFile = File(exportDir, "animation_${System.currentTimeMillis()}.mp4")
            val encoder = Mp4Encoder()
            val success = encoder.encodeFramesToMp4(frames, outFile, fps)
            if (success && outFile.exists() && outFile.length() > 0) outFile else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun exportMp4Streaming(
        width: Int,
        height: Int,
        fps: Int,
        totalFrames: Int,
        onProgress: ((currentFrame: Int, totalFrames: Int) -> Unit)? = null,
        frameProvider: (frameIndex: Int) -> Bitmap?
    ): File? {
        if (totalFrames <= 0) return null
        return try {
            val outFile = File(exportDir, "frameforge_${System.currentTimeMillis()}.mp4")
            val encoder = Mp4Encoder()
            val success = encoder.encodeStreamingMp4(
                outputFile = outFile,
                width = width,
                height = height,
                totalFrames = totalFrames,
                fps = fps,
                frameProvider = { index ->
                    onProgress?.invoke(index + 1, totalFrames)
                    frameProvider(index)
                }
            )
            if (success && outFile.exists() && outFile.length() > 0) outFile else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun publishToGallery(file: File): android.net.Uri? {
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/FrameForge")
                put(android.provider.MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null

        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                values.clear()
                values.put(android.provider.MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return uri
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    fun exportPngSequence(frames: List<Bitmap>): List<File> {
        val result = mutableListOf<File>()
        val batchDir = File(exportDir, "seq_${System.currentTimeMillis()}").apply { mkdirs() }
        frames.forEachIndexed { index, bitmap ->
            val f = File(batchDir, "frame_%04d.png".format(index + 1))
            FileOutputStream(f).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            result.add(f)
        }
        return result
    }

    fun exportPngSequenceStreaming(
        totalFrames: Int,
        frameProvider: (frameIndex: Int) -> Bitmap?
    ): List<File> {
        val result = mutableListOf<File>()
        val batchDir = File(exportDir, "seq_${System.currentTimeMillis()}").apply { mkdirs() }
        for (index in 0 until totalFrames) {
            val bitmap = frameProvider(index) ?: continue
            val f = File(batchDir, "frame_%04d.png".format(index + 1))
            FileOutputStream(f).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            bitmap.recycle()
            result.add(f)
        }
        return result
    }

    fun exportSingleFramePng(bitmap: Bitmap, filename: String = "frame_${System.currentTimeMillis()}.png"): File? {
        return try {
            val file = File(exportDir, filename)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun exportSingleFrameJpg(bitmap: Bitmap, filename: String = "frame_${System.currentTimeMillis()}.jpg"): File? {
        return try {
            val file = File(exportDir, filename)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun publishImageToGallery(file: File, mimeType: String = "image/png"): android.net.Uri? {
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FrameForge")
                put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                values.clear()
                values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return uri
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    // --- COMPLETE JSON SERIALIZATION ---

    internal fun serializeProject(p: AnimationProject): JSONObject {
        val root = JSONObject()
        val effectiveSchema = if (p.videoTracks.isNotEmpty() || p.audioTracks.isNotEmpty() || p.schemaVersion >= 3) {
            p.schemaVersion.coerceAtLeast(3)
        } else {
            p.schemaVersion.coerceAtLeast(2)
        }
        root.put("schemaVersion", effectiveSchema)
        root.put("projectType", p.projectType.name)
        root.put("id", p.id)
        root.put("name", p.name)
        root.put("aspectRatioLabel", p.aspectRatioLabel)
        root.put("width", p.canvasWidth)
        root.put("height", p.canvasHeight)
        root.put("fps", p.fps)
        root.put("totalFrames", p.totalFrames)
        root.put("backgroundPreset", p.backgroundPreset.name)
        root.put("backgroundColorArgb", p.backgroundColorArgb)
        root.put("createdAt", p.createdAt)
        root.put("updatedAt", System.currentTimeMillis())

        // Layers (all 2.5D & blend properties preserved)
        val layersArr = JSONArray()
        p.layers.forEach { layer ->
            val lObj = JSONObject()
            lObj.put("id", layer.id)
            lObj.put("name", layer.name)
            lObj.put("isVisible", layer.isVisible)
            lObj.put("isLocked", layer.isLocked)
            lObj.put("isAlphaLocked", layer.isAlphaLocked)
            lObj.put("opacity", layer.opacity.toDouble())
            lObj.put("blendMode", layer.blendMode.name)
            lObj.put("onionSkinEnabled", layer.onionSkinEnabled)
            lObj.put("onionSkinPinned", layer.onionSkinPinned)
            lObj.put("posZ", layer.posZ.toDouble())
            lObj.put("rotX", layer.rotX.toDouble())
            lObj.put("rotY", layer.rotY.toDouble())
            lObj.put("autoScaleComp", layer.autoScaleComp)
            lObj.put("offsetX", layer.offsetX.toDouble())
            lObj.put("offsetY", layer.offsetY.toDouble())
            lObj.put("scale", layer.scale.toDouble())
            layersArr.put(lObj)
        }
        root.put("layers", layersArr)

        // Cels
        val celsArr = JSONArray()
        p.cels.forEach { cel ->
            val cObj = JSONObject()
            cObj.put("id", cel.id)
            cObj.put("frameIndex", cel.frameIndex)
            cObj.put("layerId", cel.layerId)
            cObj.put("holdDuration", cel.holdDuration)
            cObj.put("isKeyframe", cel.isKeyframe)

            val strokesArr = JSONArray()
            cel.strokes.forEach { stroke ->
                val sObj = JSONObject()
                sObj.put("id", stroke.id)
                sObj.put("color", stroke.colorArgb)
                sObj.put("tool", stroke.toolType.name)
                sObj.put("size", stroke.size.toDouble())
                sObj.put("opacity", stroke.opacity.toDouble())
                sObj.put("smoothing", stroke.smoothing.toDouble())
                sObj.put("isSmudge", stroke.isSmudge)
                if (stroke.isAlphaClipped) {
                    sObj.put("alphaClipped", true)
                }
                if (stroke.fillRects.isNotEmpty()) {
                    val fArr = JSONArray()
                    stroke.fillRects.forEach { fr ->
                        fArr.put(fr.left)
                        fArr.put(fr.top)
                        fArr.put(fr.right)
                        fArr.put(fr.bottom)
                    }
                    sObj.put("fillRects", fArr)
                }

                val ptsArr = JSONArray()
                stroke.points.forEach { pt ->
                    val pObj = JSONObject()
                    pObj.put("x", pt.x.toDouble())
                    pObj.put("y", pt.y.toDouble())
                    pObj.put("p", pt.pressure.toDouble())
                    pObj.put("t", pt.tiltDeg.toDouble())
                    ptsArr.put(pObj)
                }
                sObj.put("points", ptsArr)
                strokesArr.put(sObj)
            }
            cObj.put("strokes", strokesArr)
            celsArr.put(cObj)
        }
        root.put("cels", celsArr)

        // Skeleton & Keyframes
        val rigObj = JSONObject()
        rigObj.put("id", p.boneRig.id)
        rigObj.put("rootId", p.boneRig.rootBoneId)
        rigObj.put("rootX", p.boneRig.rootBaseX.toDouble())
        rigObj.put("rootY", p.boneRig.rootBaseY.toDouble())
        val bonesArr = JSONArray()
        p.boneRig.bones.forEach { b ->
            bonesArr.put(JSONObject().apply {
                put("id", b.id)
                put("name", b.name)
                put("parentId", b.parentId ?: "")
                put("length", b.length.toDouble())
                put("angle", b.localAngleDeg.toDouble())
                put("color", b.colorArgb)
            })
        }
        rigObj.put("bones", bonesArr)
        root.put("boneRig", rigObj)

        val kfArr = JSONArray()
        p.boneKeyframes.forEach { kf ->
            val anglesObj = JSONObject()
            kf.pose.boneAnglesDeg.forEach { (k, v) -> anglesObj.put(k, v.toDouble()) }
            kfArr.put(JSONObject().apply {
                put("frame", kf.frameIndex)
                put("angles", anglesObj)
                put("rootX", kf.pose.rootX.toDouble())
                put("rootY", kf.pose.rootY.toDouble())
            })
        }
        root.put("boneKeyframes", kfArr)

        // Video Track & Clips
        val vTrackObj = JSONObject().apply {
            put("isEnabled", p.videoTrack.isEnabled)
            put("videoTitle", p.videoTrack.videoTitle)
            put("opacity", p.videoTrack.opacity.toDouble())
            put("isUnderlay", p.videoTrack.isUnderlay)
            put("totalVideoFrames", p.videoTrack.totalVideoFrames)
            put("frameOffset", p.videoTrack.frameOffset)
            put("selectedClipId", p.videoTrack.selectedClipId ?: "")
            put("pipTransform", JSONObject().apply {
                put("x", p.videoTrack.pipTransform.x.toDouble())
                put("y", p.videoTrack.pipTransform.y.toDouble())
                put("width", p.videoTrack.pipTransform.width.toDouble())
                put("height", p.videoTrack.pipTransform.height.toDouble())
                put("rotation", p.videoTrack.pipTransform.rotation.toDouble())
                put("isVisible", p.videoTrack.pipTransform.isVisible)
                put("isUnderlayMode", p.videoTrack.pipTransform.isUnderlayMode)
            })
            val clipsArr = JSONArray()
            p.videoTrack.clips.forEach { clip ->
                clipsArr.put(JSONObject().apply {
                    put("id", clip.id)
                    put("title", clip.title)
                    put("startPct", clip.startPct.toDouble())
                    put("endPct", clip.endPct.toDouble())
                    put("sourceStartMs", clip.sourceStartMs)
                    put("sourceDurationMs", clip.sourceDurationMs)
                    put("speed", clip.speed.toDouble())
                    put("colorHex", clip.colorHex)
                    put("isCustomVideo", clip.isCustomVideo)
                    put("videoUri", clip.videoUri ?: "")
                })
            }
            put("clips", clipsArr)
        }
        root.put("videoTrack", vTrackObj)

        // Audio Track
        root.put("audioTrack", JSONObject().apply {
            put("isEnabled", p.audioTrack.isEnabled)
            put("title", p.audioTrack.title)
            put("durationSeconds", p.audioTrack.durationSeconds.toDouble())
            put("volume", p.audioTrack.volume.toDouble())
            put("isMuted", p.audioTrack.isMuted)
        })

        // PDF Track
        root.put("pdfTrack", JSONObject().apply {
            put("isEnabled", p.pdfTrack.isEnabled)
            put("documentTitle", p.pdfTrack.documentTitle)
            put("totalDocumentPages", p.pdfTrack.totalDocumentPages)
            put("importMode", p.pdfTrack.importMode.name)
            put("holdFramesPerPage", p.pdfTrack.holdFramesPerPage)
            put("removeWhiteBackground", p.pdfTrack.removeWhiteBackground)
            put("invertColors", p.pdfTrack.invertColors)
            put("opacity", p.pdfTrack.opacity.toDouble())
            put("isUnderlay", p.pdfTrack.isUnderlay)
            put("isPaintDirectlyOnPdf", p.pdfTrack.isPaintDirectlyOnPdf)
            put("stitchedScrollDurationFrames", p.pdfTrack.stitchedScrollDurationFrames)
            put("resolutionPreset", p.pdfTrack.resolutionPreset.name)
            put("cacheSessionId", p.pdfTrack.cacheSessionId)
            val pagesArr = JSONArray()
            p.pdfTrack.pageIndices.forEach { pagesArr.put(it) }
            put("pageIndices", pagesArr)
        })

        // Object Keyframe Tracks
        val objArr = JSONArray()
        p.objectTracks.forEach { track ->
            val trackKfs = JSONArray()
            track.keyframes.forEach { k ->
                trackKfs.put(JSONObject().apply {
                    put("frameIndex", k.frameIndex)
                    put("tx", k.translationX.toDouble())
                    put("ty", k.translationY.toDouble())
                    put("rot", k.rotationDeg.toDouble())
                    put("sx", k.scaleX.toDouble())
                    put("sy", k.scaleY.toDouble())
                    put("opacity", k.opacity.toDouble())
                    put("easing", k.easing.name)
                })
            }
            objArr.put(JSONObject().apply {
                put("objectId", track.objectId)
                put("objectName", track.objectName)
                put("keyframes", trackKfs)
            })
        }
        root.put("objectTracks", objArr)

        // Schema v3+ Multi-Track Visual Tracks (V1..Vn)
        if (p.videoTracks.isNotEmpty()) {
            root.put("videoTracks", serializeVideoTracksArray(p.videoTracks))
        }

        // Schema v3 Multi-Track Audio Tracks (A1..An)
        if (p.audioTracks.isNotEmpty()) {
            val aTracksArr = JSONArray()
            p.audioTracks.forEach { track ->
                val aClipsArr = JSONArray()
                track.clips.forEach { clip ->
                    val peaksArr = JSONArray()
                    clip.waveformPeaks.take(256).forEach { peaksArr.put(it.toDouble()) }
                    aClipsArr.put(JSONObject().apply {
                        put("id", clip.id)
                        put("title", clip.title)
                        put("audioUri", clip.audioUri)
                        put("timelineStartMs", clip.timelineStartMs)
                        put("durationMs", clip.durationMs)
                        put("sourceStartMs", clip.sourceStartMs)
                        put("sourceDurationMs", clip.sourceDurationMs)
                        put("speed", clip.speed.toDouble())
                        put("gain", clip.gain.toDouble())
                        put("fadeInMs", clip.fadeInMs)
                        put("fadeOutMs", clip.fadeOutMs)
                        put("isVoiceover", clip.isVoiceover)
                        put("waveformPeaks", peaksArr)
                        clip.inTransition?.let { tr ->
                            put("inTransition", serializeTransition(tr))
                        }
                    })
                }
                aTracksArr.put(JSONObject().apply {
                    put("id", track.id)
                    put("name", track.name)
                    put("isMuted", track.isMuted)
                    put("isSolo", track.isSolo)
                    put("volume", track.volume.toDouble())
                    put("pan", track.pan.toDouble())
                    put("clips", aClipsArr)
                })
            }
            root.put("audioTracks", aTracksArr)
        }

        return root
    }

    internal fun deserializeProject(json: JSONObject): AnimationProject {
        val schemaVersion = json.optInt("schemaVersion", 1)
        val typeName = json.optString("projectType", ProjectType.DRAW.name)
        val projectType = try { ProjectType.valueOf(typeName) } catch (_: Exception) { ProjectType.DRAW }
        val id = json.getString("id")
        val name = json.optString("name", "Untitled")
        val aspectRatioLabel = json.optString("aspectRatioLabel", "16:9")
        val width = json.optInt("width", 1920)
        val height = json.optInt("height", 1080)
        val fps = json.optInt("fps", 24)
        val totalFrames = json.optInt("totalFrames", 24)
        val bgName = json.optString("backgroundPreset", CanvasBackgroundPreset.STUDIO_PAPER.name)
        val bgPreset = try {
            CanvasBackgroundPreset.valueOf(bgName)
        } catch (_: Exception) {
            CanvasBackgroundPreset.STUDIO_PAPER
        }
        val bgColorArgb = json.optLong("backgroundColorArgb", bgPreset.colorArgb)
        val createdAt = json.optLong("createdAt", System.currentTimeMillis())

        val layers = mutableListOf<AnimationLayer>()
        val layersArr = json.optJSONArray("layers")
        if (layersArr != null) {
            for (i in 0 until layersArr.length()) {
                val l = layersArr.getJSONObject(i)
                val blendName = l.optString("blendMode", BlendModeType.NORMAL.name)
                val blend = try { BlendModeType.valueOf(blendName) } catch (_: Exception) { BlendModeType.NORMAL }
                layers.add(
                    AnimationLayer(
                        id = l.getString("id"),
                        name = l.getString("name"),
                        isVisible = l.optBoolean("isVisible", true),
                        isLocked = l.optBoolean("isLocked", false),
                        isAlphaLocked = l.optBoolean("isAlphaLocked", false),
                        opacity = l.optDouble("opacity", 1.0).toFloat(),
                        blendMode = blend,
                        onionSkinEnabled = l.optBoolean("onionSkinEnabled", true),
                        posZ = l.optDouble("posZ", 0.0).toFloat(),
                        rotX = l.optDouble("rotX", 0.0).toFloat(),
                        rotY = l.optDouble("rotY", 0.0).toFloat(),
                        autoScaleComp = l.optBoolean("autoScaleComp", true),
                        onionSkinPinned = l.optBoolean("onionSkinPinned", false),
                        offsetX = l.optDouble("offsetX", 0.0).toFloat(),
                        offsetY = l.optDouble("offsetY", 0.0).toFloat(),
                        scale = l.optDouble("scale", 1.0).toFloat()
                    )
                )
            }
        }

        val cels = mutableListOf<DrawingCel>()
        val celsArr = json.optJSONArray("cels")
        if (celsArr != null) {
            for (i in 0 until celsArr.length()) {
                val c = celsArr.getJSONObject(i)
                val strokes = mutableListOf<DrawingStroke>()
                val sArr = c.optJSONArray("strokes")
                if (sArr != null) {
                    for (j in 0 until sArr.length()) {
                        val s = sArr.getJSONObject(j)
                        val toolName = s.optString("tool", "PEN")
                        val tool = try { ToolType.valueOf(toolName) } catch (_: Exception) { ToolType.PEN }
                        val pts = mutableListOf<StrokePoint>()
                        val pArr = s.optJSONArray("points")
                        if (pArr != null) {
                            for (k in 0 until pArr.length()) {
                                val p = pArr.getJSONObject(k)
                                pts.add(
                                    StrokePoint(
                                        x = p.getDouble("x").toFloat(),
                                        y = p.getDouble("y").toFloat(),
                                        pressure = p.optDouble("p", 1.0).toFloat(),
                                        tiltDeg = p.optDouble("t", 0.0).toFloat()
                                    )
                                )
                            }
                        }
                        val fillRects = mutableListOf<FillRect>()
                        val fArr = s.optJSONArray("fillRects")
                        if (fArr != null) {
                            var idx = 0
                            while (idx + 3 < fArr.length()) {
                                fillRects.add(
                                    FillRect(
                                        left = fArr.getInt(idx),
                                        top = fArr.getInt(idx + 1),
                                        right = fArr.getInt(idx + 2),
                                        bottom = fArr.getInt(idx + 3)
                                    )
                                )
                                idx += 4
                            }
                        }
                        strokes.add(
                            DrawingStroke(
                                id = s.optString("id", java.util.UUID.randomUUID().toString()),
                                points = pts,
                                colorArgb = s.getInt("color"),
                                toolType = tool,
                                size = s.getDouble("size").toFloat(),
                                opacity = s.optDouble("opacity", 1.0).toFloat(),
                                smoothing = s.optDouble("smoothing", 0.5).toFloat(),
                                isSmudge = s.optBoolean("isSmudge", false),
                                isAlphaClipped = s.optBoolean("alphaClipped", false),
                                fillRects = fillRects
                            )
                        )
                    }
                }
                cels.add(
                    DrawingCel(
                        id = c.getString("id"),
                        frameIndex = c.getInt("frameIndex"),
                        layerId = c.getString("layerId"),
                        strokes = strokes,
                        holdDuration = c.optInt("holdDuration", 1),
                        isKeyframe = c.optBoolean("isKeyframe", true)
                    )
                )
            }
        }

        val rig = if (json.has("boneRig")) {
            val rObj = json.getJSONObject("boneRig")
            val bones = mutableListOf<Bone>()
            val bArr = rObj.optJSONArray("bones")
            if (bArr != null) {
                for (i in 0 until bArr.length()) {
                    val b = bArr.getJSONObject(i)
                    val parent = b.optString("parentId")
                    bones.add(
                        Bone(
                            id = b.getString("id"),
                            name = b.getString("name"),
                            parentId = if (parent.isEmpty()) null else parent,
                            length = b.getDouble("length").toFloat(),
                            localAngleDeg = b.optDouble("angle", 0.0).toFloat(),
                            colorArgb = b.optInt("color", 0xFFFF9800.toInt())
                        )
                    )
                }
            }
            SkeletonRig(
                id = rObj.optString("id", java.util.UUID.randomUUID().toString()),
                rootBoneId = rObj.optString("rootId", "bone_hips"),
                bones = if (bones.isNotEmpty()) bones else SkeletonRig.createDefaultBiped().bones,
                rootBaseX = rObj.optDouble("rootX", 640.0).toFloat(),
                rootBaseY = rObj.optDouble("rootY", 360.0).toFloat()
            )
        } else {
            SkeletonRig.createDefaultBiped()
        }

        val boneKeyframes = mutableListOf<BoneKeyframe>()
        val kfArr = json.optJSONArray("boneKeyframes")
        if (kfArr != null) {
            for (i in 0 until kfArr.length()) {
                val kObj = kfArr.getJSONObject(i)
                val frame = kObj.getInt("frame")
                val angles = mutableMapOf<String, Float>()
                val aObj = kObj.optJSONObject("angles")
                if (aObj != null) {
                    val keys = aObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        angles[key] = aObj.getDouble(key).toFloat()
                    }
                }
                boneKeyframes.add(
                    BoneKeyframe(
                        frameIndex = frame,
                        pose = BonePose(
                            boneAnglesDeg = angles,
                            rootX = kObj.optDouble("rootX", 0.0).toFloat(),
                            rootY = kObj.optDouble("rootY", 0.0).toFloat()
                        )
                    )
                )
            }
        }

        val videoTrack = json.optJSONObject("videoTrack")?.let { vObj ->
            val pipObj = vObj.optJSONObject("pipTransform")
            val pip = if (pipObj != null) {
                VideoPipTransform(
                    x = pipObj.optDouble("x", 36.0).toFloat(),
                    y = pipObj.optDouble("y", 36.0).toFloat(),
                    width = pipObj.optDouble("width", 380.0).toFloat(),
                    height = pipObj.optDouble("height", 214.0).toFloat(),
                    rotation = pipObj.optDouble("rotation", 0.0).toFloat(),
                    isVisible = pipObj.optBoolean("isVisible", true),
                    isUnderlayMode = pipObj.optBoolean("isUnderlayMode", false)
                )
            } else VideoPipTransform()

            val clips = mutableListOf<A2VideoClip>()
            val clipsArr = vObj.optJSONArray("clips")
            if (clipsArr != null) {
                for (i in 0 until clipsArr.length()) {
                    val cObj = clipsArr.getJSONObject(i)
                    val uri = cObj.optString("videoUri", "")
                    clips.add(
                        A2VideoClip(
                            id = cObj.optString("id", java.util.UUID.randomUUID().toString()),
                            title = cObj.optString("title", "video_clip.mp4"),
                            startPct = cObj.optDouble("startPct", 0.0).toFloat(),
                            endPct = cObj.optDouble("endPct", 100.0).toFloat(),
                            sourceStartMs = cObj.optLong("sourceStartMs", 0L),
                            sourceDurationMs = cObj.optLong("sourceDurationMs", 0L),
                            speed = cObj.optDouble("speed", 1.0).toFloat(),
                            colorHex = cObj.optLong("colorHex", 0xFF0EA5E9),
                            isCustomVideo = cObj.optBoolean("isCustomVideo", false),
                            videoUri = uri.ifEmpty { null }
                        )
                    )
                }
            }
            val selId = vObj.optString("selectedClipId", "")
            VideoRotoscopingTrack(
                isEnabled = vObj.optBoolean("isEnabled", false),
                videoTitle = vObj.optString("videoTitle", "Video Reference Track"),
                opacity = vObj.optDouble("opacity", 0.85).toFloat(),
                isUnderlay = vObj.optBoolean("isUnderlay", true),
                totalVideoFrames = vObj.optInt("totalVideoFrames", 48),
                frameOffset = vObj.optInt("frameOffset", 0),
                clips = clips,
                selectedClipId = selId.ifEmpty { null },
                pipTransform = pip
            )
        } ?: VideoRotoscopingTrack()

        val audioTrack = json.optJSONObject("audioTrack")?.let { aObj ->
            AudioTrack(
                isEnabled = aObj.optBoolean("isEnabled", false),
                title = aObj.optString("title", "Audio Track"),
                durationSeconds = aObj.optDouble("durationSeconds", 12.0).toFloat(),
                volume = aObj.optDouble("volume", 0.85).toFloat(),
                isMuted = aObj.optBoolean("isMuted", false),
                waveformPeaks = emptyList()
            )
        } ?: AudioTrack(isEnabled = false, waveformPeaks = emptyList())

        val pdfTrack = json.optJSONObject("pdfTrack")?.let { pObj ->
            val modeName = pObj.optString("importMode", PdfImportMode.SEQUENTIAL_CELS.name)
            val mode = try { PdfImportMode.valueOf(modeName) } catch (_: Exception) { PdfImportMode.SEQUENTIAL_CELS }
            val presetName = pObj.optString("resolutionPreset", PdfResolutionPreset.STANDARD_1080P.name)
            val preset = try { PdfResolutionPreset.valueOf(presetName) } catch (_: Exception) { PdfResolutionPreset.STANDARD_1080P }
            val pages = mutableListOf<Int>()
            val pagesArr = pObj.optJSONArray("pageIndices")
            if (pagesArr != null) {
                for (i in 0 until pagesArr.length()) {
                    pages.add(pagesArr.getInt(i))
                }
            }
            PdfDocumentTrack(
                isEnabled = pObj.optBoolean("isEnabled", false),
                documentTitle = pObj.optString("documentTitle", ""),
                totalDocumentPages = pObj.optInt("totalDocumentPages", 0),
                importMode = mode,
                pageIndices = pages,
                holdFramesPerPage = pObj.optInt("holdFramesPerPage", 24),
                removeWhiteBackground = pObj.optBoolean("removeWhiteBackground", false),
                invertColors = pObj.optBoolean("invertColors", false),
                opacity = pObj.optDouble("opacity", 1.0).toFloat(),
                isUnderlay = pObj.optBoolean("isUnderlay", true),
                isPaintDirectlyOnPdf = pObj.optBoolean("isPaintDirectlyOnPdf", false),
                stitchedScrollDurationFrames = pObj.optInt("stitchedScrollDurationFrames", 96),
                resolutionPreset = preset,
                cacheSessionId = pObj.optString("cacheSessionId", java.util.UUID.randomUUID().toString())
            )
        } ?: PdfDocumentTrack()

        val objectTracks = mutableListOf<ObjectTransformTrack>()
        val objArr = json.optJSONArray("objectTracks")
        if (objArr != null) {
            for (i in 0 until objArr.length()) {
                val o = objArr.getJSONObject(i)
                val kfs = mutableListOf<TransformKeyframe>()
                val kArr = o.optJSONArray("keyframes")
                if (kArr != null) {
                    for (j in 0 until kArr.length()) {
                        val k = kArr.getJSONObject(j)
                        val easingName = k.optString("easing", EasingCurve.EASE_IN_OUT.name)
                        val easing = try { EasingCurve.valueOf(easingName) } catch (_: Exception) { EasingCurve.EASE_IN_OUT }
                        kfs.add(
                            TransformKeyframe(
                                frameIndex = k.getInt("frameIndex"),
                                translationX = k.optDouble("tx", 0.0).toFloat(),
                                translationY = k.optDouble("ty", 0.0).toFloat(),
                                rotationDeg = k.optDouble("rot", 0.0).toFloat(),
                                scaleX = k.optDouble("sx", 1.0).toFloat(),
                                scaleY = k.optDouble("sy", 1.0).toFloat(),
                                opacity = k.optDouble("opacity", 1.0).toFloat(),
                                easing = easing
                            )
                        )
                    }
                }
                objectTracks.add(
                    ObjectTransformTrack(
                        objectId = o.getString("objectId"),
                        objectName = o.optString("objectName", ""),
                        keyframes = kfs
                    )
                )
            }
        }

        val videoTracks = mutableListOf<NleVideoTrack>()
        val vTracksArr = json.optJSONArray("videoTracks")
        if (vTracksArr != null) {
            videoTracks.addAll(deserializeVideoTracksArray(vTracksArr))
        } else {
            videoTracks.addAll(
                NleSchemaMigration.migrateLegacyVideoTrack(
                    legacyTrack = videoTrack,
                    projectType = projectType,
                    totalFrames = totalFrames,
                    fps = fps
                )
            )
        }

        val audioTracks = mutableListOf<NleAudioTrack>()
        val aTracksArr = json.optJSONArray("audioTracks")
        if (aTracksArr != null) {
            for (i in 0 until aTracksArr.length()) {
                val tObj = aTracksArr.getJSONObject(i)
                val parsedClips = mutableListOf<NleAudioClip>()
                val acArr = tObj.optJSONArray("clips")
                if (acArr != null) {
                    for (j in 0 until acArr.length()) {
                        val cObj = acArr.getJSONObject(j)
                        val peaksArr = cObj.optJSONArray("waveformPeaks")
                        val peaks = mutableListOf<Float>()
                        if (peaksArr != null) {
                            val lim = minOf(peaksArr.length(), 256)
                            for (pIdx in 0 until lim) {
                                peaks.add(peaksArr.optDouble(pIdx, 0.0).toFloat().coerceIn(0f, 1f))
                            }
                        }
                        parsedClips.add(
                            NleAudioClip(
                                id = cObj.optString("id", java.util.UUID.randomUUID().toString()),
                                title = cObj.optString("title", "Audio Clip"),
                                audioUri = cObj.optString("audioUri", ""),
                                timelineStartMs = cObj.optLong("timelineStartMs", 0L),
                                durationMs = cObj.optLong("durationMs", 2_000L),
                                sourceStartMs = cObj.optLong("sourceStartMs", 0L),
                                sourceDurationMs = cObj.optLong("sourceDurationMs", 0L),
                                speed = cObj.optDouble("speed", 1.0).toFloat(),
                                gain = cObj.optDouble("gain", 1.0).toFloat(),
                                fadeInMs = cObj.optLong("fadeInMs", 0L),
                                fadeOutMs = cObj.optLong("fadeOutMs", 0L),
                                isVoiceover = cObj.optBoolean("isVoiceover", false),
                                waveformPeaks = peaks,
                                inTransition = deserializeTransition(cObj.optJSONObject("inTransition"))
                            )
                        )
                    }
                }
                audioTracks.add(
                    NleAudioTrack(
                        id = tObj.optString("id", "track_a${i + 1}"),
                        name = tObj.optString("name", "A${i + 1}"),
                        isMuted = tObj.optBoolean("isMuted", false),
                        isSolo = tObj.optBoolean("isSolo", false),
                        volume = tObj.optDouble("volume", 1.0).toFloat(),
                        pan = tObj.optDouble("pan", 0.0).toFloat(),
                        clips = parsedClips
                    )
                )
            }
        } else if (projectType == ProjectType.VIDEO && schemaVersion >= 3) {
            audioTracks.add(NleAudioTrack(id = "track_a1", name = "A1"))
        }

        return AnimationProject(
            id = id,
            schemaVersion = schemaVersion,
            projectType = projectType,
            name = name,
            aspectRatioLabel = aspectRatioLabel,
            canvasWidth = width,
            canvasHeight = height,
            fps = fps,
            totalFrames = totalFrames,
            backgroundPreset = bgPreset,
            backgroundColorArgb = bgColorArgb,
            layers = if (layers.isNotEmpty()) layers else AnimationProject().layers,
            cels = cels,
            boneRig = rig,
            boneKeyframes = boneKeyframes,
            videoTrack = videoTrack,
            videoTracks = videoTracks,
            audioTrack = audioTrack,
            audioTracks = audioTracks,
            pdfTrack = pdfTrack,
            objectTracks = objectTracks,
            createdAt = createdAt,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun serializeTransition(tr: NleClipTransition): JSONObject = JSONObject().apply {
        put("kind", tr.kind.name)
        put("durationMs", tr.durationMs)
    }

    private fun deserializeTransition(obj: JSONObject?): NleClipTransition? {
        if (obj == null) return null
        val kindName = obj.optString("kind", NleTransitionKind.CROSS_DISSOLVE.name)
        val kind = try { NleTransitionKind.valueOf(kindName) } catch (_: Exception) { NleTransitionKind.CROSS_DISSOLVE }
        return NleClipTransition(
            kind = kind,
            durationMs = obj.optLong("durationMs", 500L).coerceIn(100L, 4_000L)
        )
    }

    private fun serializeVideoTracksArray(tracks: List<NleVideoTrack>): JSONArray {
        val vTracksArr = JSONArray()
        tracks.forEach { track ->
            val tClipsArr = JSONArray()
            track.clips.forEach { clip ->
                tClipsArr.put(JSONObject().apply {
                    put("id", clip.id)
                    put("kind", clip.kind.name)
                    put("title", clip.title)
                    put("timelineStartMs", clip.timelineStartMs)
                    put("durationMs", clip.durationMs)
                    put("sourceStartMs", clip.sourceStartMs)
                    put("sourceDurationMs", clip.sourceDurationMs)
                    put("speed", clip.speed.toDouble())
                    put("colorHex", clip.colorHex)
                    put("sourceUri", clip.sourceUri ?: "")
                    put("sourceProjectId", clip.sourceProjectId ?: "")
                    put("animated", clip.animated)
                    put("frameRate", clip.frameRate)
                    put("keyframeTrackId", clip.keyframeTrackId ?: "")
                    clip.inTransition?.let { tr ->
                        put("inTransition", serializeTransition(tr))
                    }
                    if (clip.groupedTracks.isNotEmpty()) {
                        put("groupedTracks", serializeVideoTracksArray(clip.groupedTracks))
                    }
                    clip.textStyle?.let { ts ->
                        put("textStyle", JSONObject().apply {
                            put("text", ts.text)
                            put("subtitle", ts.subtitle)
                            put("preset", ts.preset.name)
                            put("fontId", ts.fontId)
                            put("fontSizeSp", ts.fontSizeSp.toDouble())
                            put("textColorHex", ts.textColorHex)
                            put("bgColorHex", ts.bgColorHex)
                            put("accentColorHex", ts.accentColorHex)
                            put("strokeColorHex", ts.strokeColorHex)
                            put("strokeWidthPx", ts.strokeWidthPx.toDouble())
                            put("shadowEnabled", ts.shadowEnabled)
                            put("align", ts.align)
                            put("cornerRadiusDp", ts.cornerRadiusDp.toDouble())
                        })
                    }
                    if (clip.transformKeyframes.isNotEmpty()) {
                        val kfArr = JSONArray()
                        clip.transformKeyframes.forEach { kf ->
                            kfArr.put(JSONObject().apply {
                                put("timeOffsetMs", kf.timeOffsetMs)
                                put("easing", kf.easing.name)
                                put("bx1", kf.bezierX1.toDouble())
                                put("by1", kf.bezierY1.toDouble())
                                put("bx2", kf.bezierX2.toDouble())
                                put("by2", kf.bezierY2.toDouble())
                                put("transform", JSONObject().apply {
                                    put("xPct", kf.transform.xPct.toDouble())
                                    put("yPct", kf.transform.yPct.toDouble())
                                    put("scaleX", kf.transform.scaleX.toDouble())
                                    put("scaleY", kf.transform.scaleY.toDouble())
                                    put("rotationDeg", kf.transform.rotationDeg.toDouble())
                                    put("opacity", kf.transform.opacity.toDouble())
                                    put("flipH", kf.transform.flipH)
                                    put("flipV", kf.transform.flipV)
                                })
                            })
                        }
                        put("transformKeyframes", kfArr)
                    }
                    put("transform", JSONObject().apply {
                        put("xPct", clip.transform.xPct.toDouble())
                        put("yPct", clip.transform.yPct.toDouble())
                        put("scaleX", clip.transform.scaleX.toDouble())
                        put("scaleY", clip.transform.scaleY.toDouble())
                        put("rotationDeg", clip.transform.rotationDeg.toDouble())
                        put("opacity", clip.transform.opacity.toDouble())
                        put("flipH", clip.transform.flipH)
                        put("flipV", clip.transform.flipV)
                    })
                })
            }
            vTracksArr.put(JSONObject().apply {
                put("id", track.id)
                put("name", track.name)
                put("zOrder", track.zOrder)
                put("isVisible", track.isVisible)
                put("isLocked", track.isLocked)
                put("blendMode", track.blendMode.name)
                put("opacity", track.opacity.toDouble())
                put("clips", tClipsArr)
            })
        }
        return vTracksArr
    }

    private fun deserializeVideoTracksArray(vTracksArr: JSONArray): List<NleVideoTrack> {
        val videoTracks = mutableListOf<NleVideoTrack>()
        for (i in 0 until vTracksArr.length()) {
            val tObj = vTracksArr.getJSONObject(i)
            val blendName = tObj.optString("blendMode", BlendModeType.NORMAL.name)
            val blend = try { BlendModeType.valueOf(blendName) } catch (_: Exception) { BlendModeType.NORMAL }
            val parsedClips = mutableListOf<NleVisualClip>()
            val tcArr = tObj.optJSONArray("clips")
            if (tcArr != null) {
                for (j in 0 until tcArr.length()) {
                    val cObj = tcArr.getJSONObject(j)
                    val kindName = cObj.optString("kind", VisualClipKind.VIDEO.name)
                    val kind = try { VisualClipKind.valueOf(kindName) } catch (_: Exception) { VisualClipKind.VIDEO }
                    val trObj = cObj.optJSONObject("transform")
                    val tr = if (trObj != null) {
                        NleTransform(
                            xPct = trObj.optDouble("xPct", 0.5).toFloat(),
                            yPct = trObj.optDouble("yPct", 0.5).toFloat(),
                            scaleX = trObj.optDouble("scaleX", 1.0).toFloat(),
                            scaleY = trObj.optDouble("scaleY", 1.0).toFloat(),
                            rotationDeg = trObj.optDouble("rotationDeg", 0.0).toFloat(),
                            opacity = trObj.optDouble("opacity", 1.0).toFloat(),
                            flipH = trObj.optBoolean("flipH", false),
                            flipV = trObj.optBoolean("flipV", false)
                        )
                    } else {
                        NleTransform()
                    }
                    val parsedKfs = mutableListOf<com.example.frameforge.model.NleTransformKeyframe>()
                    val kfArr = cObj.optJSONArray("transformKeyframes")
                    if (kfArr != null) {
                        for (kIdx in 0 until kfArr.length()) {
                            val kObj = kfArr.optJSONObject(kIdx) ?: continue
                            val easeName = kObj.optString(
                                "easing",
                                com.example.frameforge.model.MotionEasingPreset.EASE_IN_OUT.name
                            )
                            val preset = try {
                                com.example.frameforge.model.MotionEasingPreset.valueOf(easeName)
                            } catch (_: Exception) {
                                com.example.frameforge.model.MotionEasingPreset.EASE_IN_OUT
                            }
                            val ktObj = kObj.optJSONObject("transform")
                            val kTr = if (ktObj != null) {
                                NleTransform(
                                    xPct = ktObj.optDouble("xPct", 0.5).toFloat(),
                                    yPct = ktObj.optDouble("yPct", 0.5).toFloat(),
                                    scaleX = ktObj.optDouble("scaleX", 1.0).toFloat(),
                                    scaleY = ktObj.optDouble("scaleY", 1.0).toFloat(),
                                    rotationDeg = ktObj.optDouble("rotationDeg", 0.0).toFloat(),
                                    opacity = ktObj.optDouble("opacity", 1.0).toFloat(),
                                    flipH = ktObj.optBoolean("flipH", false),
                                    flipV = ktObj.optBoolean("flipV", false)
                                )
                            } else tr
                            parsedKfs.add(
                                com.example.frameforge.model.NleTransformKeyframe(
                                    timeOffsetMs = kObj.optLong("timeOffsetMs", 0L).coerceAtLeast(0L),
                                    transform = kTr,
                                    easing = preset,
                                    bezierX1 = kObj.optDouble("bx1", preset.cx1.toDouble()).toFloat(),
                                    bezierY1 = kObj.optDouble("by1", preset.cy1.toDouble()).toFloat(),
                                    bezierX2 = kObj.optDouble("bx2", preset.cx2.toDouble()).toFloat(),
                                    bezierY2 = kObj.optDouble("by2", preset.cy2.toDouble()).toFloat()
                                )
                            )
                        }
                    }
                    val groupedArr = cObj.optJSONArray("groupedTracks")
                    val groupedTracks = if (groupedArr != null) deserializeVideoTracksArray(groupedArr) else emptyList()
                    val tsObj = cObj.optJSONObject("textStyle")
                    val parsedTextStyle = if (tsObj != null) {
                        val presetName = tsObj.optString("preset", com.example.frameforge.model.NleTextPreset.TITLE_CENTER.name)
                        val preset = try {
                            com.example.frameforge.model.NleTextPreset.valueOf(presetName)
                        } catch (_: Exception) {
                            com.example.frameforge.model.NleTextPreset.TITLE_CENTER
                        }
                        com.example.frameforge.model.NleTextStyle(
                            text = tsObj.optString("text", "Title Text"),
                            subtitle = tsObj.optString("subtitle", ""),
                            preset = preset,
                            fontId = tsObj.optString("fontId", "sans_bold"),
                            fontSizeSp = tsObj.optDouble("fontSizeSp", 44.0).toFloat(),
                            textColorHex = tsObj.optLong("textColorHex", 0xFFFFFFFF),
                            bgColorHex = tsObj.optLong("bgColorHex", 0xCC11131A),
                            accentColorHex = tsObj.optLong("accentColorHex", 0xFFFF6E61),
                            strokeColorHex = tsObj.optLong("strokeColorHex", 0xFF000000),
                            strokeWidthPx = tsObj.optDouble("strokeWidthPx", 0.0).toFloat(),
                            shadowEnabled = tsObj.optBoolean("shadowEnabled", true),
                            align = tsObj.optInt("align", 1),
                            cornerRadiusDp = tsObj.optDouble("cornerRadiusDp", 12.0).toFloat()
                        )
                    } else null
                    parsedClips.add(
                        NleVisualClip(
                            id = cObj.optString("id", java.util.UUID.randomUUID().toString()),
                            kind = kind,
                            title = cObj.optString("title", "Clip"),
                            timelineStartMs = cObj.optLong("timelineStartMs", 0L),
                            durationMs = cObj.optLong("durationMs", 2_000L),
                            sourceStartMs = cObj.optLong("sourceStartMs", 0L),
                            sourceDurationMs = cObj.optLong("sourceDurationMs", 0L),
                            speed = cObj.optDouble("speed", 1.0).toFloat(),
                            colorHex = cObj.optLong("colorHex", 0xFF6C7BFF),
                            sourceUri = cObj.optString("sourceUri", "").ifEmpty { null },
                            sourceProjectId = cObj.optString("sourceProjectId", "").ifEmpty { null },
                            animated = cObj.optBoolean("animated", false),
                            frameRate = cObj.optInt("frameRate", 24),
                            transform = tr,
                            keyframeTrackId = cObj.optString("keyframeTrackId", "").ifEmpty { null },
                            transformKeyframes = parsedKfs.sortedBy { it.timeOffsetMs },
                            inTransition = deserializeTransition(cObj.optJSONObject("inTransition")),
                            groupedTracks = groupedTracks,
                            textStyle = parsedTextStyle
                        )
                    )
                }
            }
            videoTracks.add(
                NleVideoTrack(
                    id = tObj.optString("id", "track_v${i + 1}"),
                    name = tObj.optString("name", "V${i + 1}"),
                    zOrder = tObj.optInt("zOrder", i),
                    isVisible = tObj.optBoolean("isVisible", true),
                    isLocked = tObj.optBoolean("isLocked", false),
                    blendMode = blend,
                    opacity = tObj.optDouble("opacity", 1.0).toFloat(),
                    clips = parsedClips
                )
            )
        }
        return videoTracks
    }
}
