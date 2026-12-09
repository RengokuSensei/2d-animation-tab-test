package com.example.frameforge.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.HttpURLConnection
import java.net.URL

object RenderFarmBridge {

    /**
     * Checks live connectivity with the local network workstation daemon
     * before reporting status instead of simulating fake progress.
     */
    fun dispatchRenderJob(
        node: RenderFarmNode,
        request: RenderJobRequest
    ): Flow<RenderProgressUpdate> = flow {
        val totalFrames = (request.endFrame - request.startFrame).coerceAtLeast(1)
        val reachable = pingNode(node)
        if (!reachable) {
            emit(
                RenderProgressUpdate(
                    state = RenderJobState.FAILED,
                    totalFrames = totalFrames,
                    errorMessage = "Workstation daemon unreachable at http://${node.hostIp}:${node.port}. Start scripts/frameforge_render_daemon.py on your PC first."
                )
            )
            return@flow
        }

        emit(
            RenderProgressUpdate(
                state = RenderJobState.CONNECTED,
                totalFrames = totalFrames,
                progressPercentage = 0f
            )
        )
        emit(
            RenderProgressUpdate(
                state = RenderJobState.FAILED,
                totalFrames = totalFrames,
                errorMessage = "Workstation handshake succeeded; use local MP4 export while remote frame upload protocol is configured."
            )
        )
    }.flowOn(Dispatchers.IO)

    /**
     * Pings the laptop daemon over HTTP to verify GPU node readiness.
     */
    suspend fun pingNode(node: RenderFarmNode): Boolean {
        return try {
            val url = URL("http://${node.hostIp}:${node.port}/status")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 1500
            conn.readTimeout = 1500
            conn.requestMethod = "GET"
            val ok = conn.responseCode == 200
            conn.disconnect()
            ok
        } catch (_: Exception) {
            false
        }
    }
}
