package io.github.t0saki.droidexit.core.model

import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
enum class ExitNetworkMode {
    FOLLOW_SYSTEM,
    FORCE_CELLULAR,
    FORCE_WIFI
}

@Serializable
enum class CfTunnelMode {
    QUICK_TUNNEL,
    NAMED_TOKEN
}

@Serializable
enum class CfTransportProtocol {
    HTTP2,
    QUIC,
    AUTO
}

@Serializable
enum class DdnsProvider {
    CLOUDFLARE,
    DUCKDNS,
    CUSTOM_URL
}

@Serializable
enum class DdnsRecordMode {
    IPV6_AAAA,
    IPV4_A,
    DUAL_STACK
}

@Serializable
enum class DdnsIpSource {
    INTERFACE_FIRST,
    TRACE_API
}

@Serializable
data class VlessInboundConfig(
    val enabled: Boolean = true,
    val port: Int = 10443,
    val uuid: String = UUID.randomUUID().toString(),
    val wsEnabled: Boolean = false,
    val wsPath: String = "/exit",
    val realityEnabled: Boolean = false,
    val realityServerName: String = "www.microsoft.com",
    val realityPrivateKey: String = "",
    val realityPublicKey: String = "",
    val realityShortId: String = "0123456789abcdef"
)

@Serializable
data class SocksInboundConfig(
    val enabled: Boolean = true,
    val port: Int = 1080,
    val username: String = "",
    val password: String = "",
    val enableUdp: Boolean = true
)

@Serializable
data class HttpInboundConfig(
    val enabled: Boolean = true,
    val port: Int = 8080,
    val username: String = "",
    val password: String = ""
)

@Serializable
data class FrpcConfig(
    val enabled: Boolean = false,
    val serverAddr: String = "",
    val serverPort: Int = 7000,
    val authToken: String = "",
    val tlsEnable: Boolean = true,
    val dnsServer: String = "1.1.1.1",
    val exposeVless: Boolean = true,
    val remoteVlessPort: Int = 20443,
    val exposeSocks: Boolean = true,
    val remoteSocksPort: Int = 21080,
    val exposeHttp: Boolean = false,
    val remoteHttpPort: Int = 28080,
    val useCustomToml: Boolean = false,
    val customToml: String = ""
)

@Serializable
data class CloudflareConfig(
    val enabled: Boolean = false,
    val mode: CfTunnelMode = CfTunnelMode.QUICK_TUNNEL,
    val tunnelToken: String = "",
    val publicHostname: String = "",
    val wsPath: String = "/cf-exit",
    val localLoopbackPort: Int = 18443,
    val protocol: CfTransportProtocol = CfTransportProtocol.AUTO
)

@Serializable
data class DdnsConfig(
    val enabled: Boolean = false,
    val provider: DdnsProvider = DdnsProvider.CLOUDFLARE,
    val domain: String = "",
    val cfApiToken: String = "",
    val cfZoneId: String = "",
    val cfProxied: Boolean = false,
    val ttl: Int = 60,
    val recordMode: DdnsRecordMode = DdnsRecordMode.IPV6_AAAA,
    val ipSource: DdnsIpSource = DdnsIpSource.INTERFACE_FIRST,
    val duckDnsToken: String = "",
    val customUpdateUrl: String = "",
    val updateIntervalMinutes: Int = 5
)

@Serializable
data class KeepAliveConfig(
    val autoStartOnBoot: Boolean = true,
    val wakeLockEnabled: Boolean = true,
    val wifiLockEnabled: Boolean = true,
    val silentAudioEnabled: Boolean = false,
    val watchdogEnabled: Boolean = true
)

@Serializable
data class AppConfig(
    val bindAddress: String = "::",
    val nodeRemark: String = "DroidExit",
    val exitNetworkMode: ExitNetworkMode = ExitNetworkMode.FOLLOW_SYSTEM,
    val vless: VlessInboundConfig = VlessInboundConfig(),
    val socks: SocksInboundConfig = SocksInboundConfig(),
    val http: HttpInboundConfig = HttpInboundConfig(),
    val frpc: FrpcConfig = FrpcConfig(),
    val cloudflare: CloudflareConfig = CloudflareConfig(),
    val ddns: DdnsConfig = DdnsConfig(),
    val keepAlive: KeepAliveConfig = KeepAliveConfig(),
    val desiredRunning: Boolean = false
)
