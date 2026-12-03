package io.github.t0saki.droidexit.core.share

import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.FrpcConfig
import io.github.t0saki.droidexit.core.model.HttpInboundConfig
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import io.github.t0saki.droidexit.core.model.SocksInboundConfig
import io.github.t0saki.droidexit.core.model.VlessInboundConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkGeneratorTest {

    @Test
    fun `buildShareBundles generates lan, overlay, and frp remote endpoints`() {
        val config = AppConfig(
            nodeRemark = "HomeExit",
            vless = VlessInboundConfig(
                enabled = true,
                port = 10443,
                uuid = "00112233-4455-6677-8899-aabbccddeeff",
                wsEnabled = true,
                wsPath = "/ws"
            ),
            socks = SocksInboundConfig(
                enabled = true,
                port = 1080,
                username = "user1",
                password = "pw1"
            ),
            http = HttpInboundConfig(
                enabled = true,
                port = 8080
            ),
            frpc = FrpcConfig(
                enabled = true,
                serverAddr = "203.0.113.10",
                exposeVless = true,
                remoteVlessPort = 20443,
                exposeSocks = true,
                remoteSocksPort = 21080,
                exposeHttp = false,
                remoteHttpPort = 28080
            )
        )

        val interfaces = listOf(
            NetworkInterfaceInfo(
                name = "tun0",
                ip = "10.144.144.2",
                kind = NetworkInterfaceInfo.classifyInterfaceKind("tun0")
            ),
            NetworkInterfaceInfo(
                name = "wlan0",
                ip = "192.168.31.88",
                kind = NetworkInterfaceInfo.classifyInterfaceKind("wlan0")
            )
        )

        val bundles = ShareLinkGenerator.buildShareBundles(config, interfaces)
        assertEquals(3, bundles.size)

        val overlayBundle = bundles[0]
        assertEquals("10.144.144.2", overlayBundle.host)
        assertTrue(overlayBundle.title.contains("VPN/Overlay (EasyTier/Tailscale)"))
        assertNotNull(overlayBundle.vlessUri)
        assertTrue(overlayBundle.vlessUri!!.startsWith("vless://00112233-4455-6677-8899-aabbccddeeff@10.144.144.2:10443?"))
        assertTrue(overlayBundle.vlessUri!!.contains("type=ws"))
        assertTrue(overlayBundle.vlessUri!!.contains("path=%2Fws"))
        assertNotNull(overlayBundle.socksUri)
        assertTrue(overlayBundle.socksUri!!.startsWith("socks://dXNlcjE6cHcx@10.144.144.2:1080#"))
        assertEquals("http://10.144.144.2:8080", overlayBundle.httpProxyText)

        val frpBundle = bundles[2]
        assertEquals("203.0.113.10", frpBundle.host)
        assertTrue(frpBundle.vlessUri!!.contains("@203.0.113.10:20443?"))
        assertTrue(frpBundle.socksUri!!.contains("@203.0.113.10:21080#"))
        assertNull(frpBundle.httpProxyText)
    }

    @Test
    fun `classifyInterfaceKind identifies wifi, cellular, overlay, and ethernet`() {
        assertEquals("Wi-Fi", NetworkInterfaceInfo.classifyInterfaceKind("wlan0"))
        assertEquals("Cellular", NetworkInterfaceInfo.classifyInterfaceKind("rmnet_data1"))
        assertEquals("Cellular", NetworkInterfaceInfo.classifyInterfaceKind("ccmni0"))
        assertEquals("VPN/Overlay (EasyTier/Tailscale)", NetworkInterfaceInfo.classifyInterfaceKind("tun0"))
        assertEquals("VPN/Overlay (EasyTier/Tailscale)", NetworkInterfaceInfo.classifyInterfaceKind("tailscale0"))
        assertEquals("VPN/Overlay (EasyTier/Tailscale)", NetworkInterfaceInfo.classifyInterfaceKind("easytier0"))
        assertEquals("Ethernet", NetworkInterfaceInfo.classifyInterfaceKind("eth0"))
    }

    @Test
    fun `AppConfig round-trips cleanly through kotlinx serialization`() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val original = AppConfig(nodeRemark = "RoundTripNode")
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<AppConfig>(encoded)
        assertEquals(original, decoded)
        assertEquals(original.vless.uuid, decoded.vless.uuid)
    }
}
