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
    val dnsServer: String = "223.5.5.5",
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
data class KeepAliveConfig(
    val autoStartOnBoot: Boolean = true,
    val wakeLockEnabled: Boolean = true,
    val wifiLockEnabled: Boolean = true,
    val silentAudioEnabled: Boolean = false,
    val watchdogEnabled: Boolean = true
)

@Serializable
data class AppConfig(
    val bindAddress: String = "0.0.0.0",
    val nodeRemark: String = "DroidExit",
    val exitNetworkMode: ExitNetworkMode = ExitNetworkMode.FOLLOW_SYSTEM,
    val vless: VlessInboundConfig = VlessInboundConfig(),
    val socks: SocksInboundConfig = SocksInboundConfig(),
    val http: HttpInboundConfig = HttpInboundConfig(),
    val frpc: FrpcConfig = FrpcConfig(),
    val keepAlive: KeepAliveConfig = KeepAliveConfig(),
    val desiredRunning: Boolean = false
)
