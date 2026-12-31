package com.ted.wifimonitor.data.network

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs

enum class WifiBand(val label: String) { BAND_24("2.4 GHz"), BAND_5("5 GHz") }

data class NeighborNetwork(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val band: WifiBand
)

data class ChannelStat(
    val channel: Int,
    val band: WifiBand,
    val networkCount: Int,
    val saturationScore: Int,
    val isRecommended: Boolean = false
)

data class ChannelAnalysisResult(
    val networks: List<NeighborNetwork> = emptyList(),
    val stats24: List<ChannelStat> = emptyList(),
    val stats5: List<ChannelStat> = emptyList(),
    val bestChannel24: Int = 1,
    val bestChannel5: Int = 36,
    val isThrottled: Boolean = false
)

class WifiChannelAnalyzer(private val context: Context) {
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val channels5Ghz = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)
    private val nonOverlapping24 = listOf(1, 6, 11)

    @SuppressLint("MissingPermission")
    fun triggerScan(): Boolean = try { @Suppress("DEPRECATION") wifiManager.startScan() } catch (_: Exception) { false }

    @SuppressLint("MissingPermission")
    fun observeScans(): Flow<ChannelAnalysisResult> = callbackFlow {
        val emitCurrent: (Boolean) -> Unit = { throttled ->
            val raw = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
            trySend(analyzeResults(raw, throttled))
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val ok = intent?.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) ?: false
                emitCurrent(!ok)
            }
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        emitCurrent(false)
        triggerScan()
        awaitClose { runCatching { context.unregisterReceiver(receiver) } }
    }

    private fun analyzeResults(results: List<ScanResult>, throttled: Boolean): ChannelAnalysisResult {
        val neighbors = results.mapNotNull { scan ->
            val freq = scan.frequency
            val band = when (freq) {
                in 2400..2500 -> WifiBand.BAND_24
                in 5000..5900 -> WifiBand.BAND_5
                else -> return@mapNotNull null
            }
            val ch = freqToChannel(freq)
            if (ch == 0) return@mapNotNull null
            val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                scan.wifiSsid?.toString()?.removePrefix("\"")?.removeSuffix("\"")
            } else { @Suppress("DEPRECATION") scan.SSID }
            NeighborNetwork(
                ssid = rawSsid?.takeIf { it.isNotBlank() } ?: "(Red oculta)",
                bssid = scan.BSSID ?: "",
                rssiDbm = scan.level.coerceIn(-100, -20),
                frequencyMhz = freq,
                channel = ch,
                band = band
            )
        }.sortedByDescending { it.rssiDbm }

        val nets24 = neighbors.filter { it.band == WifiBand.BAND_24 }
        val nets5 = neighbors.filter { it.band == WifiBand.BAND_5 }

        val rawStats24 = (1..11).map { ch ->
            val direct = nets24.count { it.channel == ch }
            val interference = nets24.sumOf { net ->
                val dist = abs(net.channel - ch)
                if (dist <= 2) {
                    val w = when (dist) { 0 -> 1.0; 1 -> 0.65; else -> 0.30 }
                    ((net.rssiDbm + 100).coerceAtLeast(5) * w).toInt()
                } else 0
            }
            ChannelStat(ch, WifiBand.BAND_24, direct, (interference / 3).coerceIn(0, 100))
        }
        val best24 = rawStats24.filter { it.channel in nonOverlapping24 }.minByOrNull { it.saturationScore }?.channel ?: 1
        val finalStats24 = rawStats24.map { it.copy(isRecommended = it.channel == best24) }

        val rawStats5 = channels5Ghz.map { ch ->
            val onCh = nets5.filter { it.channel == ch }
            val interference = onCh.sumOf { (it.rssiDbm + 100).coerceAtLeast(5) }
            ChannelStat(ch, WifiBand.BAND_5, onCh.size, (interference / 2).coerceIn(0, 100))
        }
        val best5 = rawStats5.minByOrNull { it.saturationScore }?.channel ?: 36
        val finalStats5 = rawStats5.map { it.copy(isRecommended = it.channel == best5) }

        return ChannelAnalysisResult(neighbors, finalStats24, finalStats5, best24, best5, throttled)
    }

    private fun freqToChannel(freq: Int): Int = when {
        freq == 2484 -> 14
        freq in 2412..2472 -> (freq - 2407) / 5
        freq in 5170..5825 -> (freq - 5000) / 5
        else -> 0
    }
}
