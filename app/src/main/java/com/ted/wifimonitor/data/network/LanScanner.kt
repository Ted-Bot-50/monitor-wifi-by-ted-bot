package com.ted.wifimonitor.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.*
import java.util.concurrent.ConcurrentHashMap

class LanScanner(private val context: Context) {

    private val probePorts = listOf(80, 443, 445, 62078, 8080, 5353)
    private val mdnsServices = listOf("_http._tcp.", "_googlecast._tcp.", "_airplay._tcp.", "_smb._tcp.", "_ipp._tcp.")

    fun scanNetwork(): Flow<List<NetworkDevice>> = channelFlow {
        val subnetPrefix = getLocalSubnetPrefix() ?: run {
            send(emptyList())
            return@channelFlow
        }
        val devicesMap = ConcurrentHashMap<String, NetworkDevice>()
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val multicastLock = wifiManager.createMulticastLock("LanScannerMulticastLock").apply {
            setReferenceCounted(true)
            acquire()
        }
        try {
            coroutineScope {
                val ssdpJob = launch(Dispatchers.IO) {
                    discoverSsdp { ip, serverInfo ->
                        devicesMap.compute(ip) { _, existing ->
                            (
cat << 'EOF' > app/src/main/java/com/ted/wifimonitor/data/network/LanScanner.kt
package com.ted.wifimonitor.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.*
import java.util.concurrent.ConcurrentHashMap

class LanScanner(private val context: Context) {

    private val probePorts = listOf(80, 443, 445, 62078, 8080, 5353)
    private val mdnsServices = listOf("_http._tcp.", "_googlecast._tcp.", "_airplay._tcp.", "_smb._tcp.", "_ipp._tcp.")

    fun scanNetwork(): Flow<List<NetworkDevice>> = channelFlow {
        val subnetPrefix = getLocalSubnetPrefix() ?: run {
            send(emptyList())
            return@channelFlow
        }
        val devicesMap = ConcurrentHashMap<String, NetworkDevice>()
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val multicastLock = wifiManager.createMulticastLock("LanScannerMulticastLock").apply {
            setReferenceCounted(true)
            acquire()
        }
        try {
            coroutineScope {
                val ssdpJob = launch(Dispatchers.IO) {
                    discoverSsdp { ip, serverInfo ->
                        devicesMap.compute(ip) { _, existing ->
                            (existing ?: NetworkDevice(ip = ip)).copy(
                                ssdpServer = serverInfo,
                                discoverySources = (existing?.discoverySources ?: emptySet()) + "SSDP"
                            )
                        }
                        trySend(devicesMap.values.sortedBy { ipToInt(it.ip) })
                    }
                }
                val mdnsJob = launch(Dispatchers.IO) {
                    discoverMdns(3000L) { ip, serviceName ->
                        devicesMap.compute(ip) { _, existing ->
                            val currentName = existing?.hostname
                            val bestName = if (currentName.isNullOrBlank() || currentName == "Desconocido") serviceName else currentName
                            (existing ?: NetworkDevice(ip = ip)).copy(
                                hostname = bestName,
                                discoverySources = (existing?.discoverySources ?: emptySet()) + "mDNS"
                            )
                        }
                        trySend(devicesMap.values.sortedBy { ipToInt(it.ip) })
                    }
                }
                val semaphore = Semaphore(50)
                val sweepJobs = (1..254).map { host ->
                    launch(Dispatchers.IO) {
                        semaphore.withPermit {
                            val ip = "$subnetPrefix$host"
                            val probeResult = probeHost(ip)
                            if (probeResult != null) {
                                devicesMap.compute(ip) { _, existing ->
                                    val resolvedName = if (existing?.hostname != null && existing.hostname != "Desconocido") existing.hostname else probeResult.hostname
                                    (existing ?: probeResult).copy(
                                        hostname = resolvedName,
                                        latencyMs = probeResult.latencyMs,
                                        openPorts = probeResult.openPorts,
                                        discoverySources = (existing?.discoverySources ?: emptySet()) + probeResult.discoverySources
                                    )
                                }
                                trySend(devicesMap.values.sortedBy { ipToInt(it.ip) })
                            }
                        }
                    }
                }
                sweepJobs.joinAll()
                ssdpJob.join()
                mdnsJob.join()
            }
        } finally {
            if (multicastLock.isHeld) multicastLock.release()
        }
    }

    private fun probeHost(ip: String): NetworkDevice? {
        val startTime = System.currentTimeMillis()
        var isAlive = false
        val sources = mutableSetOf<String>()
        val openPorts = mutableListOf<Int>()
        val inetAddress = try { InetAddress.getByName(ip) } catch (e: Exception) { return null }

        if (try { inetAddress.isReachable(250) } catch (e: Exception) { false }) {
            isAlive = true
            sources.add("ICMP")
        }
        for (port in probePorts) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), 180)
                    isAlive = true
                    openPorts.add(port)
                    sources.add("TCP")
                }
            } catch (e: ConnectException) {
                isAlive = true
                sources.add("TCP-RST")
            } catch (_: Exception) {}
        }
        if (!isAlive) return null

        val latency = System.currentTimeMillis() - startTime
        val reverseDns = try {
            val hostName = inetAddress.canonicalHostName
            if (hostName != ip) hostName else "Desconocido"
        } catch (_: Exception) { "Desconocido" }

        return NetworkDevice(ip = ip, hostname = reverseDns, latencyMs = latency, openPorts = openPorts, discoverySources = sources)
    }

    private fun discoverSsdp(onFound: (ip: String, server: String) -> Unit) {
        val mSearchPayload = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n").toByteArray()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply { soTimeout = 2500 }
            val sendPacket = DatagramPacket(mSearchPayload, mSearchPayload.size, InetAddress.getByName("239.255.255.250"), 1900)
            socket.send(sendPacket)
            val endTime = System.currentTimeMillis() + 2500
            val buffer = ByteArray(2048)
            while (System.currentTimeMillis() < endTime) {
                val receivePacket = DatagramPacket(buffer, buffer.size)
                socket.receive(receivePacket)
                val response = String(receivePacket.data, 0, receivePacket.length)
                val ip = receivePacket.address.hostAddress ?: continue
                val serverLine = response.lines().firstOrNull { it.startsWith("SERVER:", ignoreCase = true) }?.substringAfter(":", "")?.trim() ?: "Dispositivo UPnP"
                onFound(ip, serverLine)
            }
        } catch (_: Exception) {
        } finally { socket?.close() }
    }

    private suspend fun discoverMdns(durationMs: Long, onFound: (ip: String, name: String) -> Unit) {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
        mdnsServices.forEach { serviceType ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            val ip = serviceInfo.host?.hostAddress ?: return
                            val name = serviceInfo.serviceName ?: return
                            onFound(ip, name)
                        }
                    })
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            try {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                activeListeners.add(listener)
            } catch (_: Exception) {}
        }
        delay(durationMs)
        activeListeners.forEach { try { nsdManager.stopServiceDiscovery(it) } catch (_: Exception) {} }
    }

    private fun getLocalSubnetPrefix(): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val linkProps = cm.getLinkProperties(activeNetwork) ?: return null
        val ipv4 = linkProps.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: return null
        return ipv4.substringBeforeLast(".") + "."
    }

    private fun ipToInt(ip: String): Int = ip.split(".").fold(0) { acc, part -> (acc shl 8) or (part.toIntOrNull() ?: 0) }
}
