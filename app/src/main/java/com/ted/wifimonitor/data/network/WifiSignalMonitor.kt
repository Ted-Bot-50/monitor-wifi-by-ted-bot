package com.ted.wifimonitor.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WifiSignalMonitor(private val context: Context) {
    fun observeSignal(intervalMs: Long = 1000L): Flow<WifiSignalSnapshot> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        var latestWifiInfo: WifiInfo? = null

        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { latestWifiInfo = caps.transportInfo as? WifiInfo }
                override fun onLost(network: Network) { latestWifiInfo = null }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) { latestWifiInfo = null }
            }
        }

        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        cm.registerNetworkCallback(request, callback)

        val pollingJob = launch {
            while (isActive) {
                val info = latestWifiInfo ?: @Suppress("DEPRECATION") wifiManager.connectionInfo
                if (info != null && info.networkId != -1) {
                    val cleanSsid = info.ssid?.removePrefix("\"")?.removeSuffix("\"") ?: "WiFi"
                    val rxSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.rxLinkSpeedMbps else info.linkSpeed
                    val txSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.txLinkSpeedMbps else info.linkSpeed
                    trySend(
                        WifiSignalSnapshot(
                            ssid = if (cleanSsid == "<unknown ssid>") "Red WiFi (sin permiso GPS)" else cleanSsid,
                            rssiDbm = info.rssi.coerceIn(-100, -20),
                            frequencyMhz = info.frequency,
                            linkSpeedMbps = info.linkSpeed,
                            rxLinkSpeedMbps = rxSpeed,
                            txLinkSpeedMbps = txSpeed
                        )
                    )
                } else {
                    trySend(WifiSignalSnapshot())
                }
                delay(intervalMs)
            }
        }
        awaitClose {
            pollingJob.cancel()
            try { cm.unregisterNetworkCallback(callback) } catch (_: Exception) {}
        }
    }
}
