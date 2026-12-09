package com.example.frameforge.preflight

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.example.frameforge.log.AppLogger
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Thermal monitoring, foreground-aware main-thread StallWatch (no false background alerts),
 * and API 30+ ApplicationExitInfo crash tombstones inspired by AbsentMotion + klipp.
 */
object ThermalAndStallMonitor {

    private val stallWatchStarted = AtomicBoolean(false)
    private val activeActivities = AtomicInteger(0)
    private val lastStallLogMs = AtomicLong(0L)
    const val STALL_THRESHOLD_MS = 2_500L
    const val STALL_COOLDOWN_MS = 30_000L

    fun readThermalStatusLabel(context: Context): String {
        if (Build.VERSION.SDK_INT < 29) return "Unsupported (<API 29)"
        return runCatching {
            val pm = context.getSystemService(PowerManager::class.java) ?: return "Unavailable"
            mapThermalStatus(pm.currentThermalStatus)
        }.getOrDefault("Unavailable")
    }

    internal fun mapThermalStatus(code: Int): String = when (code) {
        PowerManager.THERMAL_STATUS_NONE -> "Nominal"
        PowerManager.THERMAL_STATUS_LIGHT -> "Light"
        PowerManager.THERMAL_STATUS_MODERATE -> "Moderate (Consider lower preview FPS)"
        PowerManager.THERMAL_STATUS_SEVERE -> "Severe (Throttling active)"
        PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown Imminent"
        else -> "Nominal ($code)"
    }

    fun startStallWatch(context: Context) {
        if (!stallWatchStarted.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val outFile = File(appCtx.filesDir, "frameforge_logs/stall_latest.txt")

        (appCtx as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { activeActivities.incrementAndGet() }
            override fun onActivityStopped(activity: Activity) {
                if (activeActivities.decrementAndGet() < 0) activeActivities.set(0)
            }
            override fun onActivityCreated(a: Activity, s: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })

        val mainHandler = Handler(Looper.getMainLooper())
        Thread({
            while (true) {
                if (activeActivities.get() <= 0) {
                    Thread.sleep(STALL_THRESHOLD_MS)
                    continue
                }
                val pingAt = System.currentTimeMillis()
                val answered = AtomicBoolean(false)
                mainHandler.post { answered.set(true) }
                Thread.sleep(STALL_THRESHOLD_MS)
                if (answered.get() || activeActivities.get() <= 0) continue

                val now = System.currentTimeMillis()
                if (now - lastStallLogMs.get() >= STALL_COOLDOWN_MS) {
                    lastStallLogMs.set(now)
                    val blockedMs = now - pingAt
                    val stack = Looper.getMainLooper().thread.stackTrace
                        .take(36)
                        .joinToString("\n") { "  at $it" }
                    val report = "${now}\nMain thread stalled > ${blockedMs}ms:\n$stack\n"
                    runCatching {
                        outFile.parentFile?.mkdirs()
                        outFile.writeText(report)
                    }
                    AppLogger.w("STALL_WATCH", "UI thread stall detected (${blockedMs}ms)")
                }
                while (!answered.get()) {
                    Thread.sleep(250L)
                }
            }
        }, "ff-stall-watch").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    fun readLatestStallTrace(context: Context): String? {
        val file = File(context.applicationContext.filesDir, "frameforge_logs/stall_latest.txt")
        return if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    fun readRecentCrashTombstones(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.getHistoricalProcessExitReasons(context.packageName, 0, 8).mapNotNull { info ->
                val reason = info.reason
                val isBad = reason == android.app.ApplicationExitInfo.REASON_CRASH ||
                    reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    reason == android.app.ApplicationExitInfo.REASON_ANR ||
                    reason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY
                if (!isBad) return@mapNotNull null
                val reasonLabel = when (reason) {
                    android.app.ApplicationExitInfo.REASON_CRASH -> "CRASH"
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
                    android.app.ApplicationExitInfo.REASON_ANR -> "ANR"
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEM_LMK"
                    else -> "REASON_$reason"
                }
                val ts = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
                    .format(java.util.Date(info.timestamp))
                "$ts · $reasonLabel (pid=${info.pid}) · ${info.description ?: "no description"}"
            }
        }.getOrDefault(emptyList())
    }
}
