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
        val subnetPrefix = getLocalSubnetPrefix() ?: run { send(emptyList()); return@channelFlow }
        val devicesMap = ConcurrentHashMap<String, NetworkDevice>()
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifiManager.createMulticastLock("LanScannerLock").apply { setReferenceCounted(true); acquire() }

        try {
            coroutineScope {
                val ssdpJob = launch(Dispatchers.IO) {
                    discoverSsdp { ip, server ->
                        devicesMap.compute(ip) { _, ex ->
                            (ex ?: NetworkDevice(ip = ip)).copy(
                                ssdpServer = server,
                                discoverySources = (ex?.discoverySources ?: emptySet()) + "SSDP"
                            )
                        }
                        trySend(devicesMap.values.sortedBy { ipToInt(it.ip) })
                    }
                }
                val mdnsJob = launch(Dispatchers.IO) {
                    discoverMdns(3000L) { ip, name ->
                        devicesMap.compute(ip) { _, ex ->
                            val best = if (ex?.hostname.isNullOrBlank() || ex?.hostname == "Desconocido") name else ex!!.hostname
                            (ex ?: NetworkDevice(ip = ip)).copy(
                                hostname = best,
                                discoverySources = (ex?.discoverySources ?: emptySet()) + "mDNS"
                            )
                        }
                        trySend(devicesMap.values.sortedBy { ipToInt(it.ip) })
                    }
                }
                val sem = Semaphore(50)
                val sweep = (1..254).map { host ->
                    launch(Dispatchers.IO) {
                        sem.withPermit {
                            val ip = "$subnetPrefix$host"
                            val res = probeHost(ip)
                            if (res != null) {
                                devicesMap.compute(ip) { _, ex ->
                                    val name = if (ex?.hostname != null && ex.hostname != "Desconocido") ex.hostname else res.hostname
                                    (ex ?: res).copy(
                                        hostname = name,
                                        latencyMs = res.latencyMs,
                                        openPorts = res.openPorts,
                                        discoverySources = (ex?.discoverySources ?: emptySet()) + res.discoverySources
                                    )
                                }
                                trySend(devicesMap.values.sortedBy { ipToInt(it.ip) })
                            }
                        }
                    }
                }
                sweep.joinAll(); ssdpJob.join(); mdnsJob.join()
            }
        } finally { if (lock.isHeld) lock.release() }
    }

    private fun probeHost(ip: String): NetworkDevice? {
        val start = System.currentTimeMillis()
        var alive = false
        val sources = mutableSetOf<String>()
        val ports = mutableListOf<Int>()
        val addr = try { InetAddress.getByName(ip) } catch (_: Exception) { return null }

        if (try { addr.isReachable(250) } catch (_: Exception) { false }) {
            alive = true; sources.add("ICMP")
        }
        for (port in probePorts) {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(ip, port), 180)
                    alive = true; ports.add(port); sources.add("TCP")
                }
            } catch (_: ConnectException) {
                alive = true; sources.add("TCP-RST")
            } catch (_: Exception) {}
        }
        if (!alive) return null

        val rdns = try { addr.canonicalHostName.takeIf { it != ip } ?: "Desconocido" } catch (_: Exception) { "Desconocido" }
        return NetworkDevice(ip, rdns, System.currentTimeMillis() - start, ports, null, sources)
    }

    private fun discoverSsdp(onFound: (String, String) -> Unit) {
        val payload = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n".toByteArray()
        var sock: DatagramSocket? = null
        try {
            sock = DatagramSocket().apply { soTimeout = 2500 }
            sock.send(DatagramPacket(payload, payload.size, InetAddress.getByName("239.255.255.250"), 1900))
            val end = System.currentTimeMillis() + 2500
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < end) {
                val pkt = DatagramPacket(buf, buf.size)
                sock.receive(pkt)
                val ip = pkt.address.hostAddress ?: continue
                val srv = String(pkt.data, 0, pkt.length).lines()
                    .firstOrNull { it.startsWith("SERVER:", true) }
                    ?.substringAfter(":", "")?.trim() ?: "Dispositivo UPnP"
                onFound(ip, srv)
            }
        } catch (_: Exception) {
        } finally { sock?.close() }
    }

    private suspend fun discoverMdns(durationMs: Long, onFound: (String, String) -> Unit) {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        mdnsServices.forEach { type ->
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(r: String) {}
                override fun onServiceFound(s: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    nsd.resolveService(s, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo, e: Int) {}
                        override fun onServiceResolved(si: NsdServiceInfo) {
                            val ip = si.host?.hostAddress ?: return
                            val name = si.serviceName ?: return
                            onFound(ip, name)
                        }
                    })
                }
                override fun onServiceLost(s: NsdServiceInfo) {}
                override fun onDiscoveryStopped(s: String) {}
                override fun onStartDiscoveryFailed(s: String, e: Int) {}
                override fun onStopDiscoveryFailed(s: String, e: Int) {}
            }
            try { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l); listeners.add(l) } catch (_: Exception) {}
        }
        delay(durationMs)
        listeners.forEach { try { nsd.stopServiceDiscovery(it) } catch (_: Exception) {} }
    }

    private fun getLocalSubnetPrefix(): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(net) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val ip = cm.getLinkProperties(net)?.linkAddresses?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: return null
        return ip.substringBeforeLast(".") + "."
    }

    private fun ipToInt(ip: String): Int = ip.split(".").fold(0) { acc, p -> (acc shl 8) or (p.toIntOrNull() ?: 0) }
}
