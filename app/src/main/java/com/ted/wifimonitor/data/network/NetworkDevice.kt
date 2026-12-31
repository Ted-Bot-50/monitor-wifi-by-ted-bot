package com.ted.wifimonitor.data.network

data class NetworkDevice(
    val ip: String,
    val hostname: String = "Desconocido",
    val latencyMs: Long = -1L,
    val openPorts: List<Int> = emptyList(),
    val ssdpServer: String? = null,
    val discoverySources: Set<String> = emptySet()
)
