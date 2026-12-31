package com.ted.wifimonitor.data.network

data class WifiSignalSnapshot(
    val ssid: String = "Desconectado",
    val rssiDbm: Int = -100,
    val frequencyMhz: Int = 0,
    val linkSpeedMbps: Int = 0,
    val rxLinkSpeedMbps: Int = 0,
    val txLinkSpeedMbps: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val band: String
        get() = when (frequencyMhz) {
            in 2400..2500 -> "2.4 GHz"
            in 5000..5900 -> "5 GHz"
            in 5925..7125 -> "6 GHz"
            else -> "--"
        }
    val channel: Int
        get() = when {
            frequencyMhz == 2484 -> 14
            frequencyMhz in 2412..2472 -> (frequencyMhz - 2407) / 5
            frequencyMhz in 5170..5825 -> (frequencyMhz - 5000) / 5
            frequencyMhz in 5955..7115 -> (frequencyMhz - 5950) / 5
            else -> 0
        }
    val qualityLabel: String
        get() = when {
            rssiDbm >= -50 -> "Excelente"
            rssiDbm >= -65 -> "Buena"
            rssiDbm >= -75 -> "Regular"
            rssiDbm >= -85 -> "Débil"
            else -> "Crítica"
        }
}
