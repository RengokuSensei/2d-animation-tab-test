package com.example.frameforge.preflight

import org.json.JSONArray
import org.json.JSONObject

enum class GpuTier(val label: String) {
    LOW("Low"),
    MID("Mid"),
    HIGH("High"),
    FLAGSHIP("Flagship")
}

enum class ProbeStatus(val label: String) {
    READY("Live Scan Ready"),
    CACHED("Cached Profile"),
    SKIPPED_AFTER_FAILURES("Probes skipped after 3 failures — tap Re-scan to retry"),
    FALLBACK("Safe Fallback")
}

/**
 * Hardware capability profile computed once per (fingerprint, versionCode) and cached on disk.
 * Splits display refresh, live preview FPS ceiling, and hardware export FPS ceiling cleanly.
 */
data class HardwareProfile(
    val cacheKey: String,
    val gpuTier: GpuTier,
    val gpuVendor: String,
    val gpuRenderer: String,
    val vulkanSupported: Boolean,
    val agslSupported: Boolean,
    val displayRefreshHz: Float,
    val previewFpsCeiling: Int,
    val exportFpsCeiling: Int,
    val maxSafeWidth: Int,
    val maxSafeHeight: Int,
    val supportsHevc: Boolean,
    val supportsAvc4k: Boolean,
    val previewCacheBudgetMb: Int,
    val cpuCores: Int,
    val recommendedWorkerThreads: Int,
    val totalRamMb: Int,
    val thermalStatus: String,
    val nativeEngineLoaded: Boolean,
    val nativeSummary: String,
    val probeStatus: ProbeStatus,
    val probeFailureCount: Int,
    val probeDurationMs: Long,
    val warnings: List<String> = emptyList(),
    val maxConcurrentVideoDecoders: Int = 2
) {
    /**
     * Soft guardrail check for NewProjectWizardDialog: pre-selects safe defaults, and warns clearly
     * ("may be slow") without locking power users out of higher targets.
     */
    fun wizardRiskWarning(targetWidth: Int, targetHeight: Int, targetFps: Int): String? {
        val pixels = targetWidth.toLong() * targetHeight.toLong()
        val safePixels = maxSafeWidth.toLong() * maxSafeHeight.toLong()
        val overRes = pixels > safePixels
        val overFps = targetFps > exportFpsCeiling
        return when {
            overRes && overFps ->
                "May be slow on ${gpuTier.label} hardware (safe limit ${maxSafeWidth}×${maxSafeHeight} @ ${exportFpsCeiling}fps)"
            overRes ->
                "${targetWidth}×${targetHeight} exceeds safe export limit (${maxSafeWidth}×${maxSafeHeight}) and may be slow"
            overFps ->
                "${targetFps}fps exceeds rated encoder ceiling (${exportFpsCeiling}fps) and may drop frames"
            else -> null
        }
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("cacheKey", cacheKey)
            put("gpuTier", gpuTier.name)
            put("gpuVendor", gpuVendor)
            put("gpuRenderer", gpuRenderer)
            put("vulkanSupported", vulkanSupported)
            put("agslSupported", agslSupported)
            put("displayRefreshHz", displayRefreshHz.toDouble())
            put("previewFpsCeiling", previewFpsCeiling)
            put("exportFpsCeiling", exportFpsCeiling)
            put("maxSafeWidth", maxSafeWidth)
            put("maxSafeHeight", maxSafeHeight)
            put("supportsHevc", supportsHevc)
            put("supportsAvc4k", supportsAvc4k)
            put("previewCacheBudgetMb", previewCacheBudgetMb)
            put("cpuCores", cpuCores)
            put("recommendedWorkerThreads", recommendedWorkerThreads)
            put("totalRamMb", totalRamMb)
            put("thermalStatus", thermalStatus)
            put("nativeEngineLoaded", nativeEngineLoaded)
            put("nativeSummary", nativeSummary)
            put("probeStatus", probeStatus.name)
            put("probeFailureCount", probeFailureCount)
            put("probeDurationMs", probeDurationMs)
            put("warnings", JSONArray(warnings))
            put("maxConcurrentVideoDecoders", maxConcurrentVideoDecoders)
        }
    }

    companion object {
        fun fromJson(json: JSONObject): HardwareProfile? {
            return try {
                val warnArr = json.optJSONArray("warnings")
                val warns = mutableListOf<String>()
                if (warnArr != null) {
                    for (i in 0 until warnArr.length()) {
                        warns.add(warnArr.optString(i))
                    }
                }
                HardwareProfile(
                    cacheKey = json.getString("cacheKey"),
                    gpuTier = GpuTier.valueOf(json.optString("gpuTier", GpuTier.MID.name)),
                    gpuVendor = json.optString("gpuVendor", "Unknown"),
                    gpuRenderer = json.optString("gpuRenderer", "Unknown"),
                    vulkanSupported = json.optBoolean("vulkanSupported", false),
                    agslSupported = json.optBoolean("agslSupported", false),
                    displayRefreshHz = json.optDouble("displayRefreshHz", 60.0).toFloat(),
                    previewFpsCeiling = json.optInt("previewFpsCeiling", 30),
                    exportFpsCeiling = json.optInt("exportFpsCeiling", 30),
                    maxSafeWidth = json.optInt("maxSafeWidth", 1920),
                    maxSafeHeight = json.optInt("maxSafeHeight", 1080),
                    supportsHevc = json.optBoolean("supportsHevc", false),
                    supportsAvc4k = json.optBoolean("supportsAvc4k", false),
                    previewCacheBudgetMb = json.optInt("previewCacheBudgetMb", 48),
                    cpuCores = json.optInt("cpuCores", 4),
                    recommendedWorkerThreads = json.optInt("recommendedWorkerThreads", 2),
                    totalRamMb = json.optInt("totalRamMb", 4096),
                    thermalStatus = json.optString("thermalStatus", "Nominal"),
                    nativeEngineLoaded = json.optBoolean("nativeEngineLoaded", false),
                    nativeSummary = json.optString("nativeSummary", ""),
                    probeStatus = ProbeStatus.CACHED,
                    probeFailureCount = json.optInt("probeFailureCount", 0),
                    probeDurationMs = json.optLong("probeDurationMs", 0L),
                    warnings = warns,
                    maxConcurrentVideoDecoders = json.optInt("maxConcurrentVideoDecoders", 2).coerceIn(1, 8)
                )
            } catch (_: Exception) {
                null
            }
        }

        fun safeFallback(
            cacheKey: String,
            status: ProbeStatus = ProbeStatus.FALLBACK,
            failureCount: Int = 0,
            thermalStatus: String = "Nominal",
            warnings: List<String> = emptyList()
        ): HardwareProfile {
            return HardwareProfile(
                cacheKey = cacheKey,
                gpuTier = GpuTier.MID,
                gpuVendor = "Unknown",
                gpuRenderer = "Fallback Profile",
                vulkanSupported = false,
                agslSupported = false,
                displayRefreshHz = 60f,
                previewFpsCeiling = 30,
                exportFpsCeiling = 30,
                maxSafeWidth = 1920,
                maxSafeHeight = 1080,
                supportsHevc = false,
                supportsAvc4k = false,
                previewCacheBudgetMb = 48,
                cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2),
                recommendedWorkerThreads = 2,
                totalRamMb = 4096,
                thermalStatus = thermalStatus,
                nativeEngineLoaded = false,
                nativeSummary = "Probe skipped",
                probeStatus = status,
                probeFailureCount = failureCount,
                probeDurationMs = 0L,
                warnings = warnings
            )
        }
    }
}
