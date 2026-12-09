package com.example.frameforge.preflight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HardwareDiagnosticsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by HardwareScanner.profile.collectAsState()
    val isScanning by HardwareScanner.isScanning.collectAsState()
    val tombstones = remember(profile) { ThermalAndStallMonitor.readRecentCrashTombstones(context) }
    val latestStall = remember(profile) { ThermalAndStallMonitor.readLatestStallTrace(context) }
    var panicTestStatus by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp)),
            color = Color(0xFF131722),
            tonalElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Hardware & Diagnostics",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = profile?.probeStatus?.label ?: "Scanning hardware...",
                            color = if (profile?.probeStatus == ProbeStatus.SKIPPED_AFTER_FAILURES) {
                                Color(0xFFF59E0B)
                            } else {
                                Color(0xFF94A3B8)
                            },
                            fontSize = 11.sp
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { HardwareScanner.scanIfNeeded(context, forceRescan = true) },
                            enabled = !isScanning,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
                        ) {
                            Text(
                                text = if (isScanning) "Scanning..." else "Re-scan",
                                color = Color(0xFF0B0E18),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f))
                        ) {
                            Text("Close", color = Color.White, fontSize = 11.sp)
                        }
                    }
                }

                val hw = profile
                if (hw != null) {
                    DiagnosticGridRow(
                        label = "GPU Tier & Renderer",
                        value = "${hw.gpuTier.label} · ${hw.gpuRenderer} (${hw.gpuVendor})"
                    )
                    DiagnosticGridRow(
                        label = "Graphics Pipelines",
                        value = "AGSL RuntimeShader=${yesNo(hw.agslSupported)} · Vulkan=${yesNo(hw.vulkanSupported)}"
                    )
                    DiagnosticGridRow(
                        label = "Display & Frame Ceilings",
                        value = "Display=${hw.displayRefreshHz.toInt()}Hz · Preview=${hw.previewFpsCeiling}fps · Export=${hw.exportFpsCeiling}fps"
                    )
                    DiagnosticGridRow(
                        label = "Encoder Caps & Export Max",
                        value = "Max=${hw.maxSafeWidth}×${hw.maxSafeHeight} · AVC4K=${yesNo(hw.supportsAvc4k)} · HEVC=${yesNo(hw.supportsHevc)}"
                    )
                    DiagnosticGridRow(
                        label = "Memory & Worker Pools",
                        value = "RAM=${hw.totalRamMb}MB · CacheBudget=${hw.previewCacheBudgetMb}MB · ${EngineThreads.summaryLabel()}"
                    )
                    DiagnosticGridRow(
                        label = "Thermal & Scan Latency",
                        value = "Thermal=${hw.thermalStatus} · Probe=${hw.probeDurationMs}ms · Failures=${hw.probeFailureCount}"
                    )
                    DiagnosticGridRow(
                        label = "Native Rust Engine (JNI)",
                        value = "Loaded=${yesNo(hw.nativeEngineLoaded)} · ${hw.nativeSummary}"
                    )

                    if (hw.warnings.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x26F59E0B))
                                .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = hw.warnings.joinToString("\n"),
                                color = Color(0xFFFCD34D),
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                // Rust JNI Panic Recovery Live Smoke Trigger
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                val res = withContext(Dispatchers.Default) {
                                    HardwareScanner.runNativePanicSelfTest()
                                }
                                panicTestStatus = "${if (res.success) "PASS" else "FAIL"}: ${res.detail}"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1))
                    ) {
                        Text("Test Rust Panic Shield", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (panicTestStatus != null) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = panicTestStatus ?: "",
                            color = if (panicTestStatus?.startsWith("PASS") == true) Color(0xFF10B981) else Color(0xFFF43F5E),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Crash Tombstones & Stall Reports
                Text("Recent Crash / Exit Tombstones", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0E18))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    val body = buildString {
                        if (tombstones.isEmpty()) {
                            append("No prior crashes or ANRs recorded.")
                        } else {
                            append(tombstones.joinToString("\n"))
                        }
                        if (!latestStall.isNullOrBlank()) {
                            append("\n\nLast UI Stall Trace:\n")
                            append(latestStall.take(400))
                        }
                    }
                    Text(
                        text = body,
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun DiagnosticGridRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = label, color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(text = value, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}

private fun yesNo(v: Boolean): String = if (v) "YES" else "NO"
