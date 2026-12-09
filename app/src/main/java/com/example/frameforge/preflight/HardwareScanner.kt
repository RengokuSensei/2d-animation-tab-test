package com.example.frameforge.preflight

import android.content.Context
import com.example.frameforge.nativecore.NativeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Coordinates cached hardware preflight scans off the main thread so cold launch remains fast.
 * Enforces ProbeGuard failure-counter gating and updates EngineThreads cleanly.
 */
object HardwareScanner {

    private const val PROBE_TIMEOUT_MS = 2_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _profile = MutableStateFlow<HardwareProfile?>(null)
    val profile: StateFlow<HardwareProfile?> = _profile.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    data class NativePanicTestResult(
        val success: Boolean,
        val caughtPanicTainted: Boolean,
        val resetRecovered: Boolean,
        val detail: String
    )

    fun scanIfNeeded(context: Context, forceRescan: Boolean = false) {
        val appCtx = context.applicationContext
        ThermalAndStallMonitor.startStallWatch(appCtx)

        scope.launch {
            if (_isScanning.value && !forceRescan) return@launch
            _isScanning.value = true
            try {
                val guard = ProbeGuard(appCtx)
                val cacheKey = GpuAndCodecProbe.buildCacheKey()
                if (forceRescan) {
                    guard.resetForManualRescan(cacheKey)
                }

                val plan = guard.evaluateStartup(cacheKey, forceRescan)
                val thermal = ThermalAndStallMonitor.readThermalStatusLabel(appCtx)

                val resolved: HardwareProfile = when {
                    plan.cachedProfile != null -> {
                        plan.cachedProfile.copy(thermalStatus = thermal)
                    }
                    !plan.shouldRunProbe -> {
                        HardwareProfile.safeFallback(
                            cacheKey = cacheKey,
                            status = ProbeStatus.SKIPPED_AFTER_FAILURES,
                            failureCount = plan.failureCount,
                            thermalStatus = thermal,
                            warnings = listOf("Hardware probes skipped after ${plan.failureCount} failures — tap Re-scan to retry")
                        )
                    }
                    else -> {
                        guard.markProbeStarting()
                        val probed = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                            GpuAndCodecProbe.probeAll(appCtx, plan.failureCount, thermal)
                        }
                        if (probed != null) {
                            guard.markProbeSucceeded(probed)
                            probed
                        } else {
                            guard.markProbeFailed()
                            HardwareProfile.safeFallback(
                                cacheKey = cacheKey,
                                status = ProbeStatus.FALLBACK,
                                failureCount = guard.currentFailureCount(),
                                thermalStatus = thermal,
                                warnings = listOf("Hardware scan timed out (${PROBE_TIMEOUT_MS}ms) — safe defaults applied")
                            )
                        }
                    }
                }

                EngineThreads.configureFromProfile(resolved)
                _profile.value = resolved
            } finally {
                _isScanning.value = false
            }
        }
    }

    /**
     * Triggers a controlled native Rust panic via JNI, verifies catch_unwind sets the tainted
     * latch cleanly without crashing the JVM, verifies subsequent blocked calls return null/error,
     * and clears the latch cleanly via nativeResetPanicLatch().
     */
    fun runNativePanicSelfTest(): NativePanicTestResult {
        if (!NativeEngine.isNativeLoaded()) {
            return NativePanicTestResult(
                success = false,
                caughtPanicTainted = false,
                resetRecovered = false,
                detail = "libframeforge.so failed to load"
            )
        }
        return try {
            NativeEngine.nativeResetPanicLatch()
            val panicRaw = NativeEngine.nativeProbeCapabilities(triggerTestPanic = true)
                ?: return NativePanicTestResult(false, false, false, "Null panic test response")
            val panicJson = JSONObject(panicRaw)
            val caughtTainted = !panicJson.optBoolean("ok", true) && panicJson.optBoolean("tainted", false)

            // Confirm tainted latch blocks untainted work until reset
            val blockedRaw = NativeEngine.nativeProbeCapabilities(triggerTestPanic = false)
            val blockedStillTainted = blockedRaw?.let { JSONObject(it).optBoolean("tainted", false) } == true

            val resetOk = NativeEngine.nativeResetPanicLatch()
            val afterRaw = NativeEngine.nativeProbeCapabilities(triggerTestPanic = false)
            val recovered = afterRaw?.let {
                val j = JSONObject(it)
                j.optBoolean("ok", false) && !j.optBoolean("tainted", true)
            } == true

            val ok = caughtTainted && blockedStillTainted && resetOk && recovered
            NativePanicTestResult(
                success = ok,
                caughtPanicTainted = caughtTainted,
                resetRecovered = recovered,
                detail = if (ok) {
                    "Panic caught -> latch tainted -> work blocked -> reset recovered"
                } else {
                    "Unexpected panic state: caught=$caughtTainted blocked=$blockedStillTainted recovered=$recovered"
                }
            )
        } catch (t: Throwable) {
            NativePanicTestResult(false, false, false, "Exception: ${t.message}")
        }
    }
}
