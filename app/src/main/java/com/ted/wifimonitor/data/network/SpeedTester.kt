package com.ted.wifimonitor.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

class SpeedTester {
    private val pingUrl = "https://speed.cloudflare.com/__down?bytes=0"
    private val downloadUrl = "https://speed.cloudflare.com/__down?bytes=25000000"
    private val uploadUrl = "https://speed.cloudflare.com/__up"

    fun runTest(): Flow<SpeedTestState> = flow {
        var state = SpeedTestState(phase = SpeedTestPhase.PING, progress = 0.05f)
        emit(state)
        try {
            val (ping, jitter) = measurePingAndJitter(8)
            state = state.copy(pingMs = ping, jitterMs = jitter, phase = SpeedTestPhase.DOWNLOAD, progress = 0.20f)
            emit(state)

            measureDownload { mbps, dlProgress ->
                state = state.copy(downloadMbps = mbps, progress = 0.20f + (dlProgress * 0.45f))
                emit(state)
            }

            state = state.copy(phase = SpeedTestPhase.UPLOAD, progress = 0.65f)
            emit(state)

            measureUpload(10_000_000L) { mbps, ulProgress ->
                state = state.copy(uploadMbps = mbps, progress = 0.65f + (ulProgress * 0.35f))
                emit(state)
            }

            emit(state.copy(phase = SpeedTestPhase.DONE, progress = 1f))
        } catch (e: Exception) {
            emit(state.copy(phase = SpeedTestPhase.ERROR, errorMessage = e.localizedMessage ?: "Error de conexión"))
        }
    }.flowOn(Dispatchers.IO)

    private fun measurePingAndJitter(samples: Int): Pair<Double, Double> {
        val latencies = mutableListOf<Double>()
        runCatching { singlePing() }
        repeat(samples) {
            val ms = singlePing()
            if (ms > 0) latencies.add(ms)
        }
        if (latencies.isEmpty()) return 0.0 to 0.0
        val jitter = if (latencies.size > 1) latencies.zipWithNext { a, b -> abs(a - b) }.average() else 0.0
        return latencies.average() to jitter
    }

    private fun singlePing(): Double {
        val startNs = System.nanoTime()
        val conn = (URL(pingUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 4000; readTimeout = 4000; useCaches = false
        }
        return try { conn.responseCode; (System.nanoTime() - startNs) / 1_000_000.0 } finally { conn.disconnect() }
    }

    private suspend fun measureDownload(onUpdate: suspend (Double, Float) -> Unit) {
        val expectedBytes = 25_000_000L
        val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 8000; readTimeout = 15000; useCaches = false
        }
        try {
            val buffer = ByteArray(32 * 1024)
            var totalRead = 0L
            val startNs = System.nanoTime()
            var lastEmitNs = startNs
            BufferedInputStream(conn.inputStream).use { input ->
                while (currentCoroutineContext().isActive) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    totalRead += read
                    val nowNs = System.nanoTime()
                    if (nowNs - lastEmitNs >= 150_000_000L) {
                        val sec = (nowNs - startNs) / 1_000_000_000.0
                        onUpdate((totalRead * 8.0) / (sec * 1_000_000.0), (totalRead.toFloat() / expectedBytes).coerceIn(0f, 1f))
                        lastEmitNs = nowNs
                    }
                }
            }
            val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.01)
            onUpdate((totalRead * 8.0) / (totalSec * 1_000_000.0), 1f)
        } finally { conn.disconnect() }
    }

    private suspend fun measureUpload(totalBytes: Long, onUpdate: suspend (Double, Float) -> Unit) {
        val conn = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 8000; readTimeout = 15000; useCaches = false
            setFixedLengthStreamingMode(totalBytes)
            setRequestProperty("Content-Type", "application/octet-stream")
        }
        try {
            val chunk = ByteArray(32 * 1024) { 0x5A }
            var totalSent = 0L
            val startNs = System.nanoTime()
            var lastEmitNs = startNs
            conn.outputStream.use { output ->
                while (totalSent < totalBytes && currentCoroutineContext().isActive) {
                    val toWrite = minOf(chunk.size.toLong(), totalBytes - totalSent).toInt()
                    output.write(chunk, 0, toWrite)
                    totalSent += toWrite
                    val nowNs = System.nanoTime()
                    if (nowNs - lastEmitNs >= 150_000_000L) {
                        val sec = (nowNs - startNs) / 1_000_000_000.0
                        onUpdate((totalSent * 8.0) / (sec * 1_000_000.0), (totalSent.toFloat() / totalBytes).coerceIn(0f, 1f))
                        lastEmitNs = nowNs
                    }
                }
                output.flush()
            }
            conn.responseCode
            val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.01)
            onUpdate((totalSent * 8.0) / (totalSec * 1_000_000.0), 1f)
        } finally { conn.disconnect() }
    }
}
