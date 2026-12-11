package com.example.frameforge.ui.videoeditor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector

enum class VideoLeftTool {
    SELECT,
    RAZOR
}

enum class VideoDrawerTab(
    val label: String,
    val icon: ImageVector
) {
    MEDIA("Media", Icons.Default.MovieCreation),
    AUDIO("Audio", Icons.Default.MusicNote),
    TEXT("Text", Icons.Default.Title),
    STICKER("Sticker", Icons.Default.AutoAwesomeMosaic),
    INSPECT("Inspect", Icons.Default.Tune)
}

enum class VideoHeaderMode(val label: String) {
    EDIT("Edit"),
    INSPECTOR("Inspector")
}
