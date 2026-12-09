package com.example.frameforge.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.export.SavedProjectSummary
import com.example.frameforge.model.ProjectType
import com.example.frameforge.preflight.HardwareProfile
import com.example.frameforge.preflight.ProbeStatus
import com.example.frameforge.ui.theme.StudioHairlineVertical
import com.example.frameforge.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    var activeSection by remember { mutableStateOf(HomeSection.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var projects by remember { mutableStateOf<List<SavedProjectSummary>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var wizardInitialMode by remember { mutableStateOf<ProjectType?>(null) }

    LaunchedEffect(refreshSignal) {
        isLoading = true
        projects = withContext(Dispatchers.IO) { loadSummaries() }
        isLoading = false
    }

    val filtered = remember(projects, activeSection, searchQuery) {
        StudioTheme.filterAndSearchProjects(
            projects = projects,
            modeFilter = activeSection.typeFilter,
            query = searchQuery
        )
    }

    val drawCount = remember(projects) { projects.count { it.projectType == ProjectType.DRAW } }
    val videoCount = remember(projects) { projects.count { it.projectType == ProjectType.VIDEO } }

    val hwSummaryText = when {
        hardwareProfile == null -> "Scanning GPU..."
        hardwareProfile.probeStatus == ProbeStatus.SKIPPED_AFTER_FAILURES -> "GPU Probe Paused · Safe Fallback"
        else -> buildString {
            append("${hardwareProfile.gpuTier.label} · ${hardwareProfile.displayRefreshHz.toInt()}Hz")
            append(if (hardwareProfile.supportsHevc) " · HEVC Ready" else " · AVC Ready")
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(StudioTheme.ObsidianBg)
            .testTag("home_dashboard_screen"),
        color = StudioTheme.ObsidianBg
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val isWideTablet = maxWidth >= 740.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideTablet) {
                    HomeSidebarRail(
                        activeSection = activeSection,
                        totalCount = projects.size,
                        drawCount = drawCount,
                        videoCount = videoCount,
                        hwSummaryText = hwSummaryText,
                        hwPaused = hardwareProfile?.probeStatus == ProbeStatus.SKIPPED_AFTER_FAILURES,
                        onSelectSection = { activeSection = it },
                        onOpenSettings = onOpenSettings
                    )
                    StudioHairlineVertical()
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = if (isWideTablet) 24.dp else 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    HomeTopHeaderRow(
                        isWideTablet = isWideTablet,
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        onOpenSettings = onOpenSettings
                    )

                    if (!isWideTablet) {
                        CompactFilterRow(
                            activeSection = activeSection,
                            totalCount = projects.size,
                            drawCount = drawCount,
                            videoCount = videoCount,
                            hwSummaryText = hwSummaryText,
                            onSelectSection = { activeSection = it },
                            onOpenSettings = onOpenSettings
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CreateStudioCard(
                            title = "+ New 2D Animation",
                            subtitle = "Stylus ink, layers, onion skin & cel flipbook",
                            accent = StudioTheme.CoralAccent,
                            icon = Icons.Default.Brush,
                            modifier = Modifier.weight(1f),
                            onClick = { wizardInitialMode = ProjectType.DRAW }
                        )
                        CreateStudioCard(
                            title = "+ New Video Edit",
                            subtitle = "Multi-track V/A timeline, waveforms, stickers & FX",
                            accent = StudioTheme.VideoIndigo,
                            icon = Icons.Default.MovieCreation,
                            modifier = Modifier.weight(1f),
                            onClick = { wizardInitialMode = ProjectType.VIDEO }
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        QuickPillAction(
                            icon = Icons.Default.Hardware,
                            label = "Hardware Scanner",
                            onClick = onOpenSettings
                        )
                        QuickPillAction(
                            icon = Icons.Default.Tune,
                            label = "Custom Setup",
                            onClick = { wizardInitialMode = activeSection.typeFilter ?: ProjectType.DRAW }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${filtered.size} project(s)",
                            color = StudioTheme.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    when {
                        isLoading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Loading studio projects...", color = StudioTheme.TextSecondary, fontSize = 13.sp)
                            }
                        }

                        filtered.isEmpty() -> {
                            HomeEmptyProjectsCard(
                                query = searchQuery,
                                sectionLabel = activeSection.label,
                                onCreateDraw = { wizardInitialMode = ProjectType.DRAW },
                                onCreateVideo = { wizardInitialMode = ProjectType.VIDEO },
                                onClearSearch = { searchQuery = "" }
                            )
                        }

                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 258.dp),
                                contentPadding = PaddingValues(bottom = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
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
            }
        }
    }

    wizardInitialMode?.let { mode ->
        NewProjectWizardDialog(
            initialMode = mode,
            hardwareProfile = hardwareProfile,
            onDismiss = { wizardInitialMode = null },
            onCreate = { config ->
                wizardInitialMode = null
                onCreateNewProject(config)
            }
        )
    }
}
