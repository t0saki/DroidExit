package io.github.t0saki.droidexit.core.share

import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CloudflareConfig
import io.github.t0saki.droidexit.core.model.DdnsConfig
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
    fun `buildShareBundles includes cloudflare vless ws tls bundle when cfPublicHost is active`() {
        val config = AppConfig(
            nodeRemark = "MobileCF",
            vless = VlessInboundConfig(
                enabled = false,
                uuid = "11223344-5566-7788-99aa-bbccddeeff00"
            ),
            socks = SocksInboundConfig(enabled = false),
            http = HttpInboundConfig(enabled = false),
            cloudflare = CloudflareConfig(
                enabled = true,
                wsPath = "/cf-exit"
            )
        )

        val bundles = ShareLinkGenerator.buildShareBundles(
            config = config,
            interfaces = emptyList(),
            cfPublicHost = "quick-demo-node.trycloudflare.com"
        )
        assertEquals(1, bundles.size)
        val cfBundle = bundles[0]
        assertEquals("quick-demo-node.trycloudflare.com", cfBundle.host)
        assertEquals("Cloudflare 公网隧道 (quick-demo-node.trycloudflare.com)", cfBundle.title)
        assertEquals(
            "vless://11223344-5566-7788-99aa-bbccddeeff00@quick-demo-node.trycloudflare.com:443" +
                "?encryption=none&security=tls&type=ws" +
                "&host=quick-demo-node.trycloudflare.com" +
                "&sni=quick-demo-node.trycloudflare.com" +
                "&path=%2Fcf-exit#MobileCF-CF",
            cfBundle.vlessUri
        )
        assertNull(cfBundle.socksUri)
        assertNull(cfBundle.httpProxyText)
    }

    @Test
    fun `buildShareBundles brackets raw IPv6 interface hosts and includes DDNS direct bundle`() {
        val config = AppConfig(
            nodeRemark = "S20-5G",
            vless = VlessInboundConfig(
                enabled = true,
                port = 10443,
                uuid = "abcdef01-2345-6789-abcd-ef0123456789"
            ),
            socks = SocksInboundConfig(enabled = true, port = 1080),
            http = HttpInboundConfig(enabled = true, port = 8080),
            ddns = DdnsConfig(
                enabled = true,
                domain = "s20.example.com"
            )
        )
        val interfaces = listOf(
            NetworkInterfaceInfo(
                name = "rmnet_data0",
                ip = "2404:e800:100::88",
                kind = "Cellular"
            )
        )

        val bundles = ShareLinkGenerator.buildShareBundles(config, interfaces)
        assertEquals(2, bundles.size)

        val ddnsBundle = bundles[0]
        assertEquals("DDNS 公网直连 (s20.example.com)", ddnsBundle.title)
        assertEquals("s20.example.com", ddnsBundle.host)
        assertTrue(ddnsBundle.vlessUri!!.startsWith("vless://abcdef01-2345-6789-abcd-ef0123456789@s20.example.com:10443?"))
        assertEquals("socks://s20.example.com:1080#S20-5G-DDNS", ddnsBundle.socksUri)
        assertEquals("http://s20.example.com:8080", ddnsBundle.httpProxyText)

        val v6Bundle = bundles[1]
        assertEquals("2404:e800:100::88", v6Bundle.host)
        assertTrue(v6Bundle.vlessUri!!.startsWith("vless://abcdef01-2345-6789-abcd-ef0123456789@[2404:e800:100::88]:10443?"))
        assertEquals("socks://[2404:e800:100::88]:1080#S20-5G-rmnet_data0-v6", v6Bundle.socksUri)
        assertEquals("http://[2404:e800:100::88]:8080", v6Bundle.httpProxyText)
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
