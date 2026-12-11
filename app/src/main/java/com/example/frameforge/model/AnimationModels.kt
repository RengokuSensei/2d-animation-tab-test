package com.example.frameforge.model

enum class PlaybackMode(val label: String) {
    LOOP("Loop"),
    ONCE("Once"),
    PING_PONG("Ping-Pong")
}

enum class OnionSkinTintMode(val label: String) {
    CLASSIC_RED_GREEN("Classic Red/Green (Industry Cel Standard)"),
    KRITA_RAINBOW("Krita Stepped Palette (Orange/Red vs Green/Blue)"),
    MONOCHROME_INK("Monochrome Ink Wash (Graphite Gray)"),
    BLUE_ORANGE("Blue / Orange High-Contrast (Photographic)")
}

enum class OnionSkinFadeMode(val label: String) {
    LINEAR("Linear Dropoff"),
    EXPONENTIAL("Exponential Curve (Heavy In-Betweens)"),
    FLAT("Constant Opacity")
}

data class OnionSkinConfig(
    val enabled: Boolean = true,
    val prevFramesCount: Int = 3,
    val nextFramesCount: Int = 3,
    val prevTintArgb: Int = 0xFFFF5252.toInt(), // Coral red
    val nextTintArgb: Int = 0xFF4CAF50.toInt(), // Fresh green
    val opacity: Float = 0.50f,
    val tintMode: OnionSkinTintMode = OnionSkinTintMode.KRITA_RAINBOW,
    val fadeMode: OnionSkinFadeMode = OnionSkinFadeMode.LINEAR,
    val isolatePinnedLayersOnly: Boolean = false,
    val prevPalette: List<Int> = listOf(
        0xFFFF5252.toInt(), // Step 1: Bright Coral Red
        0xFFFF9100.toInt(), // Step 2: Luminous Amber
        0xFFFFEA00.toInt()  // Step 3: Golden Yellow
    ),
    val nextPalette: List<Int> = listOf(
        0xFF00E676.toInt(), // Step 1: Bright Emerald Green
        0xFF00B0FF.toInt(), // Step 2: Sky Azure Blue
        0xFF651FFF.toInt()  // Step 3: Royal Purple
    )
)

enum class EasingCurve(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out"),
    BOUNCE("Bounce"),
    ANTICIPATION("Anticipation")
}

/**
 * Day 4: Cubic-Bezier easing presets for Video Editor clip & sticker transform keyframes.
 */
enum class MotionEasingPreset(
    val label: String,
    val cx1: Float,
    val cy1: Float,
    val cx2: Float,
    val cy2: Float
) {
    LINEAR("Linear", 0.0f, 0.0f, 1.0f, 1.0f),
    EASE_IN("Ease In", 0.42f, 0.0f, 1.0f, 1.0f),
    EASE_OUT("Ease Out", 0.0f, 0.0f, 0.58f, 1.0f),
    EASE_IN_OUT("In-Out", 0.42f, 0.0f, 0.58f, 1.0f),
    FAST_OUT_SLOW("Snappy", 0.22f, 1.0f, 0.36f, 1.0f),
    OVERSHOOT("Overshoot", 0.34f, 1.45f, 0.64f, 1.0f),
    CUSTOM("Custom", 0.42f, 0.0f, 0.58f, 1.0f)
}

data class TransformKeyframe(
    val frameIndex: Int,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val rotationDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val opacity: Float = 1f,
    val easing: EasingCurve = EasingCurve.EASE_IN_OUT
)

// --- INDEPENDENT MULTI-OBJECT SCENE GRAPH KEYFRAME TRACK ---

data class ObjectTransformTrack(
    val objectId: String,
    val objectName: String,
    val keyframes: List<TransformKeyframe> = listOf(
        TransformKeyframe(frameIndex = 0),
        TransformKeyframe(frameIndex = 12, translationX = 60f, rotationDeg = 15f),
        TransformKeyframe(frameIndex = 23, translationX = 0f, rotationDeg = 0f)
    )
)

// --- 4K / 30-MIN VIDEO ROTOSCOPING & NLE B-ROLL TRACK ---

data class A2VideoClip(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String = "video_clip.mp4",
    val startPct: Float = 0f,
    val endPct: Float = 100f,
    val sourceStartMs: Long = 0L,
    val sourceDurationMs: Long = 0L,
    val speed: Float = 1.0f,
    val colorHex: Long = 0xFF0EA5E9,
    val isCustomVideo: Boolean = false,
    val videoUri: String? = null
)

data class VideoPipTransform(
    val x: Float = 36f,
    val y: Float = 36f,
    val width: Float = 380f,
    val height: Float = 214f,
    val rotation: Float = 0f,
    val isVisible: Boolean = true,
    // TODO: replace global default with per-clip NLE track/layer Z-order strip
    val isUnderlayMode: Boolean = true // Default to underlay behind 2D cel strokes for tracing/rotoscoping
)

data class VideoRotoscopingTrack(
    val isEnabled: Boolean = false,
    val videoTitle: String = "Video Reference Track",
    val opacity: Float = 0.85f,
    val isUnderlay: Boolean = true, // Rendered beneath sketch layers for tracing
    val totalVideoFrames: Int = 48,
    val frameOffset: Int = 0,
    val clips: List<A2VideoClip> = emptyList(),
    val selectedClipId: String? = null,
    val pipTransform: VideoPipTransform = VideoPipTransform()
)

// --- SCHEMA V3 MULTI-TRACK NLE & TRANSFORMED STICKER MODELS ---

enum class VisualClipKind {
    VIDEO,
    DRAWING_STICKER,
    SHAPE,
    TEXT,
    GROUP
}

enum class NleTransitionKind(
    val label: String,
    val isAudio: Boolean = false
) {
    CROSS_DISSOLVE("Cross Dissolve"),
    DIP_BLACK("Dip to Black"),
    SLIDE_LEFT("Slide Left"),
    SLIDE_RIGHT("Slide Right"),
    SLIDE_UP("Slide Up"),
    SLIDE_DOWN("Slide Down"),
    PUSH_LEFT("Push Left"),
    PUSH_RIGHT("Push Right"),
    WIPE_LEFT("Wipe Left"),
    WIPE_RIGHT("Wipe Right"),
    WIPE_UP("Wipe Up"),
    WIPE_DOWN("Wipe Down"),
    CLOCK_WIPE("Clock Wipe"),
    ZOOM_BLUR("Zoom Blur"),
    CONSTANT_POWER("Constant Power", isAudio = true);

    companion object {
        fun videoTransitions(): List<NleTransitionKind> = entries.filter { !it.isAudio }
        fun audioTransitions(): List<NleTransitionKind> = entries.filter { it.isAudio }
    }
}

data class NleClipTransition(
    val kind: NleTransitionKind = NleTransitionKind.CROSS_DISSOLVE,
    val durationMs: Long = 500L
)

enum class NleTextPreset(
    val label: String,
    val isLowerThird: Boolean = false
) {
    TITLE_CENTER("Center Title"),
    LOWER_THIRD_BAR("Lower Third Bar", isLowerThird = true),
    LOWER_THIRD_PILL("Lower Third Pill", isLowerThird = true),
    CAPTION_BOX("Caption Box"),
    MINIMAL_OUTLINE("Outline Display")
}

data class NleTextStyle(
    val text: String = "Title Text",
    val subtitle: String = "",
    val preset: NleTextPreset = NleTextPreset.TITLE_CENTER,
    val fontId: String = "sans_bold",
    val fontSizeSp: Float = 44f,
    val textColorHex: Long = 0xFFFFFFFF,
    val bgColorHex: Long = 0xCC11131A,
    val accentColorHex: Long = 0xFFFF6E61,
    val strokeColorHex: Long = 0xFF000000,
    val strokeWidthPx: Float = 0f,
    val shadowEnabled: Boolean = true,
    val align: Int = 1, // 0=Left, 1=Center, 2=Right
    val cornerRadiusDp: Float = 12f
)

data class NleTransform(
    val xPct: Float = 0.5f,
    val yPct: Float = 0.5f,
    val scaleX: Float = 1.0f,
    val scaleY: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1.0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false
)

data class NleTransformKeyframe(
    val timeOffsetMs: Long,
    val transform: NleTransform = NleTransform(),
    val easing: MotionEasingPreset = MotionEasingPreset.EASE_IN_OUT,
    val bezierX1: Float = easing.cx1,
    val bezierY1: Float = easing.cy1,
    val bezierX2: Float = easing.cx2,
    val bezierY2: Float = easing.cy2
)

data class NleVisualClip(
    val id: String = java.util.UUID.randomUUID().toString(),
    val kind: VisualClipKind = VisualClipKind.VIDEO,
    val title: String = "Clip",
    val timelineStartMs: Long = 0L,
    val durationMs: Long = 2_000L,
    val sourceStartMs: Long = 0L,
    val sourceDurationMs: Long = 0L,
    val speed: Float = 1.0f,
    val colorHex: Long = 0xFF6C7BFF,
    val sourceUri: String? = null,
    val sourceProjectId: String? = null,
    val animated: Boolean = false,
    val frameRate: Int = 24,
    val transform: NleTransform = NleTransform(),
    val keyframeTrackId: String? = null,
    val transformKeyframes: List<NleTransformKeyframe> = emptyList(),
    val inTransition: NleClipTransition? = null,
    val groupedTracks: List<NleVideoTrack> = emptyList(),
    val textStyle: NleTextStyle? = null
) {
    val timelineEndMs: Long get() = timelineStartMs + durationMs.coerceAtLeast(50L)
}

data class NleVideoTrack(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "V1",
    val zOrder: Int = 0,
    val isVisible: Boolean = true,
    val isLocked: Boolean = false,
    val blendMode: BlendModeType = BlendModeType.NORMAL,
    val opacity: Float = 1.0f,
    val clips: List<NleVisualClip> = emptyList()
)

data class NleAudioClip(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String = "audio_clip.mp3",
    val audioUri: String = "",
    val timelineStartMs: Long = 0L,
    val durationMs: Long = 2_000L,
    val sourceStartMs: Long = 0L,
    val sourceDurationMs: Long = 0L,
    val speed: Float = 1.0f,
    val gain: Float = 1.0f,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val isVoiceover: Boolean = false,
    val waveformPeaks: List<Float> = emptyList(),
    val inTransition: NleClipTransition? = null
) {
    val timelineEndMs: Long get() = timelineStartMs + durationMs.coerceAtLeast(100L)
}

data class NleAudioTrack(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "A1",
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val volume: Float = 1.0f,
    val pan: Float = 0.0f,
    val clips: List<NleAudioClip> = emptyList()
)

object NleSchemaMigration {
    fun migrateLegacyVideoTrack(
        legacyTrack: VideoRotoscopingTrack,
        projectType: ProjectType,
        totalFrames: Int,
        fps: Int
    ): List<NleVideoTrack> {
        val safeFps = fps.coerceAtLeast(1)
        val timelineMs = ((totalFrames.coerceAtLeast(1) * 1_000L) / safeFps).coerceAtLeast(500L)
        val realClips = legacyTrack.clips.filter { it.isCustomVideo && !it.videoUri.isNullOrBlank() }
        if (realClips.isEmpty()) {
            return if (projectType == ProjectType.VIDEO) {
                listOf(NleVideoTrack(id = "track_v1", name = "V1", zOrder = 0))
            } else {
                emptyList()
            }
        }
        val converted = realClips.sortedBy { it.startPct }.map { clip ->
            val startPct = clip.startPct.coerceIn(0f, 100f)
            val endPct = clip.endPct.coerceIn(startPct + 0.5f, 100f)
            val startMs = ((startPct / 100f) * timelineMs).toLong().coerceAtLeast(0L)
            val durMs = (((endPct - startPct) / 100f) * timelineMs).toLong().coerceAtLeast(100L)
            NleVisualClip(
                id = clip.id,
                kind = VisualClipKind.VIDEO,
                title = clip.title,
                timelineStartMs = startMs,
                durationMs = durMs,
                sourceStartMs = clip.sourceStartMs.coerceAtLeast(0L),
                sourceDurationMs = clip.sourceDurationMs.coerceAtLeast(durMs),
                speed = clip.speed.coerceIn(0.25f, 4.0f),
                colorHex = clip.colorHex,
                sourceUri = clip.videoUri,
                transform = NleTransform(opacity = legacyTrack.opacity.coerceIn(0f, 1f))
            )
        }
        return listOf(
            NleVideoTrack(
                id = "track_v1",
                name = "V1",
                zOrder = 0,
                isVisible = legacyTrack.pipTransform.isVisible,
                isLocked = false,
                blendMode = BlendModeType.NORMAL,
                opacity = legacyTrack.opacity.coerceIn(0f, 1f),
                clips = converted
            )
        )
    }

    fun syncLegacyVideoTrackFromNle(
        tracks: List<NleVideoTrack>,
        existingLegacy: VideoRotoscopingTrack,
        totalFrames: Int,
        fps: Int
    ): VideoRotoscopingTrack {
        val safeFps = fps.coerceAtLeast(1)
        val timelineMs = ((totalFrames.coerceAtLeast(1) * 1_000L) / safeFps).coerceAtLeast(500L).toFloat()
        val baseTrack = tracks.sortedBy { it.zOrder }.firstOrNull { track ->
            track.clips.any { it.kind == VisualClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
        } ?: tracks.minByOrNull { it.zOrder } ?: return existingLegacy

        val legacyClips = baseTrack.clips
            .filter { it.kind == VisualClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
            .sortedBy { it.timelineStartMs }
            .map { clip ->
                val startPct = ((clip.timelineStartMs / timelineMs) * 100f).coerceIn(0f, 99.5f)
                val endPct = ((clip.timelineEndMs / timelineMs) * 100f).coerceIn(startPct + 0.5f, 100f)
                A2VideoClip(
                    id = clip.id,
                    title = clip.title,
                    startPct = startPct,
                    endPct = endPct,
                    sourceStartMs = clip.sourceStartMs,
                    sourceDurationMs = clip.sourceDurationMs,
                    speed = clip.speed,
                    colorHex = clip.colorHex,
                    isCustomVideo = true,
                    videoUri = clip.sourceUri
                )
            }
        return existingLegacy.copy(
            isEnabled = legacyClips.isNotEmpty() || existingLegacy.isEnabled,
            opacity = baseTrack.opacity,
            clips = legacyClips,
            selectedClipId = legacyClips.firstOrNull { it.id == existingLegacy.selectedClipId }?.id
                ?: legacyClips.firstOrNull()?.id,
            pipTransform = existingLegacy.pipTransform.copy(isVisible = baseTrack.isVisible)
        )
    }
}

// --- AUDIO TRACK & WAVEFORM ENGINE ---

data class AudioTrack(
    val isEnabled: Boolean = true,
    val title: String = "Cinematic Beat & Foley.wav",
    val durationSeconds: Float = 12.0f,
    val volume: Float = 0.85f,
    val isMuted: Boolean = false,
    val waveformPeaks: List<Float> = generateSampleWaveform()
) {
    companion object {
        fun generateSampleWaveform(count: Int = 80): List<Float> {
            val list = mutableListOf<Float>()
            for (i in 0 until count) {
                // Procedural musical waveform profile with rhythmic drum beats
                val beat = if (i % 8 == 0) 0.95f else if (i % 4 == 0) 0.7f else 0.3f
                val noise = (kotlin.math.sin(i * 0.45) * 0.3f + kotlin.math.cos(i * 1.2) * 0.2f).toFloat()
                list.add((beat + noise).coerceIn(0.1f, 1.0f))
            }
            return list
        }
    }
}

// --- CANVAS RESOLUTION PRESETS (UP TO 4K) ---

enum class CanvasResolutionPreset(val label: String, val width: Int, val height: Int) {
    HD_720("720p HD (1280 × 720)", 1280, 720),
    FULL_HD_1080("1080p Full HD (1920 × 1080)", 1920, 1080),
    UHD_4K("4K Ultra HD (3840 × 2160)", 3840, 2160),
    SQUARE_2K("Square 2K (2048 × 2048)", 2048, 2048),
    INSTAGRAM_PORTRAIT("Vertical Story (1080 × 1920)", 1080, 1920)
}

enum class ProjectType(val label: String) {
    DRAW("Drawing & Animation"),
    VIDEO("Video Editor")
}

enum class AspectRatioPreset(val label: String, val defaultWidth: Int, val defaultHeight: Int) {
    RATIO_16_9("16:9", 1920, 1080),
    RATIO_9_16("9:16", 1080, 1920),
    RATIO_1_1("1:1", 1080, 1080),
    RATIO_4_3("4:3", 1440, 1080),
    CUSTOM("Custom", 1920, 1080)
}

enum class CanvasBackgroundPreset(
    val label: String,
    val colorArgb: Long,
    val isTransparent: Boolean = false
) {
    STUDIO_PAPER("Studio Paper", 0xFFF2F2F5L, false),
    PURE_WHITE("White", 0xFFFFFFFFL, false),
    PURE_BLACK("Black", 0xFF000000L, false),
    TRANSPARENT("Transparent", 0x00000000L, true),
    DARK_SLATE("Dark Slate", 0xFF0F1115L, false),
    CUSTOM("Custom", 0xFF1E293BL, false)
}

data class AnimationProject(
    val id: String = java.util.UUID.randomUUID().toString(),
    val schemaVersion: Int = 2,
    val projectType: ProjectType = ProjectType.DRAW,
    val name: String = "Untitled Animation",
    val aspectRatioLabel: String = "16:9",
    val canvasWidth: Int = 1920, // Default to Full HD 1080p
    val canvasHeight: Int = 1080,
    val fps: Int = 24,
    val totalFrames: Int = 24,
    val backgroundPreset: CanvasBackgroundPreset = CanvasBackgroundPreset.STUDIO_PAPER,
    val backgroundColorArgb: Long = 0xFFF2F2F5L,
    val layers: List<AnimationLayer> = listOf(
        AnimationLayer(id = "layer_sketch", name = "Rough Sketch", opacity = 1.0f),
        AnimationLayer(id = "layer_ink", name = "Line Art"),
        AnimationLayer(id = "layer_color", name = "Colors")
    ),
    val cels: List<DrawingCel> = emptyList(),
    val boneRig: SkeletonRig = SkeletonRig.createDefaultBiped(),
    val boneKeyframes: List<BoneKeyframe> = emptyList(),
    val videoTrack: VideoRotoscopingTrack = VideoRotoscopingTrack(),
    val videoTracks: List<NleVideoTrack> = emptyList(),
    val audioTrack: AudioTrack = AudioTrack(isEnabled = false, waveformPeaks = emptyList()),
    val audioTracks: List<NleAudioTrack> = emptyList(),
    val pdfTrack: com.example.frameforge.pdf.PdfDocumentTrack = com.example.frameforge.pdf.PdfDocumentTrack(),
    val objectTracks: List<ObjectTransformTrack> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun resolvedBackgroundColorInt(opaqueFallback: Int = android.graphics.Color.BLACK): Int {
        return if (backgroundPreset.isTransparent) opaqueFallback else backgroundColorArgb.toInt()
    }

    fun resolvedNullableBackgroundColorInt(): Int? {
        return if (backgroundPreset.isTransparent) null else backgroundColorArgb.toInt()
    }

    fun resolvedVideoTracks(): List<NleVideoTrack> {
        return videoTracks.ifEmpty {
            NleSchemaMigration.migrateLegacyVideoTrack(videoTrack, projectType, totalFrames, fps)
        }
    }

    fun resolvedAudioTracks(): List<NleAudioTrack> {
        return audioTracks.ifEmpty {
            if (projectType == ProjectType.VIDEO) {
                listOf(NleAudioTrack(id = "track_a1", name = "A1"))
            } else {
                emptyList()
            }
        }
    }

    fun resolvedTimelineDurationMs(): Long {
        val frameDurationMs = ((totalFrames.coerceAtLeast(1) * 1_000L) / fps.coerceAtLeast(1)).coerceAtLeast(100L)
        val trackMaxMs = resolvedVideoTracks()
            .flatMap { it.clips }
            .maxOfOrNull { it.timelineEndMs } ?: 0L
        val audioMaxMs = resolvedAudioTracks()
            .flatMap { it.clips }
            .maxOfOrNull { it.timelineEndMs } ?: 0L
        return maxOf(frameDurationMs, trackMaxMs, audioMaxMs)
    }
}
