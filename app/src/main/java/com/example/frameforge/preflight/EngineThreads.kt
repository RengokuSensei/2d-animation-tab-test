package com.example.frameforge.preflight

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bounded multi-thread worker pools sized dynamically from the device's HardwareProfile.
 * Separates frame decoding, cel rendering, audio DSP, and MP4 export off the 144Hz UI ink thread.
 */
object EngineThreads {

    @Volatile
    private var workerCount: Int = 2

    private val threadCounter = AtomicInteger(1)

    @Volatile
    var decodeDispatcher: CoroutineDispatcher = newFixedPool("ff-decode", 2)
        private set

    @Volatile
    var renderDispatcher: CoroutineDispatcher = newFixedPool("ff-render", 2)
        private set

    @Volatile
    var audioDispatcher: CoroutineDispatcher = newFixedPool("ff-audio", 1)
        private set

    @Volatile
    var exportDispatcher: CoroutineDispatcher = newFixedPool("ff-export", 1)
        private set

    @Volatile
    private var configuredForTier: GpuTier? = null

    @Synchronized
    fun configureFromProfile(profile: HardwareProfile) {
        if (configuredForTier == profile.gpuTier && workerCount == profile.recommendedWorkerThreads) {
            return
        }
        configuredForTier = profile.gpuTier
        workerCount = profile.recommendedWorkerThreads.coerceIn(2, 6)
        decodeDispatcher = newFixedPool("ff-decode", workerCount)
        renderDispatcher = newFixedPool("ff-render", workerCount)
    }

    fun currentWorkerCount(): Int = workerCount

    fun summaryLabel(): String =
        "Decode=${workerCount}T · Render=${workerCount}T · Audio=1T · Export=1T"

    private fun newFixedPool(prefix: String, nThreads: Int): CoroutineDispatcher {
        val safe = nThreads.coerceAtLeast(1)
        return Executors.newFixedThreadPool(safe) { runnable ->
            Thread(runnable, "$prefix-${threadCounter.getAndIncrement()}").apply {
                isDaemon = true
            }
        }.asCoroutineDispatcher()
    }
}
