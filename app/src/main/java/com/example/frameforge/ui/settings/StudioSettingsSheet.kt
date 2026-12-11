// FrameForge (AGPL-3.0-only).
// Studio Settings sheet wiring real window/display appearance controls and diagnostics/logs.
// Display & UI scale patterns inspired by Klipp (GPL-3.0-only, Settings.kt).

package com.example.frameforge.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.frameforge.log.AppLogger
import com.example.frameforge.preflight.HardwareDiagnosticsBridge
import com.example.frameforge.preflight.ThermalAndStallMonitor
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme
import kotlin.math.abs

@Composable
fun StudioSettingsSheet(
    onDismiss: () -> Unit,
    onOpenHardwareDiagnostics: () -> Unit,
    onOpenCrashLogs: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val hardwareProfile by HardwareDiagnosticsBridge.profileFlow.collectAsState()
    val hasCrashReport = remember { AppLogger.hasCrashReport() }
    val tombstones = remember { ThermalAndStallMonitor.readRecentCrashTombstones(context) }
    val issueCount = tombstones.size + if (hasCrashReport) 1 else 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 540.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(20.dp))
                .testTag("studio_settings_dialog"),
            color = StudioTheme.PanelSurface,
            tonalElevation = 16.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioTheme.SidebarSurface)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = StudioTheme.VideoIndigo,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Studio Settings",
                                color = StudioTheme.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Display, window & real hardware diagnostics",
                                color = StudioTheme.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("studio_settings_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Settings",
                            tint = StudioTheme.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                StudioHairlineHorizontal()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionLabel("DISPLAY & WORKSPACE")

                    SettingsToggleRow(
                        icon = Icons.Default.Fullscreen,
                        accent = StudioTheme.VideoIndigo,
                        title = "Immersive Fullscreen",
                        subtitle = "Hide status, battery & navigation bars edge-to-edge (swipe edge to peek)",
                        checked = StudioAppearance.immersiveFullscreen,
                        tag = "setting_immersive_switch",
                        onCheckedChange = { enabled ->
                            StudioAppearance.setImmersiveFullscreen(context, enabled, activity)
                        }
                    )

                    SettingsToggleRow(
                        icon = Icons.Default.LightMode,
                        accent = StudioTheme.CoralAccent,
                        title = "Keep Screen On",
                        subtitle = "Prevent tablet sleep while editing, scrubbing, or previewing",
                        checked = StudioAppearance.keepScreenOn,
                        tag = "setting_keep_screen_on_switch",
                        onCheckedChange = { enabled ->
                            StudioAppearance.setKeepScreenOn(context, enabled, activity)
                        }
                    )

                    // Interface Scale selector (100% / 90% / 80%)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(StudioTheme.SidebarSurface)
                            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Interface Scale",
                                color = StudioTheme.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${(StudioAppearance.uiScale * 100).toInt()}%",
                                color = StudioTheme.AudioCyan,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val labels = listOf(1.0f to "Normal 100%", 0.9f to "Compact 90%", 0.8f to "Dense 80%")
                            labels.forEach { (scale, label) ->
                                val selected = abs(StudioAppearance.uiScale - scale) < 0.02f
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) StudioTheme.VideoIndigo else StudioTheme.PanelSurface)
                                        .border(
                                            1.dp,
                                            if (selected) StudioTheme.VideoIndigo else StudioTheme.HairlineBright,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { StudioAppearance.setUiScale(context, scale) }
                                        .padding(vertical = 8.dp)
                                        .testTag("setting_ui_scale_${(scale * 100).toInt()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color.White else StudioTheme.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    SectionLabel("HARDWARE & DIAGNOSTICS")

                    val hwSummary = hardwareProfile?.let { hw ->
                        "${hw.gpuTier.label} · ${hw.displayRefreshHz.toInt()}Hz · " +
                            (if (hw.supportsHevc) "HEVC" else "AVC") +
                            " · Thermal: ${hw.thermalStatus} · Rust JNI: ${if (hw.nativeEngineLoaded) "OK" else "N/A"}"
                    } ?: "Scanning tablet GPU, MediaCodec & thermal profile..."

                    SettingsActionCard(
                        icon = Icons.Default.Hardware,
                        accent = StudioTheme.AudioCyan,
                        title = "Hardware Diagnostics & Re-scan",
                        subtitle = hwSummary,
                        badge = hardwareProfile?.gpuTier?.label,
                        tag = "setting_open_diagnostics_btn",
                        onClick = {
                            onDismiss()
                            onOpenHardwareDiagnostics()
                        }
                    )

                    SettingsActionCard(
                        icon = Icons.Default.BugReport,
                        accent = if (issueCount > 0) StudioTheme.WarnAmber else StudioTheme.AudioEmerald,
                        title = "Runtime & Crash Logs",
                        subtitle = if (issueCount > 0) {
                            "$issueCount crash/exit tombstone record(s) found — inspect runtime log & traces"
                        } else {
                            "Inspect AppLogger telemetry, stall traces & ApplicationExitInfo tombstones"
                        },
                        badge = if (issueCount > 0) "$issueCount" else "Clean",
                        tag = "setting_open_logs_btn",
                        onClick = {
                            onDismiss()
                            onOpenCrashLogs()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = StudioTheme.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioTheme.SidebarSurface)
            .border(
                1.dp,
                if (checked) accent.copy(alpha = 0.55f) else StudioTheme.Hairline,
                RoundedCornerShape(12.dp)
            )
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = StudioTheme.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = StudioTheme.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = StudioTheme.TextSecondary,
                uncheckedTrackColor = StudioTheme.PanelElevated,
                uncheckedBorderColor = StudioTheme.HairlineBright
            )
        )
    }
}

@Composable
private fun SettingsActionCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    badge: String?,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioTheme.SidebarSurface)
            .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = StudioTheme.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!badge.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badge,
                            color = accent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                color = StudioTheme.TextSecondary,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(2.dp))
        Text("Open", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
