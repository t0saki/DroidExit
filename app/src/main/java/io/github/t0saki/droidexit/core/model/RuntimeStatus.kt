package io.github.t0saki.droidexit.core.model

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections

enum class EngineState {
    STOPPED,
    STARTING,
    RUNNING,
    ERROR
}

enum class FrpState {
    DISABLED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

enum class CfState {
    DISABLED,
    STARTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

enum class DdnsState {
    DISABLED,
    UPDATING,
    SYNCED,
    ERROR
}

data class NetworkInterfaceInfo(
    val name: String,
    val ip: String,
    val kind: String
) {
    companion object {
        fun classifyInterfaceKind(name: String): String {
            val lower = name.lowercase()
            return when {
                lower.startsWith("wlan") || lower.startsWith("ap") || lower.startsWith("swlan") -> "Wi-Fi"
                lower.startsWith("rmnet") || lower.startsWith("ccmni") || lower.startsWith("pdp") ||
                    lower.startsWith("clat") || lower.startsWith("v4-rmnet") || lower.startsWith("seth_w") -> "Cellular"
                lower.startsWith("tun") || lower.startsWith("utun") || lower.startsWith("tailscale") ||
                    lower.startsWith("easytier") || lower.startsWith("wg") || lower.startsWith("zt") ->
                    "VPN/Overlay (EasyTier/Tailscale)"
                lower.startsWith("eth") || lower.startsWith("rndis") || lower.startsWith("usb") -> "Ethernet"
                else -> "Other ($name)"
            }
        }

        /**
         * Returns true if [addr] is a Global Unicast IPv6 address (excludes loopback, link-local
         * `fe80::/10`, site-local `fec0::/10`, multicast `ff00::/8`, ULA `fc00::/7`, unspecified `::`,
         * and IPv4-mapped `::ffff:0:0/96`).
         */
        fun isGlobalUnicastIpv6(addr: Inet6Address): Boolean {
            if (addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress ||
                addr.isAnyLocalAddress
            ) {
                return false
            }
            val raw = addr.address
            if (raw == null || raw.size != 16) return false
            val firstByte = raw[0].toInt() and 0xFF
            // Exclude Unique Local Addresses fc00::/7 (fc00::/8 and fd00::/8)
            if ((firstByte and 0xFE) == 0xFC) return false
            // Exclude IPv4-mapped ::ffff:x.x.x.x
            val isIpv4Mapped = (0 until 10).all { raw[it].toInt() == 0 } &&
                (raw[10].toInt() and 0xFF) == 0xFF &&
                (raw[11].toInt() and 0xFF) == 0xFF
            if (isIpv4Mapped) return false
            return true
        }

        /**
         * Returns true if [addr] is a publicly routable global IPv4 address (excludes loopback,
         * link-local `169.254.0.0/16`, RFC1918 private `10/8`, `172.16/12`, `192.168/16`,
         * Carrier-Grade NAT `100.64.0.0/10`, Android 464XLAT/IANA `192.0.0.0/24`, and multicast/reserved).
         */
        fun isPublicRoutableIpv4(addr: Inet4Address): Boolean {
            if (addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress ||
                addr.isAnyLocalAddress
            ) {
                return false
            }
            val raw = addr.address
            if (raw == null || raw.size != 4) return false
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            val b2 = raw[2].toInt() and 0xFF

            // 0.0.0.0/8 or 240.0.0.0/4
            if (b0 == 0 || b0 >= 240) return false
            // CGNAT 100.64.0.0/10 (100.64.0.0 - 100.127.255.255)
            if (b0 == 100 && (b1 and 0xC0) == 64) return false
            // IANA / DS-Lite / Android 464XLAT clat4 192.0.0.0/24
            if (b0 == 192 && b1 == 0 && b2 == 0) return false
            // Benchmarking 198.18.0.0/15
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
            return true
        }

        fun isGlobalUnicastIpv6String(ip: String): Boolean {
            val clean = ip.trim().substringBefore('%').removeSurrounding("[", "]")
            if (!clean.contains(':')) return false
            val parsed = runCatching { InetAddress.getByName(clean) }.getOrNull()
            return parsed is Inet6Address && isGlobalUnicastIpv6(parsed)
        }

        fun isPublicRoutableIpv4String(ip: String): Boolean {
            val clean = ip.trim()
            if (!clean.contains('.') || clean.contains(':')) return false
            val parsed = runCatching { InetAddress.getByName(clean) }.getOrNull()
            return parsed is Inet4Address && isPublicRoutableIpv4(parsed)
        }

        /**
         * Scans active network interfaces for usable IPv4 (LAN/Overlay/Public) and
         * Global Unicast IPv6 addresses.
         */
        fun scanActiveInterfaces(): List<NetworkInterfaceInfo> {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
                val result = mutableListOf<NetworkInterfaceInfo>()
                val seen = HashSet<String>()
                for (nif in Collections.list(interfaces)) {
                    val isUp = try {
                        nif.isUp && !nif.isLoopback
                    } catch (_: Exception) {
                        false
                    }
                    if (!isUp) continue
                    val name = nif.name ?: continue
                    if (name == "lo" || name.startsWith("dummy")) continue
                    val kind = classifyInterfaceKind(name)
                    for (addr in Collections.list(nif.inetAddresses)) {
                        when (addr) {
                            is Inet4Address -> {
                                if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                                    // Skip synthetic 464XLAT 192.0.0.0/29 local clat address
                                    val raw = addr.address
                                    val isClat = raw != null && raw.size == 4 &&
                                        (raw[0].toInt() and 0xFF) == 192 &&
                                        (raw[1].toInt() and 0xFF) == 0 &&
                                        (raw[2].toInt() and 0xFF) == 0
                                    if (!isClat) {
                                        val hostAddr = addr.hostAddress?.trim()
                                        if (!hostAddr.isNullOrEmpty() && seen.add("$name|$hostAddr")) {
                                            result.add(
                                                NetworkInterfaceInfo(
                                                    name = name,
                                                    ip = hostAddr,
                                                    kind = kind
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            is Inet6Address -> {
                                if (isGlobalUnicastIpv6(addr)) {
                                    val hostAddr = addr.hostAddress?.substringBefore('%')?.trim()
                                    if (!hostAddr.isNullOrEmpty() && seen.add("$name|$hostAddr")) {
                                        result.add(
                                            NetworkInterfaceInfo(
                                                name = name,
                                                ip = hostAddr,
                                                kind = kind
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                result.sortedWith(
                    compareBy<NetworkInterfaceInfo> {
                        when (it.kind) {
                            "VPN/Overlay (EasyTier/Tailscale)" -> 0
                            "Wi-Fi" -> 1
                            "Ethernet" -> 2
                            "Cellular" -> 3
                            else -> 4
                        }
                    }.thenBy { it.name }
                        .thenBy { if (it.ip.contains(':')) 1 else 0 }
                )
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun scanActiveIpv4Interfaces(): List<NetworkInterfaceInfo> = scanActiveInterfaces()
    }
}

enum class LogSource {
    SINGBOX,
    FRPC,
    CLOUDFLARED,
    DDNS,
    NETWORK,
    SYSTEM
}

data class LogEntry(
    val timestampMs: Long,
    val source: LogSource,
    val message: String
)

data class RuntimeStatus(
    val state: EngineState = EngineState.STOPPED,
    val frpState: FrpState = FrpState.DISABLED,
    val cfState: CfState = CfState.DISABLED,
    val cfPublicUrl: String? = null,
    val ddnsState: DdnsState = DdnsState.DISABLED,
    val ddnsLastIp: String? = null,
    val ddnsLastUpdatedMs: Long? = null,
    val ddnsMessage: String? = null,
    val activeExitNetworkLabel: String = "Follow System",
    val activeExitIp: String? = null,
    val localInterfaces: List<NetworkInterfaceInfo> = emptyList(),
    val startedAtMs: Long? = null,
    val errorMessage: String? = null
)
