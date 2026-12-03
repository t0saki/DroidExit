package io.github.t0saki.droidexit.core.process

import io.github.t0saki.droidexit.core.model.CfTransportProtocol
import io.github.t0saki.droidexit.core.model.CfTunnelMode
import io.github.t0saki.droidexit.core.model.CloudflareConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudflaredConfigTest {

    @Test
    fun `default CloudflareConfig uses AUTO protocol and quick tunnel args`() {
        val defaultCfg = CloudflareConfig(enabled = true)
        assertEquals(CfTransportProtocol.AUTO, defaultCfg.protocol)
        val args = CloudflaredRunner.buildCommandArgs("/data/app/lib/arm64/libcloudflared.so", defaultCfg)
        assertEquals(
            listOf(
                "/data/app/lib/arm64/libcloudflared.so",
                "tunnel",
                "--no-autoupdate",
                "--protocol",
                "auto",
                "--url",
                "http://127.0.0.1:18443"
            ),
            args
        )
    }

    @Test
    fun `buildCommandArgs supports explicit http2 protocol`() {
        val cfg = CloudflareConfig(
            enabled = true,
            mode = CfTunnelMode.QUICK_TUNNEL,
            localLoopbackPort = 18443,
            protocol = CfTransportProtocol.HTTP2
        )
        val args = CloudflaredRunner.buildCommandArgs("/data/app/lib/arm64/libcloudflared.so", cfg)
        assertEquals(
            listOf(
                "/data/app/lib/arm64/libcloudflared.so",
                "tunnel",
                "--no-autoupdate",
                "--protocol",
                "http2",
                "--url",
                "http://127.0.0.1:18443"
            ),
            args
        )
    }

    @Test
    fun `buildCommandArgs generates named token command`() {
        val cfg = CloudflareConfig(
            enabled = true,
            mode = CfTunnelMode.NAMED_TOKEN,
            tunnelToken = "eyJhIjoiMTIzIn0=",
            protocol = CfTransportProtocol.QUIC
        )
        val args = CloudflaredRunner.buildCommandArgs("/lib/libcloudflared.so", cfg)
        assertEquals(
            listOf(
                "/lib/libcloudflared.so",
                "tunnel",
                "--no-autoupdate",
                "--protocol",
                "quic",
                "run",
                "--token",
                "eyJhIjoiMTIzIn0="
            ),
            args
        )
    }

    @Test
    fun `extractQuickTunnelHost and sanitizePublicHostname parse cloudflared output`() {
        val logLine = "2026-12-03T14:30:00Z INF |  https://emerald-droid-exit-42.trycloudflare.com  |"
        assertEquals(
            "emerald-droid-exit-42.trycloudflare.com",
            CloudflaredRunner.extractQuickTunnelHost(logLine)
        )
        assertNull(CloudflaredRunner.extractQuickTunnelHost("INF Starting metrics server"))

        assertEquals(
            "exit.example.com",
            CloudflaredRunner.sanitizePublicHostname(" https://exit.example.com/ ")
        )
        assertNull(CloudflaredRunner.sanitizePublicHostname("   "))
    }
}
