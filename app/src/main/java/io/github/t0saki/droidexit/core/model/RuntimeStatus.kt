package io.github.t0saki.droidexit.core.model

import java.net.Inet4Address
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
                    lower.startsWith("clat") || lower.startsWith("seth_w") -> "Cellular"
                lower.startsWith("tun") || lower.startsWith("utun") || lower.startsWith("tailscale") ||
                    lower.startsWith("easytier") || lower.startsWith("wg") || lower.startsWith("zt") ->
                    "VPN/Overlay (EasyTier/Tailscale)"
                lower.startsWith("eth") || lower.startsWith("rndis") || lower.startsWith("usb") -> "Ethernet"
                else -> "Other ($name)"
            }
        }

        fun scanActiveIpv4Interfaces(): List<NetworkInterfaceInfo> {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
                val result = mutableListOf<NetworkInterfaceInfo>()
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
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val hostAddr = addr.hostAddress
                            if (!hostAddr.isNullOrBlank()) {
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
                )
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

enum class LogSource {
    SINGBOX,
    FRPC,
    CLOUDFLARED,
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
    val activeExitNetworkLabel: String = "Follow System",
    val activeExitIp: String? = null,
    val localInterfaces: List<NetworkInterfaceInfo> = emptyList(),
    val startedAtMs: Long? = null,
    val errorMessage: String? = null
)
