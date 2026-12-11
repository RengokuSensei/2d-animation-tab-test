package com.example.frameforge.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.frameforge.model.ProjectType
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import com.example.frameforge.preflight.HardwareDiagnosticsDialog
import com.example.frameforge.ui.a2.A2LogsModal
import com.example.frameforge.ui.painting.PaintingStudioScreen
import com.example.frameforge.ui.settings.StudioSettingsSheet
import com.example.frameforge.ui.videoeditor.VideoEditorScreen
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
    val context = LocalContext.current
    var route by remember { mutableStateOf(HomeScreenRoute.HOME) }
    var refreshSignal by remember { mutableIntStateOf(0) }
    var isHomeSettingsOpen by remember { mutableStateOf(false) }
    var isHomeDiagnosticsOpen by remember { mutableStateOf(false) }
    var isHomeLogsOpen by remember { mutableStateOf(false) }

    val activeProject by viewModel.project.collectAsState()
    val hardwareProfile by HardwareDiagnosticsBridge.profileFlow.collectAsState()

    LaunchedEffect(Unit) {
        HardwareDiagnosticsBridge.ensureScanned(context)
    }

    BackHandler(enabled = route != HomeScreenRoute.HOME) {
        route = HomeScreenRoute.HOME
        refreshSignal++
    }

    when (route) {
        HomeScreenRoute.HOME -> {
            HomeDashboardScreen(
                refreshSignal = refreshSignal,
                hardwareProfile = hardwareProfile,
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

        HomeScreenRoute.STUDIO_VIDEO -> {
            VideoEditorScreen(
                viewModel = viewModel,
                onNavigateHome = {
                    route = HomeScreenRoute.HOME
                    refreshSignal++
                }
            )
        }

        HomeScreenRoute.STUDIO_DRAW -> {
            PaintingStudioScreen(
                viewModel = viewModel,
                onNavigateHome = {
                    route = HomeScreenRoute.HOME
                    refreshSignal++
                }
            )
        }
    }

    if (isHomeSettingsOpen) {
        StudioSettingsSheet(
            onDismiss = { isHomeSettingsOpen = false },
            onOpenHardwareDiagnostics = { isHomeDiagnosticsOpen = true },
            onOpenCrashLogs = { isHomeLogsOpen = true }
        )
    }

    if (isHomeDiagnosticsOpen) {
        HardwareDiagnosticsDialog(
            onDismiss = { isHomeDiagnosticsOpen = false }
        )
    }

    if (isHomeLogsOpen) {
        A2LogsModal(
            onDismissRequest = { isHomeLogsOpen = false }
        )
    }
}
