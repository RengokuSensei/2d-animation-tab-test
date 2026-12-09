package com.example.frameforge.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.model.ProjectType
import com.example.frameforge.ui.theme.CheckerboardSwatchCanvas
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class HomeSection(
    val label: String,
    val typeFilter: ProjectType?,
    val icon: ImageVector
) {
    ALL("All Projects", null, Icons.Default.FolderOpen),
    DRAW("Drawing & Animation", ProjectType.DRAW, Icons.Default.Brush),
    VIDEO("Video Studio", ProjectType.VIDEO, Icons.Default.MovieCreation)
}

@Composable
internal fun HomeSidebarRail(
    activeSection: HomeSection,
    totalCount: Int,
    drawCount: Int,
    videoCount: Int,
    hwSummaryText: String,
    hwPaused: Boolean,
    onSelectSection: (HomeSection) -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(226.dp)
            .fillMaxHeight()
            .background(StudioTheme.SidebarSurface)
            .padding(horizontal = 14.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_splash_emblem),
                    contentDescription = "FrameForge Emblem",
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioTheme.PanelElevated)
                        .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(10.dp))
                )
                Column {
                    Text(
                        text = "FrameForge",
                        color = StudioTheme.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Paint & NLE Studio",
                        color = StudioTheme.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HomeSection.entries.forEach { section ->
                    val count = when (section) {
                        HomeSection.ALL -> totalCount
                        HomeSection.DRAW -> drawCount
                        HomeSection.VIDEO -> videoCount
                    }
                    val selected = activeSection == section
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) StudioTheme.PanelElevated else Color.Transparent)
                            .border(
                                width = 1.dp,
                                color = if (selected) StudioTheme.HairlineBright else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectSection(section) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = section.icon,
                                contentDescription = section.label,
                                tint = if (selected) StudioTheme.CoralAccent else StudioTheme.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = section.label,
                                color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = count.toString(),
                                color = StudioTheme.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(StudioTheme.CoralAccent)
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioTheme.PanelSurface)
                    .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(12.dp))
                    .clickable { onOpenSettings() }
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (hwPaused) StudioTheme.WarnAmber else StudioTheme.AudioEmerald)
                    )
                    Text(
                        text = "Hardware Engine",
                        color = StudioTheme.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = hwSummaryText,
                    color = StudioTheme.TextPrimary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenSettings() }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = StudioTheme.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Settings & Diagnostics",
                    color = StudioTheme.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
internal fun HomeTopHeaderRow(
    isWideTablet: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isWideTablet) {
            Image(
                painter = painterResource(id = R.drawable.ic_splash_emblem),
                contentDescription = "FrameForge Emblem",
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
            )
        }
        Text(
            text = "Studio Projects",
            color = StudioTheme.TextPrimary,
            fontSize = if (isWideTablet) 22.sp else 18.sp,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.PanelSurface)
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search Projects",
                tint = StudioTheme.TextMuted,
                modifier = Modifier.size(16.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Search projects, ratios, or modes...",
                        color = StudioTheme.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = StudioTheme.TextPrimary, fontSize = 12.sp),
                    cursorBrush = SolidColor(StudioTheme.CoralAccent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = { onSearchQueryChange("") },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = StudioTheme.TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        if (!isWideTablet) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioTheme.PanelSurface)
                    .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = StudioTheme.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun CompactFilterRow(
    activeSection: HomeSection,
    totalCount: Int,
    drawCount: Int,
    videoCount: Int,
    hwSummaryText: String,
    onSelectSection: (HomeSection) -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeSection.entries.forEach { section ->
            val selected = activeSection == section
            val count = when (section) {
                HomeSection.ALL -> totalCount
                HomeSection.DRAW -> drawCount
                HomeSection.VIDEO -> videoCount
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) StudioTheme.PanelElevated else StudioTheme.PanelSurface)
                    .border(
                        1.dp,
                        if (selected) StudioTheme.CoralAccent else StudioTheme.Hairline,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectSection(section) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "${section.label} ($count)",
                    color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.PanelSurface)
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
                .clickable { onOpenSettings() }
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text(
                text = hwSummaryText,
                color = StudioTheme.AudioEmerald,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
internal fun CreateStudioCard(
    title: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(accent.copy(alpha = 0.18f), StudioTheme.PanelSurface)
                )
            )
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = StudioTheme.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = StudioTheme.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun QuickPillAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(StudioTheme.PanelSurface)
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = StudioTheme.TextSecondary, modifier = Modifier.size(14.dp))
        Text(label, color = StudioTheme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun HomeEmptyProjectsCard(
    query: String,
    sectionLabel: String,
    onCreateDraw: () -> Unit,
    onCreateVideo: () -> Unit,
    onClearSearch: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioTheme.PanelSurface)
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Text(
                text = if (query.isNotBlank()) "No projects match \"$query\"" else "No projects in $sectionLabel",
                color = StudioTheme.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Start a crisp stylus Drawing project or launch the multi-track Video Editor.",
                color = StudioTheme.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (query.isNotBlank()) {
                    Button(
                        onClick = onClearSearch,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.FieldSurface)
                    ) {
                        Text("Clear Search", color = StudioTheme.TextPrimary)
                    }
                }
                Button(
                    onClick = onCreateDraw,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.CoralAccent)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New 2D Animation", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onCreateVideo,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.VideoIndigo)
                ) {
                    Icon(Icons.Default.MovieCreation, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Video Edit", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun ProjectDashboardCard(
    summary: SavedProjectSummary,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isVideo = summary.projectType == ProjectType.VIDEO
    val badgeColor = if (isVideo) StudioTheme.VideoIndigo else StudioTheme.CoralAccent
    val durationText = remember(summary.totalFrames, summary.fps) {
        StudioTheme.formatDurationMmSs(summary.totalFrames, summary.fps)
    }
    val dateLabel = remember(summary.updatedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(summary.updatedAt))
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StudioTheme.PanelSurface)
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.ObsidianBg)
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
        ) {
            if (summary.backgroundPreset.isTransparent) {
                CheckerboardSwatchCanvas(modifier = Modifier.fillMaxSize(), cellSize = 10.dp)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(summary.backgroundColorArgb.toInt()))
                )
            }

            Icon(
                imageVector = if (isVideo) Icons.Default.MovieCreation else Icons.Default.Brush,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.14f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xDD0D0F14))
                    .border(1.dp, badgeColor.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isVideo) "VIDEO · ${summary.clipCount.coerceAtLeast(1)} Clip" else "DRAW · ${summary.fps}fps",
                    color = badgeColor,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC0D0F14))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${summary.aspectRatioLabel} · ${summary.canvasWidth}×${summary.canvasHeight}",
                    color = StudioTheme.TextPrimary,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC0D0F14))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = durationText,
                    color = StudioTheme.TextPrimary,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        StudioHairlineHorizontal()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.name,
                    color = StudioTheme.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val detail = if (isVideo) {
                    "${summary.fps}fps · ${summary.totalFrames}f · $dateLabel"
                } else {
                    "${summary.strokeCount} strokes · ${summary.totalFrames}f · $dateLabel"
                }
                Text(
                    text = detail,
                    color = StudioTheme.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable { onDelete() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete Project",
                    tint = StudioTheme.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
