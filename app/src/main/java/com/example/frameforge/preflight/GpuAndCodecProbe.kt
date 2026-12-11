// SPDX-License-Identifier: AGPL-3.0-only
// Inspired by AbsentMotion (https://github.com/Comett1225/AbsentMotion, Apache-2.0) and
// klipp (https://github.com/Flabbjaxaren/klipp, GPL-3.0-only) preflight capability scanning.
package com.example.frameforge.preflight

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Display
import android.view.WindowManager
import com.example.BuildConfig
import com.example.frameforge.nativecore.NativeEngine
import org.json.JSONObject
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import javax.microedition.khronos.opengles.GL10

/**
 * Hardware capability & codec scanner inspired by AbsentMotion (GpuCheck / VulkanProbe / VideoExport)
 * and klipp (DecodeCalibration). Executes strictly off the main thread.
 */
object GpuAndCodecProbe {

    private data class GlIdentity(val vendor: String, val renderer: String)

    private data class CodecCapabilitiesSummary(
        val supportsHevc: Boolean,
        val supportsAvc4k: Boolean,
        val maxWidth: Int,
        val maxHeight: Int,
        val exportFpsCeiling: Int,
        val maxConcurrentVideoDecoders: Int
    )

    fun buildCacheKey(): String {
        val code = if (Build.VERSION.SDK_INT >= 28) BuildConfig.VERSION_CODE.toLong() else 1L
        return "${Build.FINGERPRINT}|$code"
    }

    fun probeAll(context: Context, failureCount: Int, thermalStatus: String): HardwareProfile {
        val startNs = System.nanoTime()
        val warnings = mutableListOf<String>()

        val gl = runCatching { probeHeadlessGles() }.getOrElse {
            warnings += "OpenGL ES probe fell back: ${it.message}"
            GlIdentity("Unknown", "GLES Probe Unavailable")
        }

        val vulkanSupported = hasVulkanHardware(context)
        val agslSupported = Build.VERSION.SDK_INT >= 33
        val refreshHz = readDisplayRefreshHz(context)
        val (totalRamMb, memClassMb) = readMemoryStats(context)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

        val codecCaps = runCatching { probeVideoCodecs(totalRamMb) }.getOrElse {
            warnings += "MediaCodec probe fell back: ${it.message}"
            CodecCapabilitiesSummary(
                supportsHevc = false,
                supportsAvc4k = false,
                maxWidth = 1920,
                maxHeight = 1080,
                exportFpsCeiling = 30,
                maxConcurrentVideoDecoders = 2
            )
        }

        val tier = classifyGpuTier(
            renderer = gl.renderer,
            totalRamMb = totalRamMb,
            supportsHevc = codecCaps.supportsHevc,
            supports4k = codecCaps.supportsAvc4k,
            vulkan = vulkanSupported
        )

        val previewCeiling = computePreviewFpsCeiling(tier, refreshHz)
        val workerThreads = when (tier) {
            GpuTier.FLAGSHIP -> (cpuCores / 2).coerceIn(3, 6)
            GpuTier.HIGH -> (cpuCores / 2).coerceIn(2, 4)
            GpuTier.MID -> 2
            GpuTier.LOW -> 2
        }
        val cacheBudgetMb = (memClassMb / 4).coerceIn(24, 128)

        val (nativeOk, nativeDesc) = probeNativeEngineSafe()
        if (!nativeOk) {
            warnings += "Native Rust probe unavailable: $nativeDesc"
        }

        if (isGlitchyDriver(gl.renderer)) {
            warnings += "Driver advisory for ${gl.renderer}: using safe GLES shader path"
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        return HardwareProfile(
            cacheKey = buildCacheKey(),
            gpuTier = tier,
            gpuVendor = gl.vendor,
            gpuRenderer = gl.renderer,
            vulkanSupported = vulkanSupported,
            agslSupported = agslSupported,
            displayRefreshHz = refreshHz,
            previewFpsCeiling = previewCeiling,
            exportFpsCeiling = codecCaps.exportFpsCeiling,
            maxSafeWidth = codecCaps.maxWidth,
            maxSafeHeight = codecCaps.maxHeight,
            supportsHevc = codecCaps.supportsHevc,
            supportsAvc4k = codecCaps.supportsAvc4k,
            previewCacheBudgetMb = cacheBudgetMb,
            cpuCores = cpuCores,
            recommendedWorkerThreads = workerThreads,
            totalRamMb = totalRamMb,
            thermalStatus = thermalStatus,
            nativeEngineLoaded = nativeOk,
            nativeSummary = nativeDesc,
            probeStatus = ProbeStatus.READY,
            probeFailureCount = failureCount,
            probeDurationMs = elapsedMs,
            warnings = warnings,
            maxConcurrentVideoDecoders = codecCaps.maxConcurrentVideoDecoders
        )
    }

    internal fun classifyGpuTier(
        renderer: String,
        totalRamMb: Int,
        supportsHevc: Boolean,
        supports4k: Boolean,
        vulkan: Boolean
    ): GpuTier {
        val r = renderer.lowercase()
        val isFlagshipGpu = r.contains("adreno (tm) 7") || r.contains("adreno (tm) 8") ||
            r.contains("immortalis") || r.contains("mali-g7") || r.contains("mali-g6")
        return when {
            (isFlagshipGpu || (supports4k && supportsHevc)) && totalRamMb >= 7500 && vulkan -> GpuTier.FLAGSHIP
            supportsHevc && totalRamMb >= 5000 -> GpuTier.HIGH
            totalRamMb >= 3000 -> GpuTier.MID
            else -> GpuTier.LOW
        }
    }

    internal fun computePreviewFpsCeiling(tier: GpuTier, refreshHz: Float): Int {
        val hzInt = refreshHz.toInt().coerceIn(30, 144)
        return when (tier) {
            GpuTier.FLAGSHIP -> minOf(hzInt, 60)
            GpuTier.HIGH -> minOf(hzInt, 60)
            GpuTier.MID -> 30
            GpuTier.LOW -> 24
        }
    }

    private fun isGlitchyDriver(renderer: String): Boolean {
        return renderer.startsWith("Adreno (TM) 735") ||
            Regex("""^Mali-(G31|G51|G52|T\d+)""").containsMatchIn(renderer)
    }

    private fun hasVulkanHardware(context: Context): Boolean {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= 24) {
            pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 1) ||
                pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        } else {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun readDisplayRefreshHz(context: Context): Float {
        return runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                val dm = context.getSystemService(DisplayManager::class.java)
                dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.defaultDisplay?.refreshRate
            }
        }.getOrNull()?.takeIf { it in 24f..240f } ?: 60f
    }

    private fun readMemoryStats(context: Context): Pair<Int, Int> {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1024)
            val classMb = am.largeMemoryClass.coerceAtLeast(128)
            totalMb to classMb
        }.getOrDefault(4096 to 256)
    }

    private fun probeVideoCodecs(totalRamMb: Int): CodecCapabilitiesSummary {
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        val avcEncoders = all.filter {
            it.isEncoder && MediaFormat.MIMETYPE_VIDEO_AVC in it.supportedTypes
        }
        val hevcEncoders = all.filter {
            it.isEncoder && MediaFormat.MIMETYPE_VIDEO_HEVC in it.supportedTypes
        }
        val avcDecoders = all.filter {
            !it.isEncoder && MediaFormat.MIMETYPE_VIDEO_AVC in it.supportedTypes
        }

        val hwAvc = avcEncoders.firstOrNull { isHardwareAcceleratedCompat(it) } ?: avcEncoders.firstOrNull()
        val hwHevc = hevcEncoders.firstOrNull { isHardwareAcceleratedCompat(it) } ?: hevcEncoders.firstOrNull()
        val hwAvcDec = avcDecoders.firstOrNull { isHardwareAcceleratedCompat(it) } ?: avcDecoders.firstOrNull()

        val avcCaps = runCatching { hwAvc?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities }.getOrNull()
        val hevcCaps = runCatching { hwHevc?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)?.videoCapabilities }.getOrNull()
        val avcDecCaps = runCatching { hwAvcDec?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull()

        val rawMaxInstances = runCatching { avcDecCaps?.maxSupportedInstances }.getOrNull() ?: 4
        val ramCap = when {
            totalRamMb <= 4096 -> 2
            totalRamMb >= 7500 && rawMaxInstances >= 12 -> 6
            else -> 4
        }
        val maxConcurrentDecoders = rawMaxInstances.coerceIn(1, ramCap)

        val supportsAvc4k = avcCaps?.isSizeSupported(3840, 2160) == true
        val supportsHevc4k = hevcCaps?.isSizeSupported(3840, 2160) == true
        val supportsHevc = hwHevc != null && isHardwareAcceleratedCompat(hwHevc)

        val maxW = when {
            supportsAvc4k || supportsHevc4k -> 3840
            avcCaps?.isSizeSupported(2560, 1440) == true -> 2560
            else -> 1920
        }
        val maxH = when {
            maxW == 3840 -> 2160
            maxW == 2560 -> 1440
            else -> 1080
        }

        val rated1080Fps = runCatching {
            avcCaps?.getSupportedFrameRatesFor(1920, 1080)?.upper?.toInt()
        }.getOrNull() ?: 30
        val exportCeiling = when {
            rated1080Fps >= 60 -> 60
            rated1080Fps >= 30 -> 30
            else -> 24
        }

        return CodecCapabilitiesSummary(
            supportsHevc = supportsHevc,
            supportsAvc4k = supportsAvc4k,
            maxWidth = maxW,
            maxHeight = maxH,
            exportFpsCeiling = exportCeiling,
            maxConcurrentVideoDecoders = maxConcurrentDecoders
        )
    }

    private fun isHardwareAcceleratedCompat(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated
        } else {
            !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                !info.name.startsWith("c2.android.", ignoreCase = true)
        }
    }

    private fun probeNativeEngineSafe(): Pair<Boolean, String> {
        if (!NativeEngine.isNativeLoaded()) {
            return false to "libframeforge.so not loaded"
        }
        return try {
            val raw = NativeEngine.nativeProbeCapabilities(triggerTestPanic = false)
                ?: return false to "null native response"
            val json = JSONObject(raw)
            val ok = json.optBoolean("ok", false)
            val arch = json.optString("arch", "unknown")
            val threads = json.optInt("threads", 0)
            val tainted = json.optBoolean("tainted", false)
            ok to "arch=$arch threads=$threads tainted=$tainted"
        } catch (t: Throwable) {
            false to (t.message ?: t.javaClass.simpleName)
        }
    }

    private fun probeHeadlessGles(): GlIdentity {
        val egl = EGLContext.getEGL() as EGL10
        val display: EGLDisplay = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!egl.eglInitialize(display, version)) {
            return GlIdentity("Unknown", "EGL init failed")
        }
        val attribs = intArrayOf(
            EGL10.EGL_RED_SIZE, 8,
            EGL10.EGL_GREEN_SIZE, 8,
            EGL10.EGL_BLUE_SIZE, 8,
            EGL10.EGL_ALPHA_SIZE, 8,
            EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
            EGL10.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        egl.eglChooseConfig(display, attribs, configs, 1, numConfigs)
        val config = configs[0] ?: run {
            egl.eglTerminate(display)
            return GlIdentity("Unknown", "No EGLConfig")
        }
        val ctxAttribs = intArrayOf(0x3098, 2, EGL10.EGL_NONE)
        val context: EGLContext = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, ctxAttribs)
        val surfAttribs = intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE)
        val surface: EGLSurface = egl.eglCreatePbufferSurface(display, config, surfAttribs)
        var vendor = "Unknown"
        var renderer = "Unknown"
        try {
            if (egl.eglMakeCurrent(display, surface, surface, context)) {
                val gl = context.gl as GL10
                vendor = gl.glGetString(GL10.GL_VENDOR) ?: "Unknown"
                renderer = gl.glGetString(GL10.GL_RENDERER) ?: "Unknown"
            }
        } finally {
            egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
            egl.eglDestroySurface(display, surface)
            egl.eglDestroyContext(display, context)
            egl.eglTerminate(display)
        }
        return GlIdentity(vendor, renderer)
    }
}
