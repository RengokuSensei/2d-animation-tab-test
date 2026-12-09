package com.example.frameforge.preflight

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Crash-safe startup probe guard adapted from AbsentMotion's GpuCheck pattern.
 * Tracks `probe_in_progress`, `probe_failures`, and last attempt timestamp so a native GPU driver
 * crash recovers via retries up to MAX_PROBE_FAILURES (3), then skips probing safely until
 * the user explicitly taps Re-scan.
 */
class ProbeGuard(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("frameforge_preflight_v1", Context.MODE_PRIVATE)

    data class StartupPlan(
        val cachedProfile: HardwareProfile?,
        val shouldRunProbe: Boolean,
        val skippedDueToFailures: Boolean,
        val failureCount: Int
    )

    fun evaluateStartup(cacheKey: String, forceRescan: Boolean): StartupPlan {
        if (forceRescan) {
            return StartupPlan(
                cachedProfile = null,
                shouldRunProbe = true,
                skippedDueToFailures = false,
                failureCount = 0
            )
        }

        val cached = readCachedProfile(cacheKey)
        if (cached != null) {
            return StartupPlan(
                cachedProfile = cached,
                shouldRunProbe = false,
                skippedDueToFailures = false,
                failureCount = 0
            )
        }

        val failures = prefs.getInt(KEY_FAILURES, 0)
        val inProgress = prefs.getBoolean(KEY_IN_PROGRESS, false)
        return judgeFailureState(
            failures = failures,
            wasInProgress = inProgress
        )
    }

    fun markProbeStarting() {
        val nextFailures = prefs.getInt(KEY_FAILURES, 0) + 1
        // Synchronous commit so crash during native/EGL probe is guaranteed durable on disk
        prefs.edit()
            .putBoolean(KEY_IN_PROGRESS, true)
            .putInt(KEY_FAILURES, nextFailures)
            .putLong(KEY_LAST_ATTEMPT_MS, System.currentTimeMillis())
            .commit()
    }

    fun markProbeSucceeded(profile: HardwareProfile) {
        prefs.edit()
            .putBoolean(KEY_IN_PROGRESS, false)
            .putInt(KEY_FAILURES, 0)
            .putString(KEY_CACHE_PREFIX + profile.cacheKey, profile.toJson().toString())
            .apply()
    }

    fun markProbeFailed() {
        prefs.edit()
            .putBoolean(KEY_IN_PROGRESS, false)
            .apply()
    }

    fun resetForManualRescan(cacheKey: String) {
        prefs.edit()
            .putBoolean(KEY_IN_PROGRESS, false)
            .putInt(KEY_FAILURES, 0)
            .remove(KEY_CACHE_PREFIX + cacheKey)
            .commit()
    }

    fun currentFailureCount(): Int = prefs.getInt(KEY_FAILURES, 0)

    private fun readCachedProfile(cacheKey: String): HardwareProfile? {
        val raw = prefs.getString(KEY_CACHE_PREFIX + cacheKey, null) ?: return null
        return runCatching { HardwareProfile.fromJson(JSONObject(raw)) }.getOrNull()
    }

    companion object {
        const val MAX_PROBE_FAILURES = 3
        private const val KEY_IN_PROGRESS = "probe_in_progress"
        private const val KEY_FAILURES = "probe_failures"
        private const val KEY_LAST_ATTEMPT_MS = "probe_last_attempt_ms"
        private const val KEY_CACHE_PREFIX = "cached_hw_"

        /**
         * Pure decision logic so unit tests can assert retry-up-to-3 vs skip-after-3 cleanly.
         */
        fun judgeFailureState(failures: Int, wasInProgress: Boolean): StartupPlan {
            val effectiveFailures = if (wasInProgress) maxOf(failures, 1) else failures
            return if (effectiveFailures >= MAX_PROBE_FAILURES) {
                StartupPlan(
                    cachedProfile = null,
                    shouldRunProbe = false,
                    skippedDueToFailures = true,
                    failureCount = effectiveFailures
                )
            } else {
                StartupPlan(
                    cachedProfile = null,
                    shouldRunProbe = true,
                    skippedDueToFailures = false,
                    failureCount = effectiveFailures
                )
            }
        }
    }
}
