package io.github.t0saki.droidexit.core.process

import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CloudflareConfig
import io.github.t0saki.droidexit.core.model.ExitNetworkMode
import io.github.t0saki.droidexit.core.model.HttpInboundConfig
import io.github.t0saki.droidexit.core.model.SocksInboundConfig
import io.github.t0saki.droidexit.core.model.VlessInboundConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxConfigTest {

    @Test
    fun `follow system mode uses direct outbound and udp dns without detour`() {
        val config = AppConfig(
            bindAddress = "0.0.0.0",
            exitNetworkMode = ExitNetworkMode.FOLLOW_SYSTEM,
            vless = VlessInboundConfig(enabled = true, port = 10443, uuid = "11111111-2222-3333-4444-555555555555"),
            socks = SocksInboundConfig(enabled = true, port = 1080),
            http = HttpInboundConfig(enabled = true, port = 8080)
        )

        val rawJson = SingBoxRunner.buildConfigJson(
            config = config,
            socksBridgePort = null,
            dnsServers = listOf("192.168.1.1", "1.1.1.1")
        )
        val root = Json.parseToJsonElement(rawJson).jsonObject

        val dnsServers = root["dns"]!!.jsonObject["servers"]!!.jsonArray
        assertEquals(2, dnsServers.size)
        val firstDns = dnsServers[0].jsonObject
        assertEquals("udp://192.168.1.1", firstDns["address"]!!.jsonPrimitive.content)
        assertFalse(firstDns.containsKey("detour"))

        val outbounds = root["outbounds"]!!.jsonArray
        assertEquals(1, outbounds.size)
        val exitOut = outbounds[0].jsonObject
        assertEquals("direct", exitOut["type"]!!.jsonPrimitive.content)
        assertEquals("exit-out", exitOut["tag"]!!.jsonPrimitive.content)
        assertEquals("prefer_ipv4", exitOut["domain_strategy"]!!.jsonPrimitive.content)

        val inbounds = root["inbounds"]!!.jsonArray
        assertEquals(3, inbounds.size)
    }

    @Test
    fun `forced network mode routes outbound and dns through local socks5 bridge`() {
        val config = AppConfig(
            exitNetworkMode = ExitNetworkMode.FORCE_CELLULAR,
            vless = VlessInboundConfig(
                enabled = true,
                port = 10443,
                uuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                wsEnabled = true,
                wsPath = "exit-ws"
            ),
            socks = SocksInboundConfig(
                enabled = true,
                port = 1080,
                username = "alice",
                password = "secret",
                enableUdp = false
            ),
            http = HttpInboundConfig(enabled = false)
        )

        val rawJson = SingBoxRunner.buildConfigJson(
            config = config,
            socksBridgePort = 41234,
            dnsServers = listOf("1.1.1.1")
        )
        val root = Json.parseToJsonElement(rawJson).jsonObject

        val firstDns = root["dns"]!!.jsonObject["servers"]!!.jsonArray[0].jsonObject
        assertEquals("tcp://1.1.1.1", firstDns["address"]!!.jsonPrimitive.content)
        assertEquals("exit-out", firstDns["detour"]!!.jsonPrimitive.content)

        val exitOut = root["outbounds"]!!.jsonArray[0].jsonObject
        assertEquals("socks", exitOut["type"]!!.jsonPrimitive.content)
        assertEquals("127.0.0.1", exitOut["server"]!!.jsonPrimitive.content)
        assertEquals("41234", exitOut["server_port"]!!.jsonPrimitive.content)

        val inbounds = root["inbounds"]!!.jsonArray
        assertEquals(2, inbounds.size)
        val vlessIn = inbounds[0].jsonObject
        assertEquals("/exit-ws", vlessIn["transport"]!!.jsonObject["path"]!!.jsonPrimitive.content)

        val socksIn = inbounds[1].jsonObject
        assertEquals("alice", socksIn["users"]!!.jsonArray[0].jsonObject["username"]!!.jsonPrimitive.content)

        val routeRules = root["route"]!!.jsonObject["rules"]!!.jsonArray
        assertEquals("reject", routeRules[0].jsonObject["action"]!!.jsonPrimitive.content)
    }

    @Test
    fun `reality vless config sets vision flow and reality handshake`() {
        val config = AppConfig(
            vless = VlessInboundConfig(
                enabled = true,
                port = 14443,
                uuid = "12345678-1234-1234-1234-123456789abc",
                realityEnabled = true,
                realityServerName = "www.microsoft.com",
                realityPrivateKey = "privKeyAbc123",
                realityPublicKey = "pubKeyXyz789",
                realityShortId = "deadbeef"
            ),
            socks = SocksInboundConfig(enabled = false),
            http = HttpInboundConfig(enabled = false)
        )

        val rawJson = SingBoxRunner.buildConfigJson(config, socksBridgePort = null)
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val vlessIn = root["inbounds"]!!.jsonArray[0].jsonObject
        val user = vlessIn["users"]!!.jsonArray[0].jsonObject
        assertEquals("xtls-rprx-vision", user["flow"]!!.jsonPrimitive.content)

        val reality = vlessIn["tls"]!!.jsonObject["reality"]!!.jsonObject
        assertTrue(reality["enabled"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("privKeyAbc123", reality["private_key"]!!.jsonPrimitive.content)
        assertEquals("deadbeef", reality["short_id"]!!.jsonArray[0].jsonPrimitive.content)
    }

    @Test
    fun `parseRealityKeypairOutput extracts keys and strips ansi`() {
        val sample = "\u001B[32mPrivateKey: my_priv_key_123\u001B[0m\nPublicKey: my_pub_key_456\n"
        val parsed = SingBoxRunner.parseRealityKeypairOutput(sample)
        assertNotNull(parsed)
        assertEquals("my_priv_key_123", parsed!!.first)
        assertEquals("my_pub_key_456", parsed.second)
        assertNull(SingBoxRunner.parseRealityKeypairOutput("invalid output"))
    }

    @Test
    fun `cloudflare enabled adds dedicated loopback vless ws inbound even when main vless is disabled`() {
        val config = AppConfig(
            vless = VlessInboundConfig(
                enabled = false,
                uuid = "99999999-8888-7777-6666-555555555555",
                realityEnabled = true,
                realityPrivateKey = "privKey"
            ),
            socks = SocksInboundConfig(enabled = false),
            http = HttpInboundConfig(enabled = false),
            cloudflare = CloudflareConfig(
                enabled = true,
                localLoopbackPort = 18443,
                wsPath = "cf-exit"
            )
        )

        val rawJson = SingBoxRunner.buildConfigJson(config, socksBridgePort = null)
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val inbounds = root["inbounds"]!!.jsonArray
        assertEquals(1, inbounds.size)

        val cfIn = inbounds[0].jsonObject
        assertEquals("vless", cfIn["type"]!!.jsonPrimitive.content)
        assertEquals("vless-cf-in", cfIn["tag"]!!.jsonPrimitive.content)
        assertEquals("127.0.0.1", cfIn["listen"]!!.jsonPrimitive.content)
        assertEquals("18443", cfIn["listen_port"]!!.jsonPrimitive.content)
        assertEquals(
            "99999999-8888-7777-6666-555555555555",
            cfIn["users"]!!.jsonArray[0].jsonObject["uuid"]!!.jsonPrimitive.content
        )
        val transport = cfIn["transport"]!!.jsonObject
        assertEquals("ws", transport["type"]!!.jsonPrimitive.content)
        assertEquals("/cf-exit", transport["path"]!!.jsonPrimitive.content)
    }

    @Test
    fun `default AppConfig binds dual-stack ipv6 wildcard`() {
        val defaultCfg = AppConfig()
        assertEquals("::", defaultCfg.bindAddress)
        val rawJson = SingBoxRunner.buildConfigJson(defaultCfg, socksBridgePort = null)
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val vlessIn = root["inbounds"]!!.jsonArray[0].jsonObject
        assertEquals("::", vlessIn["listen"]!!.jsonPrimitive.content)
    }
}
