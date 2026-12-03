package io.github.t0saki.droidexit.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import io.github.t0saki.droidexit.core.model.ExitNetworkMode
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import java.net.Inet4Address
import java.net.Inet6Address
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

class ExitNetworkSelector(context: Context) {

    data class SelectionResult(
        val mode: ExitNetworkMode,
        val network: Network?,
        val label: String,
        val exitIp: String?,
        val dnsServers: List<String>
    )

    private val appContext = context.applicationContext ?: context
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val lock = Any()
    private var activeCallback: ConnectivityManager.NetworkCallback? = null
    private var boundNetwork: Network? = null

    suspend fun acquire(
        mode: ExitNetworkMode,
        timeoutMs: Long = 10_000L,
        onSelectedNetworkChanged: ((Network?, String?, List<String>) -> Unit)? = null
    ): SelectionResult {
        release()

        if (mode == ExitNetworkMode.FOLLOW_SYSTEM) {
            return inspectSystemDefault()
        }

        val transport = when (mode) {
            ExitNetworkMode.FORCE_CELLULAR -> NetworkCapabilities.TRANSPORT_CELLULAR
            ExitNetworkMode.FORCE_WIFI -> NetworkCapabilities.TRANSPORT_WIFI
            ExitNetworkMode.FOLLOW_SYSTEM -> return inspectSystemDefault()
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addTransportType(transport)
            .build()

        val deferred = CompletableDeferred<Network?>()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                synchronized(lock) {
                    boundNetwork = network
                }
                if (!deferred.isCompleted) {
                    deferred.complete(network)
                } else {
                    val lp = runCatching { connectivityManager.getLinkProperties(network) }.getOrNull()
                    onSelectedNetworkChanged?.invoke(
                        network,
                        extractPrimaryIp(lp),
                        extractDnsServers(lp)
                    )
                }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                synchronized(lock) {
                    if (boundNetwork == network) {
                        onSelectedNetworkChanged?.invoke(
                            network,
                            extractPrimaryIp(linkProperties),
                            extractDnsServers(linkProperties)
                        )
                    }
                }
            }

            override fun onLost(network: Network) {
                var lostCurrent = false
                synchronized(lock) {
                    if (boundNetwork == network) {
                        boundNetwork = null
                        lostCurrent = true
                    }
                }
                if (lostCurrent) {
                    onSelectedNetworkChanged?.invoke(null, null, DEFAULT_DNS_SERVERS)
                }
            }

            override fun onUnavailable() {
                if (!deferred.isCompleted) {
                    deferred.complete(null)
                }
            }
        }

        synchronized(lock) {
            activeCallback = callback
        }

        val requestedOk = runCatching {
            connectivityManager.requestNetwork(request, callback)
            true
        }.getOrElse {
            synchronized(lock) {
                activeCallback = null
            }
            false
        }

        if (!requestedOk) {
            return SelectionResult(
                mode = mode,
                network = null,
                label = modeLabel(mode, null),
                exitIp = null,
                dnsServers = DEFAULT_DNS_SERVERS
            )
        }

        val acquired = withTimeoutOrNull(timeoutMs) {
            deferred.await()
        }

        if (acquired == null) {
            release()
            return SelectionResult(
                mode = mode,
                network = null,
                label = modeLabel(mode, null),
                exitIp = null,
                dnsServers = DEFAULT_DNS_SERVERS
            )
        }

        val linkProps = runCatching { connectivityManager.getLinkProperties(acquired) }.getOrNull()
        val ifaceName = linkProps?.interfaceName
        val exitIp = extractPrimaryIp(linkProps)
        val dnsServers = extractDnsServers(linkProps)

        return SelectionResult(
            mode = mode,
            network = acquired,
            label = modeLabel(mode, ifaceName),
            exitIp = exitIp,
            dnsServers = dnsServers
        )
    }

    fun inspectSystemDefault(): SelectionResult {
        val activeNet = runCatching { connectivityManager.activeNetwork }.getOrNull()
        val caps = activeNet?.let {
            runCatching { connectivityManager.getNetworkCapabilities(it) }.getOrNull()
        }
        val linkProps = activeNet?.let {
            runCatching { connectivityManager.getLinkProperties(it) }.getOrNull()
        }

        val transportDesc = when {
            caps == null -> null
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> linkProps?.interfaceName
        }

        val label = if (!transportDesc.isNullOrBlank()) {
            "Follow System ($transportDesc)"
        } else {
            "Follow System"
        }

        return SelectionResult(
            mode = ExitNetworkMode.FOLLOW_SYSTEM,
            network = activeNet,
            label = label,
            exitIp = extractPrimaryIp(linkProps),
            dnsServers = extractDnsServers(linkProps)
        )
    }

    fun currentBoundSelection(mode: ExitNetworkMode): SelectionResult {
        if (mode == ExitNetworkMode.FOLLOW_SYSTEM) {
            return inspectSystemDefault()
        }
        val net = synchronized(lock) { boundNetwork }
        val lp = net?.let {
            runCatching { connectivityManager.getLinkProperties(it) }.getOrNull()
        }
        return SelectionResult(
            mode = mode,
            network = net,
            label = modeLabel(mode, lp?.interfaceName),
            exitIp = extractPrimaryIp(lp),
            dnsServers = extractDnsServers(lp)
        )
    }

    fun getTargetNetworkAndLinkProperties(mode: ExitNetworkMode): Pair<Network?, LinkProperties?> {
        return if (mode == ExitNetworkMode.FOLLOW_SYSTEM) {
            val active = runCatching { connectivityManager.activeNetwork }.getOrNull()
            val lp = active?.let { runCatching { connectivityManager.getLinkProperties(it) }.getOrNull() }
            null to lp
        } else {
            val bound = synchronized(lock) { boundNetwork }
            val lp = bound?.let { runCatching { connectivityManager.getLinkProperties(it) }.getOrNull() }
            bound to lp
        }
    }

    fun release() {
        val cb = synchronized(lock) {
            val existing = activeCallback
            activeCallback = null
            boundNetwork = null
            existing
        }
        if (cb != null) {
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
    }

    private fun modeLabel(mode: ExitNetworkMode, interfaceName: String?): String {
        val suffix = if (!interfaceName.isNullOrBlank()) " ($interfaceName)" else ""
        return when (mode) {
            ExitNetworkMode.FOLLOW_SYSTEM -> "Follow System$suffix"
            ExitNetworkMode.FORCE_CELLULAR -> "Forced Cellular$suffix"
            ExitNetworkMode.FORCE_WIFI -> "Forced Wi-Fi$suffix"
        }
    }

    companion object {
        val DEFAULT_DNS_SERVERS = listOf("1.1.1.1", "8.8.8.8")

        fun extractPrimaryIp(linkProperties: LinkProperties?): String? {
            if (linkProperties == null) return null
            val addresses = linkProperties.linkAddresses.mapNotNull { it.address }
            // Prefer global unicast IPv6 or non-CLAT IPv4
            val ipv4 = addresses.filterIsInstance<Inet4Address>().firstOrNull { addr ->
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress) return@firstOrNull false
                val raw = addr.address
                val isClat = raw != null && raw.size == 4 &&
                    (raw[0].toInt() and 0xFF) == 192 &&
                    (raw[1].toInt() and 0xFF) == 0 &&
                    (raw[2].toInt() and 0xFF) == 0
                !isClat
            }
            if (ipv4 != null) return ipv4.hostAddress
            val ipv6 = addresses.filterIsInstance<Inet6Address>().firstOrNull {
                NetworkInterfaceInfo.isGlobalUnicastIpv6(it)
            }
            return ipv6?.hostAddress?.substringBefore('%')
        }

        fun extractDnsServers(linkProperties: LinkProperties?): List<String> {
            val result = LinkedHashSet<String>()
            if (linkProperties != null) {
                for (dns in linkProperties.dnsServers) {
                    if (dns.isLoopbackAddress || dns.isLinkLocalAddress) continue
                    val raw = dns.hostAddress?.substringBefore('%')?.trim()
                    if (!raw.isNullOrEmpty()) {
                        result.add(raw)
                    }
                }
            }
            result.addAll(DEFAULT_DNS_SERVERS)
            return result.toList()
        }
    }
}
