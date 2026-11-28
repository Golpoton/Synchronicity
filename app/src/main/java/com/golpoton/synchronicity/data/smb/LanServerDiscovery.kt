package com.golpoton.synchronicity.data.smb

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.golpoton.synchronicity.data.model.DiscoveredServer
import com.golpoton.synchronicity.data.model.DiscoverySource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Discovers SMB servers on the local network using both mDNS (_smb._tcp.)
 * and a parallel TCP port 445 subnet scan as fallback.
 */
class LanServerDiscovery(private val context: Context) {

    /**
     * Starts LAN SMB discovery and emits sorted snapshots of found servers until cancelled.
     */
    fun discoverSmbServers(): Flow<List<DiscoveredServer>> = callbackFlow {
        val foundByIp = ConcurrentHashMap<String, DiscoveredServer>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun emitCurrent() {
            val sorted = foundByIp.values.sortedWith(
                compareBy<DiscoveredServer> { it.source != DiscoverySource.MDNS }.thenBy { it.name.lowercase() }
            )
            trySend(sorted)
        }

        // Acquire a Wi-Fi multicast lock so mDNS packets are delivered reliably
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = wifiManager?.createMulticastLock("synchronicity_mdns")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}

            override fun onServiceFound(service: NsdServiceInfo) {
                nsdManager?.resolveService(
                    service,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val hostAddress = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                                android.os.ext.SdkExtensions.getExtensionVersion(android.os.Build.VERSION_CODES.TIRAMISU) >= 7
                            ) {
                                serviceInfo.hostAddresses.firstOrNull()?.hostAddress
                            } else {
                                serviceInfo.host?.hostAddress
                            } ?: return
                            val port = if (serviceInfo.port > 0) serviceInfo.port else 445
                            val displayName = serviceInfo.serviceName.ifBlank { hostAddress }
                            foundByIp[hostAddress] = DiscoveredServer(
                                name = displayName,
                                host = hostAddress,
                                port = port,
                                source = DiscoverySource.MDNS
                            )
                            emitCurrent()
                        }
                    }
                )
            }

            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }

        runCatching {
            nsdManager?.discoverServices("_smb._tcp.", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        }

        // Parallel /24 subnet TCP port 445 probe for NAS boxes without mDNS/Avahi enabled
        val scanJob = scope.launch {
            val prefix = getLocalIpv4SubnetPrefix() ?: return@launch
            val semaphore = Semaphore(32)
            val jobs = (1..254).map { lastOctet ->
                async {
                    semaphore.withPermit {
                        val ip = "$prefix.$lastOctet"
                        if (isTcpPortOpen(ip, 445, timeoutMs = 350)) {
                            val hostName = runCatching {
                                InetAddress.getByName(ip).canonicalHostName.takeIf { it != ip }.orEmpty()
                            }.getOrDefault("")
                            foundByIp.putIfAbsent(
                                ip,
                                DiscoveredServer(
                                    name = if (hostName.isNotBlank()) hostName else "SMB Server ($ip)",
                                    host = ip,
                                    port = 445,
                                    source = DiscoverySource.PORT_SCAN
                                )
                            )
                            emitCurrent()
                        }
                    }
                }
            }
            jobs.awaitAll()
        }

        awaitClose {
            scanJob.cancel()
            runCatching { nsdManager?.stopServiceDiscovery(discoveryListener) }
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            }
        }
    }

    /** Extracts the first three octets of the active local IPv4 address (e.g., "192.168.0"). */
    private fun getLocalIpv4SubnetPrefix(): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val network = cm.activeNetwork ?: return null
        val linkProps = cm.getLinkProperties(network) ?: return null
        val ipv4 = linkProps.linkAddresses
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?: return null
        val parts = ipv4.hostAddress?.split(".") ?: return null
        if (parts.size != 4) return null
        return "${parts[0]}.${parts[1]}.${parts[2]}"
    }

    /** Performs a short non-blocking TCP connect check against [host]:[port]. */
    suspend fun isTcpPortOpen(host: String, port: Int, timeoutMs: Int = 1500): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            }.getOrDefault(false)
        }
}
