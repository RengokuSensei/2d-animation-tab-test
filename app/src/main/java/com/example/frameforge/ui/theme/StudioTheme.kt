package com.example.frameforge.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.model.ProjectType

/**
 * Shared Pro Obsidian Studio design tokens for FrameForge (Home, Video Editor, 2D Painting).
 * Derived from AbsentMotion desktop/tablet ergonomics paired with high-contrast NLE instrumentation.
 */
object StudioTheme {
    val ObsidianBg = Color(0xFF0D0F14)
    val SidebarSurface = Color(0xFF11141C)
    val PanelSurface = Color(0xFF141822)
    val PanelElevated = Color(0xFF1A202E)
    val FieldSurface = Color(0xFF21283A)
    val Hairline = Color(0xFF252D40)
    val HairlineBright = Color(0xFF33415C)

    // Functional Accents
    val CoralAccent = Color(0xFFE87148)     // Draw mode, active keyframe, trim handles, playhead
    val VideoIndigo = Color(0xFF6C7BFF)     // Video mode, V-track accents, active tool ring
    val AudioCyan = Color(0xFF38BDF8)       // BGM / SFX audio tracks
    val AudioEmerald = Color(0xFF34D399)    // Voiceover tracks & confirmed status
    val MeterGreen = Color(0xFF5BC27A)
    val MeterYellow = Color(0xFFE2C15B)
    val ErrorRed = Color(0xFFEF6461)
    val WarnAmber = Color(0xFFF59E0B)

    // Typography
    val TextPrimary = Color(0xFFF3F5FA)
    val TextSecondary = Color(0xFF9AA5BC)
    val TextMuted = Color(0xFF636E84)

    val CtaGradient = Brush.horizontalGradient(
        colors = listOf(CoralAccent, VideoIndigo)
    )

    fun formatDurationMmSs(totalFrames: Int, fps: Int): String {
        val safeFps = fps.coerceAtLeast(1)
        val totalSec = (totalFrames.coerceAtLeast(0) / safeFps.toFloat()).toInt()
        val mins = totalSec / 60
        val secs = totalSec % 60
        return "%02d:%02d".format(mins, secs)
    }

    fun formatTimecode(frameIndex: Int, fps: Int): String {
        val safeFps = fps.coerceAtLeast(1)
        val clamped = frameIndex.coerceAtLeast(0)
        val totalSeconds = clamped / safeFps
        val framesRem = clamped % safeFps
        val mins = (totalSeconds / 60) % 60
        val secs = totalSeconds % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            "%02d:%02d:%02d:%02d".format(hours, mins, secs, framesRem)
        } else {
            "%02d:%02d:%02d".format(mins, secs, framesRem)
        }
    }

    fun filterAndSearchProjects(
        projects: List<SavedProjectSummary>,
        modeFilter: ProjectType?,
        query: String
    ): List<SavedProjectSummary> {
        val q = query.trim().lowercase()
        return projects.filter { item ->
            val modeOk = modeFilter == null || item.projectType == modeFilter
            if (!modeOk) return@filter false
            if (q.isEmpty()) return@filter true
            item.name.lowercase().contains(q) ||
                item.aspectRatioLabel.lowercase().contains(q) ||
                item.projectType.name.lowercase().contains(q)
        }
    }
}

@Composable
fun StudioHairlineHorizontal(modifier: Modifier = Modifier, color: Color = StudioTheme.Hairline) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

@Composable
fun StudioHairlineVertical(modifier: Modifier = Modifier, color: Color = StudioTheme.Hairline) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(color)
    )
}

@Composable
fun CheckerboardSwatchCanvas(
    modifier: Modifier = Modifier,
    cellSize: Dp = 8.dp
) {
    Canvas(modifier = modifier) {
        val step = cellSize.toPx().coerceAtLeast(4f)
        val light = Color(0xFF394154)
        val dark = Color(0xFF232836)
        val cols = (size.width / step).toInt() + 1
        val rows = (size.height / step).toInt() + 1
        for (r in 0..rows) {
            for (c in 0..cols) {
                val color = if ((r + c) % 2 == 0) light else dark
                drawRect(
                    color = color,
                    topLeft = Offset(c * step, r * step),
                    size = Size(step, step)
                )
            }
        }
    }
}
