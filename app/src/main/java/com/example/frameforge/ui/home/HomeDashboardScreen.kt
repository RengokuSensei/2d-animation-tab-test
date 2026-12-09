package com.example.frameforge.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.model.ProjectType
import com.example.frameforge.preflight.HardwareProfile
import com.example.frameforge.preflight.ProbeStatus
import com.example.frameforge.ui.a2.A2Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HomeFilter(val label: String) {
    ALL("All"),
    DRAW("Drawing"),
    VIDEO("Video")
}

@Composable
fun HomeDashboardScreen(
    refreshSignal: Int,
    hardwareProfile: HardwareProfile? = null,
    loadSummaries: suspend () -> List<SavedProjectSummary>,
    onOpenProject: (SavedProjectSummary) -> Unit,
    onCreateNewProject: (NewProjectConfig) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf(HomeFilter.ALL) }
    var projects by remember { mutableStateOf<List<SavedProjectSummary>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isWizardOpen by remember { mutableStateOf(false) }

    LaunchedEffect(refreshSignal) {
        isLoading = true
        projects = withContext(Dispatchers.IO) { loadSummaries() }
        isLoading = false
    }

    val filtered = remember(projects, filter) {
        when (filter) {
            HomeFilter.ALL -> projects
            HomeFilter.DRAW -> projects.filter { it.projectType == ProjectType.DRAW }
            HomeFilter.VIDEO -> projects.filter { it.projectType == ProjectType.VIDEO }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E18))
            .testTag("home_dashboard_screen"),
        color = Color(0xFF0B0E18)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Studio Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_splash_emblem),
                        contentDescription = "FrameForge Emblem",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF161C33))
                            .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(12.dp))
                    )
                    Column {
                        Text(
                            text = "FrameForge",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "2D Cel Animation & Multi-Track Video Studio",
                            color = A2Theme.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val hwBadgeText = when {
                        hardwareProfile == null -> "Scanning GPU..."
                        hardwareProfile.probeStatus == ProbeStatus.SKIPPED_AFTER_FAILURES -> "GPU Probe Paused"
                        else -> "${hardwareProfile.gpuTier.label} · ${hardwareProfile.displayRefreshHz.toInt()}Hz · Max ${hardwareProfile.exportFpsCeiling}fps"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(10.dp))
                            .clickable { onOpenSettings() }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = hwBadgeText,
                            color = A2Theme.TextSecondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(12.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = A2Theme.TextSecondary
                        )
                    }

                    Button(
                        onClick = { isWizardOpen = true },
                        colors = ButtonDefaults.buttonColors(containerColor = A2Theme.Accent),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "New Project",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // Filter Pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HomeFilter.entries.forEach { tab ->
                    val isSel = filter == tab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
                            .border(
                                1.dp,
                                if (isSel) A2Theme.Accent else A2Theme.GlassBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { filter = tab }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = tab.label,
                            color = if (isSel) Color.White else A2Theme.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${filtered.size} project(s)",
                    color = A2Theme.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Saved Projects Grid
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Loading saved projects...", color = A2Theme.TextSecondary, fontSize = 13.sp)
                }
            } else if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF131722))
                        .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No projects yet in ${filter.label}",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Create a Drawing & Animation project or open a dedicated Video Editing workspace.",
                            color = A2Theme.TextMuted,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { isWizardOpen = true },
                            colors = ButtonDefaults.buttonColors(containerColor = A2Theme.Accent)
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create First Project", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 260.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { item ->
                        ProjectDashboardCard(
                            summary = item,
                            onClick = { onOpenProject(item) },
                            onDelete = { onDeleteProject(item.id) }
                        )
                    }
                }
            }
        }
    }

    if (isWizardOpen) {
        NewProjectWizardDialog(
            hardwareProfile = hardwareProfile,
            onDismiss = { isWizardOpen = false },
            onCreate = { config ->
                isWizardOpen = false
                onCreateNewProject(config)
            }
        )
    }
}

@Composable
private fun ProjectDashboardCard(
    summary: SavedProjectSummary,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isVideo = summary.projectType == ProjectType.VIDEO
    val badgeColor = if (isVideo) A2Theme.Mint else A2Theme.Accent
    val dateLabel = remember(summary.updatedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(summary.updatedAt))
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141824))
            .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Preview Canvas Card Strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (summary.backgroundPreset.isTransparent) Color(0xFF1E222B)
                    else Color(summary.backgroundColorArgb.toInt())
                )
                .border(1.dp, A2Theme.GlassBorder, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            // Mode Badge top-left
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xD90B0E18))
                    .border(1.dp, badgeColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Default.MovieCreation else Icons.Default.Brush,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (isVideo) "VIDEO" else "DRAW",
                    color = badgeColor,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            // Ratio Badge bottom-right
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC0B0E18))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${summary.aspectRatioLabel} · ${summary.canvasWidth}×${summary.canvasHeight}",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Metadata & Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.name,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val contentDesc = if (isVideo) {
                    "${summary.clipCount} clips · ${summary.fps}fps · ${summary.totalFrames}f"
                } else {
                    "${summary.strokeCount} strokes · ${summary.fps}fps · ${summary.totalFrames}f"
                }
                Text(
                    text = "$contentDesc · $dateLabel",
                    color = A2Theme.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onDelete() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete Project",
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
