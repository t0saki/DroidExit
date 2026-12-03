package io.github.t0saki.droidexit.core.process

import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.FrpState
import io.github.t0saki.droidexit.core.model.FrpcConfig
import io.github.t0saki.droidexit.core.model.HttpInboundConfig
import io.github.t0saki.droidexit.core.model.SocksInboundConfig
import io.github.t0saki.droidexit.core.model.VlessInboundConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrpcConfigTest {

    @Test
    fun `buildConfigToml emits valid frp v0_61 toml with enabled proxies`() {
        val config = AppConfig(
            bindAddress = "0.0.0.0",
            nodeRemark = "PixelExit",
            vless = VlessInboundConfig(enabled = true, port = 10443),
            socks = SocksInboundConfig(enabled = true, port = 1080),
            http = HttpInboundConfig(enabled = false, port = 8080),
            frpc = FrpcConfig(
                enabled = true,
                serverAddr = "frp.example.com",
                serverPort = 7000,
                authToken = "tok\"123",
                tlsEnable = true,
                dnsServer = "223.5.5.5",
                exposeVless = true,
                remoteVlessPort = 20443,
                exposeSocks = true,
                remoteSocksPort = 21080,
                exposeHttp = true,
                remoteHttpPort = 28080
            )
        )

        val toml = FrpcRunner.buildConfigToml(config)
        assertTrue(toml.contains("serverAddr = \"frp.example.com\""))
        assertTrue(toml.contains("serverPort = 7000"))
        assertTrue(toml.contains("dnsServer = \"223.5.5.5\""))
        assertTrue(toml.contains("auth.method = \"token\""))
        assertTrue(toml.contains("auth.token = \"tok\\\"123\""))
        assertTrue(toml.contains("transport.tls.enable = true"))
        assertTrue(toml.contains("name = \"pixelexit-vless\""))
        assertTrue(toml.contains("localIP = \"127.0.0.1\""))
        assertTrue(toml.contains("remotePort = 20443"))
        assertTrue(toml.contains("name = \"pixelexit-socks5\""))
        assertTrue(toml.contains("remotePort = 21080"))
        // HTTP inbound is disabled, so it must not be exposed even if exposeHttp = true
        assertFalse(toml.contains("pixelexit-http"))
    }

    @Test
    fun `buildConfigToml returns custom toml when useCustomToml is enabled`() {
        val custom = """
            serverAddr = "1.2.3.4"
            serverPort = 7000
        """.trimIndent()
        val config = AppConfig(
            frpc = FrpcConfig(
                enabled = true,
                useCustomToml = true,
                customToml = custom
            )
        )
        assertEquals("$custom\n", FrpcRunner.buildConfigToml(config))
    }

    @Test
    fun `parseFrpcLogState maps frpc log lines to FrpState`() {
        assertEquals(
            FrpState.CONNECTED,
            FrpcRunner.parseFrpcLogState("2026/12/03 14:00:00 [I] [service.go:295] login to server success, get run id [abc]")
        )
        assertEquals(
            FrpState.RECONNECTING,
            FrpcRunner.parseFrpcLogState("2026/12/03 14:00:10 [W] [service.go:201] connect to server error: i/o timeout")
        )
        assertEquals(
            FrpState.ERROR,
            FrpcRunner.parseFrpcLogState("parse conf error: invalid toml syntax")
        )
        assertNull(FrpcRunner.parseFrpcLogState("normal informational log"))
    }
}
