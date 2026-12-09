package com.example.frameforge.preflight

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Single lightweight bridge connecting the standalone preflight/ package to Home & Studio UI
 * without adding hardware probe logic or state bloat inside StudioViewModel.
 */
object HardwareDiagnosticsBridge {
    val profileFlow: StateFlow<HardwareProfile?> = HardwareScanner.profile
    val isScanningFlow: StateFlow<Boolean> = HardwareScanner.isScanning

    fun ensureScanned(context: Context) {
        HardwareScanner.scanIfNeeded(context, forceRescan = false)
    }

    fun rescanNow(context: Context) {
        HardwareScanner.scanIfNeeded(context, forceRescan = true)
    }

    fun applyHardwareSafeDefaults(profile: HardwareProfile?): Pair<Int, Int> {
        if (profile == null) return 1920 to 24
        val defaultWidth = if (profile.gpuTier == GpuTier.LOW) 1280 else 1920
        val defaultFps = 24.coerceAtMost(profile.exportFpsCeiling)
        return defaultWidth to defaultFps
    }
}
