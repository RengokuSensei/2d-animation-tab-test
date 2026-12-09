package com.example.frameforge.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.frameforge.model.ProjectType
import com.example.frameforge.ui.a2.A2StudioScreen
import com.example.frameforge.ui.a2.A2Theme
import com.example.frameforge.viewmodel.StudioViewModel

enum class HomeScreenRoute {
    HOME,
    STUDIO_DRAW,
    STUDIO_VIDEO
}

@Composable
fun HomeNavHost(
    viewModel: StudioViewModel
) {
    var route by remember { mutableStateOf(HomeScreenRoute.HOME) }
    var refreshSignal by remember { mutableIntStateOf(0) }
    var isHomeSettingsOpen by remember { mutableStateOf(false) }

    val activeProject by viewModel.project.collectAsState()

    BackHandler(enabled = route != HomeScreenRoute.HOME) {
        route = HomeScreenRoute.HOME
        refreshSignal++
    }

    when (route) {
        HomeScreenRoute.HOME -> {
            HomeDashboardScreen(
                refreshSignal = refreshSignal,
                loadSummaries = { viewModel.listProjectSummaries() },
                onOpenProject = { summary ->
                    viewModel.loadProject(summary.id)
                    route = if (summary.projectType == ProjectType.VIDEO) {
                        HomeScreenRoute.STUDIO_VIDEO
                    } else {
                        HomeScreenRoute.STUDIO_DRAW
                    }
                },
                onCreateNewProject = { cfg ->
                    viewModel.createNewProject(
                        name = cfg.name,
                        width = cfg.width,
                        height = cfg.height,
                        fps = cfg.fps,
                        totalFrames = cfg.totalFrames,
                        projectType = cfg.projectType,
                        aspectRatioLabel = cfg.aspectRatioLabel,
                        backgroundPreset = cfg.backgroundPreset,
                        backgroundColorArgb = cfg.backgroundColorArgb
                    )
                    route = if (cfg.projectType == ProjectType.VIDEO) {
                        HomeScreenRoute.STUDIO_VIDEO
                    } else {
                        HomeScreenRoute.STUDIO_DRAW
                    }
                },
                onDeleteProject = { id ->
                    viewModel.deleteSavedProject(id)
                    refreshSignal++
                },
                onOpenSettings = { isHomeSettingsOpen = true }
            )
        }

        HomeScreenRoute.STUDIO_DRAW,
        HomeScreenRoute.STUDIO_VIDEO -> {
            A2StudioScreen(
                viewModel = viewModel,
                isVideoWorkspace = (route == HomeScreenRoute.STUDIO_VIDEO || activeProject.projectType == ProjectType.VIDEO),
                onNavigateHome = {
                    route = HomeScreenRoute.HOME
                    refreshSignal++
                }
            )
        }
    }

    if (isHomeSettingsOpen) {
        Dialog(onDismissRequest = { isHomeSettingsOpen = false }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF141824)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("FrameForge Studio Info", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("Package: com.rengoku.frameforge", color = A2Theme.TextSecondary, fontSize = 12.sp)
                    Text("License: AGPL-3.0 (Clean Upstream Attribution)", color = A2Theme.TextSecondary, fontSize = 12.sp)
                    Text("Hardware Diagnostics & Media3 Engine coming in Phase 3A/3B.", color = A2Theme.TextMuted, fontSize = 11.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            onClick = { isHomeSettingsOpen = false },
                            colors = ButtonDefaults.buttonColors(containerColor = A2Theme.Accent)
                        ) {
                            Text("Close", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
