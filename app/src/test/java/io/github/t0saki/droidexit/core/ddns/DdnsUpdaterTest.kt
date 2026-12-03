package io.github.t0saki.droidexit.core.ddns

import io.github.t0saki.droidexit.core.model.DdnsConfig
import io.github.t0saki.droidexit.core.model.DdnsProvider
import io.github.t0saki.droidexit.core.model.DdnsRecordMode
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DdnsUpdaterTest {

    @Test
    fun `default DdnsConfig targets Cloudflare IPV6_AAAA unproxied`() {
        val cfg = DdnsConfig()
        assertEquals(DdnsProvider.CLOUDFLARE, cfg.provider)
        assertEquals(DdnsRecordMode.IPV6_AAAA, cfg.recordMode)
        assertFalse(cfg.cfProxied)
        assertEquals(60, cfg.ttl)
    }

    @Test
    fun `candidateZoneNames generates hierarchical parent domain candidates`() {
        assertEquals(
            listOf("s20.sg.example.com", "sg.example.com", "example.com"),
            DdnsUpdater.candidateZoneNames("https://S20.SG.Example.com/")
        )
        assertEquals(
            listOf("example.com"),
            DdnsUpdater.candidateZoneNames("example.com.")
        )
        assertTrue(DdnsUpdater.candidateZoneNames("localhost").isEmpty())
    }

    @Test
    fun `buildCloudflareRecordPayload formats AAAA record and enforces auto ttl when proxied`() {
        val unproxiedJson = DdnsUpdater.buildCloudflareRecordPayload(
            type = "AAAA",
            name = "s20.example.com",
            content = "2404:e800:1234::88",
            ttl = 60,
            proxied = false
        )
        val obj1 = Json.parseToJsonElement(unproxiedJson).jsonObject
        assertEquals("AAAA", obj1["type"]!!.jsonPrimitive.content)
        assertEquals("s20.example.com", obj1["name"]!!.jsonPrimitive.content)
        assertEquals("2404:e800:1234::88", obj1["content"]!!.jsonPrimitive.content)
        assertEquals(60, obj1["ttl"]!!.jsonPrimitive.int)
        assertFalse(obj1["proxied"]!!.jsonPrimitive.boolean)

        val proxiedJson = DdnsUpdater.buildCloudflareRecordPayload(
            type = "A",
            name = "s20.example.com",
            content = "1.2.3.4",
            ttl = 300,
            proxied = true
        )
        val obj2 = Json.parseToJsonElement(proxiedJson).jsonObject
        assertEquals(1, obj2["ttl"]!!.jsonPrimitive.int)
        assertTrue(obj2["proxied"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `parseCloudflareTraceIp extracts ip and strips zone suffix`() {
        val trace = """
            fl=21f123
            h=1.1.1.1
            ip=2404:e800:5566::abcd%rmnet_data0
            ts=1733200000.123
            visit_scheme=https
        """.trimIndent()
        assertEquals("2404:e800:5566::abcd", DdnsUpdater.parseCloudflareTraceIp(trace))
        assertNull(DdnsUpdater.parseCloudflareTraceIp("fl=21f123\nh=1.1.1.1"))
    }

    @Test
    fun `IPv6 global unicast and IPv4 public filters reject CGNAT, RFC1918, ULA, link-local, and CLAT`() {
        assertTrue(NetworkInterfaceInfo.isGlobalUnicastIpv6String("2404:e800:1234::1"))
        assertTrue(NetworkInterfaceInfo.isGlobalUnicastIpv6String("2606:4700:4700::1111"))
        assertFalse(NetworkInterfaceInfo.isGlobalUnicastIpv6String("fe80::1234"))
        assertFalse(NetworkInterfaceInfo.isGlobalUnicastIpv6String("fd7a:115c:a1e0::1"))
        assertFalse(NetworkInterfaceInfo.isGlobalUnicastIpv6String("fc00::1"))
        assertFalse(NetworkInterfaceInfo.isGlobalUnicastIpv6String("::1"))

        assertTrue(NetworkInterfaceInfo.isPublicRoutableIpv4String("8.8.8.8"))
        assertTrue(NetworkInterfaceInfo.isPublicRoutableIpv4String("1.1.1.1"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("100.64.0.1"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("100.127.255.254"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("10.144.144.1"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("172.16.5.4"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("192.168.1.10"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("192.0.0.4"))
        assertFalse(NetworkInterfaceInfo.isPublicRoutableIpv4String("127.0.0.1"))
    }

    @Test
    fun `DuckDNS and Custom Webhook URL builders substitute IPv6 and domain cleanly`() {
        val duckUrl = DdnsUpdater.buildDuckDnsUpdateUrl(
            domain = "s20node.duckdns.org",
            token = "duck-tok-123",
            ipv4 = null,
            ipv6 = "2404:e800::99"
        )
        assertEquals(
            "https://www.duckdns.org/update?domains=s20node&token=duck-tok-123&ipv6=2404%3Ae800%3A%3A99",
            duckUrl
        )

        val customUrl = DdnsUpdater.expandCustomWebhookUrl(
            template = "https://ddns.example.org/nic/update?hostname={domain}&myip={ip}&v6={ipv6}&key={token}",
            domain = "s20.example.org",
            ipv4 = null,
            ipv6 = "2404:e800::99",
            token = "sec1"
        )
        assertEquals(
            "https://ddns.example.org/nic/update?hostname=s20.example.org&myip=2404%3Ae800%3A%3A99&v6=2404%3Ae800%3A%3A99&key=sec1",
            customUrl
        )
    }
}
