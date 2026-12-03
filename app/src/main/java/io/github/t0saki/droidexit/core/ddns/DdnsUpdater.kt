package io.github.t0saki.droidexit.core.ddns

import android.net.LinkProperties
import android.net.Network
import io.github.t0saki.droidexit.core.model.DdnsConfig
import io.github.t0saki.droidexit.core.model.DdnsIpSource
import io.github.t0saki.droidexit.core.model.DdnsProvider
import io.github.t0saki.droidexit.core.model.DdnsRecordMode
import io.github.t0saki.droidexit.core.model.DdnsState
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class DdnsUpdater(
    private val onLog: (String) -> Unit
) {
    data class ResolvedIps(
        val ipv4: String?,
        val ipv6: String?
    )

    data class SyncResult(
        val state: DdnsState,
        val lastIp: String?,
        val message: String
    )

    private data class HttpResponse(
        val statusCode: Int,
        val body: String
    )

    private val zoneIdCache = ConcurrentHashMap<String, String>()

    suspend fun syncOnce(
        config: DdnsConfig,
        selectedNetwork: Network? = null,
        linkProperties: LinkProperties? = null
    ): SyncResult = withContext(Dispatchers.IO) {
        if (!config.enabled) {
            return@withContext SyncResult(DdnsState.DISABLED, null, "DDNS 未启用")
        }

        val cleanDomain = normalizeDomain(config.domain)
        if (config.provider != DdnsProvider.CUSTOM_URL && cleanDomain.isEmpty()) {
            val msg = "DDNS 域名为空，请填写完整域名 (如 node.example.com)"
            onLog(msg)
            return@withContext SyncResult(DdnsState.ERROR, null, msg)
        }

        val resolved = resolvePublicIps(config, selectedNetwork, linkProperties)
        val needV6 = config.recordMode == DdnsRecordMode.IPV6_AAAA ||
            config.recordMode == DdnsRecordMode.DUAL_STACK
        val needV4 = config.recordMode == DdnsRecordMode.IPV4_A ||
            config.recordMode == DdnsRecordMode.DUAL_STACK

        val targetV6 = if (needV6) resolved.ipv6 else null
        val targetV4 = if (needV4) resolved.ipv4 else null

        if (targetV6 == null && targetV4 == null) {
            val modeHint = when (config.recordMode) {
                DdnsRecordMode.IPV6_AAAA -> "公网 Global IPv6 地址"
                DdnsRecordMode.IPV4_A -> "公网 IPv4 地址 (已过滤内网/CGNAT)"
                DdnsRecordMode.DUAL_STACK -> "可用的公网 IPv6 或公网 IPv4 地址"
            }
            val msg = "未检测到 $modeHint，跳过本次 DDNS 更新"
            onLog(msg)
            return@withContext SyncResult(DdnsState.ERROR, null, msg)
        }

        val ipSummary = listOfNotNull(targetV6, targetV4).joinToString(" / ")

        try {
            when (config.provider) {
                DdnsProvider.CLOUDFLARE -> syncCloudflare(
                    config = config,
                    domain = cleanDomain,
                    ipv4 = targetV4,
                    ipv6 = targetV6,
                    selectedNetwork = selectedNetwork,
                    ipSummary = ipSummary
                )

                DdnsProvider.DUCKDNS -> syncDuckDns(
                    config = config,
                    domain = cleanDomain,
                    ipv4 = targetV4,
                    ipv6 = targetV6,
                    selectedNetwork = selectedNetwork,
                    ipSummary = ipSummary
                )

                DdnsProvider.CUSTOM_URL -> syncCustomWebhook(
                    config = config,
                    domain = cleanDomain,
                    ipv4 = targetV4,
                    ipv6 = targetV6,
                    selectedNetwork = selectedNetwork,
                    ipSummary = ipSummary
                )
            }
        } catch (e: Exception) {
            val msg = "DDNS 同步异常: ${e.message ?: e.javaClass.simpleName}"
            onLog(msg)
            SyncResult(DdnsState.ERROR, ipSummary, msg)
        }
    }

    private fun resolvePublicIps(
        config: DdnsConfig,
        selectedNetwork: Network?,
        linkProperties: LinkProperties?
    ): ResolvedIps {
        val needV6 = config.recordMode == DdnsRecordMode.IPV6_AAAA ||
            config.recordMode == DdnsRecordMode.DUAL_STACK
        val needV4 = config.recordMode == DdnsRecordMode.IPV4_A ||
            config.recordMode == DdnsRecordMode.DUAL_STACK

        if (config.ipSource == DdnsIpSource.TRACE_API) {
            val v6 = if (needV6) fetchTraceIp(ipv6 = true, selectedNetwork = selectedNetwork) else null
            val v4 = if (needV4) fetchTraceIp(ipv6 = false, selectedNetwork = selectedNetwork) else null
            return ResolvedIps(ipv4 = v4, ipv6 = v6)
        }

        // INTERFACE_FIRST: inspect LinkProperties of active/forced network first, then NetworkInterfaces
        var ifaceV6: String? = null
        var ifaceV4: String? = null

        if (linkProperties != null) {
            val addrs = linkProperties.linkAddresses.mapNotNull { it.address }
            if (needV6) {
                ifaceV6 = addrs.filterIsInstance<Inet6Address>()
                    .firstOrNull { NetworkInterfaceInfo.isGlobalUnicastIpv6(it) }
                    ?.hostAddress
                    ?.substringBefore('%')
            }
            if (needV4) {
                ifaceV4 = addrs.filterIsInstance<Inet4Address>()
                    .firstOrNull { NetworkInterfaceInfo.isPublicRoutableIpv4(it) }
                    ?.hostAddress
            }
        }

        if (selectedNetwork == null && (ifaceV6 == null && needV6 || ifaceV4 == null && needV4)) {
            val scanned = NetworkInterfaceInfo.scanActiveInterfaces()
            // Prefer physical interfaces (Cellular / Wi-Fi / Ethernet) over VPN/Overlay for DDNS
            val ordered = scanned.sortedBy {
                if (it.kind.startsWith("VPN")) 1 else 0
            }
            if (needV6 && ifaceV6 == null) {
                ifaceV6 = ordered.firstOrNull { NetworkInterfaceInfo.isGlobalUnicastIpv6String(it.ip) }?.ip
            }
            if (needV4 && ifaceV4 == null) {
                ifaceV4 = ordered.firstOrNull { NetworkInterfaceInfo.isPublicRoutableIpv4String(it.ip) }?.ip
            }
        }

        // Fallback to Cloudflare Trace API only when interface inspection found no usable IP
        var finalV6 = ifaceV6
        var finalV4 = ifaceV4

        when (config.recordMode) {
            DdnsRecordMode.IPV6_AAAA -> {
                if (finalV6 == null) {
                    finalV6 = fetchTraceIp(ipv6 = true, selectedNetwork = selectedNetwork)
                }
            }
            DdnsRecordMode.IPV4_A -> {
                if (finalV4 == null) {
                    finalV4 = fetchTraceIp(ipv6 = false, selectedNetwork = selectedNetwork)
                }
            }
            DdnsRecordMode.DUAL_STACK -> {
                // On 5G DUAL_STACK, if Global IPv6 was already found on interface while IPv4 is CGNAT,
                // do NOT query IPv4 trace so carrier CGNAT IP does not pollute the A record.
                if (finalV6 == null && finalV4 == null) {
                    finalV6 = fetchTraceIp(ipv6 = true, selectedNetwork = selectedNetwork)
                    finalV4 = fetchTraceIp(ipv6 = false, selectedNetwork = selectedNetwork)
                }
            }
        }

        return ResolvedIps(ipv4 = finalV4, ipv6 = finalV6)
    }

    private fun fetchTraceIp(ipv6: Boolean, selectedNetwork: Network?): String? {
        val urls = if (ipv6) TRACE_IPV6_URLS else TRACE_IPV4_URLS
        for (endpoint in urls) {
            val resp = runCatching {
                executeHttp(
                    urlStr = endpoint,
                    method = "GET",
                    headers = emptyMap(),
                    body = null,
                    selectedNetwork = selectedNetwork,
                    timeoutMs = 5_000
                )
            }.getOrNull() ?: continue

            if (resp.statusCode in 200..299) {
                val parsed = parseCloudflareTraceIp(resp.body) ?: continue
                val valid = if (ipv6) {
                    NetworkInterfaceInfo.isGlobalUnicastIpv6String(parsed)
                } else {
                    NetworkInterfaceInfo.isPublicRoutableIpv4String(parsed)
                }
                if (valid) return parsed
            }
        }
        return null
    }

    private fun syncCloudflare(
        config: DdnsConfig,
        domain: String,
        ipv4: String?,
        ipv6: String?,
        selectedNetwork: Network?,
        ipSummary: String
    ): SyncResult {
        val token = config.cfApiToken.trim()
        if (token.isEmpty()) {
            val msg = "Cloudflare API Token 未配置"
            onLog(msg)
            return SyncResult(DdnsState.ERROR, ipSummary, msg)
        }

        val headers = mapOf(
            "Authorization" to "Bearer $token",
            "Content-Type" to "application/json",
            "Accept" to "application/json"
        )

        val zoneId = resolveCloudflareZoneId(config, domain, headers, selectedNetwork)
        if (zoneId == null) {
            val msg = "无法匹配域名 $domain 所属的 Cloudflare Zone，请检查 API Token Zone:Read 权限或手动填写 Zone ID"
            onLog(msg)
            return SyncResult(DdnsState.ERROR, ipSummary, msg)
        }

        val actions = mutableListOf<String>()
        if (ipv6 != null) {
            val status = upsertCloudflareRecord(
                zoneId = zoneId,
                recordType = "AAAA",
                domain = domain,
                ip = ipv6,
                ttl = config.ttl,
                proxied = config.cfProxied,
                headers = headers,
                selectedNetwork = selectedNetwork
            )
            actions.add("AAAA=$ipv6 ($status)")
        }
        if (ipv4 != null) {
            val status = upsertCloudflareRecord(
                zoneId = zoneId,
                recordType = "A",
                domain = domain,
                ip = ipv4,
                ttl = config.ttl,
                proxied = config.cfProxied,
                headers = headers,
                selectedNetwork = selectedNetwork
            )
            actions.add("A=$ipv4 ($status)")
        }

        val summaryMsg = "Cloudflare DDNS 已同步: $domain -> ${actions.joinToString(", ")}"
        onLog(summaryMsg)
        return SyncResult(DdnsState.SYNCED, ipSummary, summaryMsg)
    }

    private fun resolveCloudflareZoneId(
        config: DdnsConfig,
        domain: String,
        headers: Map<String, String>,
        selectedNetwork: Network?
    ): String? {
        val explicit = config.cfZoneId.trim()
        if (explicit.isNotEmpty()) return explicit

        zoneIdCache[domain]?.let { return it }

        for (candidateZone in candidateZoneNames(domain)) {
            val url = "$CF_API_BASE/zones?name=${urlEncode(candidateZone)}&status=active"
            val resp = executeHttp(url, "GET", headers, null, selectedNetwork)
            if (resp.statusCode !in 200..299) continue
            val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull() ?: continue
            val success = root["success"]?.jsonPrimitive?.booleanOrNull ?: false
            if (!success) continue
            val firstZone = root["result"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            val id = firstZone["id"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (id.isNotEmpty()) {
                zoneIdCache[domain] = id
                return id
            }
        }
        return null
    }

    private fun upsertCloudflareRecord(
        zoneId: String,
        recordType: String,
        domain: String,
        ip: String,
        ttl: Int,
        proxied: Boolean,
        headers: Map<String, String>,
        selectedNetwork: Network?
    ): String {
        val effectiveTtl = normalizeCloudflareTtl(ttl, proxied)
        val listUrl =
            "$CF_API_BASE/zones/$zoneId/dns_records?type=$recordType&name=${urlEncode(domain)}"
        val listResp = executeHttp(listUrl, "GET", headers, null, selectedNetwork)
        if (listResp.statusCode !in 200..299) {
            throw IllegalStateException("查询 Cloudflare $recordType 记录失败 (HTTP ${listResp.statusCode})")
        }

        val listJson = json.parseToJsonElement(listResp.body).jsonObject
        if (listJson["success"]?.jsonPrimitive?.booleanOrNull != true) {
            throw IllegalStateException("Cloudflare API 返回错误: ${extractCfError(listJson)}")
        }

        val existing = listJson["result"]?.jsonArray?.firstOrNull()?.jsonObject
        val payload = buildCloudflareRecordPayload(
            type = recordType,
            name = domain,
            content = ip,
            ttl = effectiveTtl,
            proxied = proxied
        )

        if (existing == null) {
            val createUrl = "$CF_API_BASE/zones/$zoneId/dns_records"
            val createResp = executeHttp(createUrl, "POST", headers, payload, selectedNetwork)
            val createJson = runCatching { json.parseToJsonElement(createResp.body).jsonObject }.getOrNull()
            if (createResp.statusCode !in 200..299 ||
                createJson?.get("success")?.jsonPrimitive?.booleanOrNull != true
            ) {
                val reason = createJson?.let { extractCfError(it) } ?: "HTTP ${createResp.statusCode}"
                throw IllegalStateException("创建 $recordType 记录失败: $reason")
            }
            return "新建"
        }

        val recordId = existing["id"]?.jsonPrimitive?.content.orEmpty()
        val oldContent = existing["content"]?.jsonPrimitive?.content.orEmpty()
        val oldProxied = existing["proxied"]?.jsonPrimitive?.booleanOrNull ?: false
        val oldTtl = existing["ttl"]?.jsonPrimitive?.intOrNull ?: effectiveTtl

        if (oldContent.equals(ip, ignoreCase = true) &&
            oldProxied == proxied &&
            (proxied || oldTtl == effectiveTtl)
        ) {
            return "未变化"
        }

        val updateUrl = "$CF_API_BASE/zones/$zoneId/dns_records/$recordId"
        val updateResp = executeHttp(updateUrl, "PUT", headers, payload, selectedNetwork)
        val updateJson = runCatching { json.parseToJsonElement(updateResp.body).jsonObject }.getOrNull()
        if (updateResp.statusCode !in 200..299 ||
            updateJson?.get("success")?.jsonPrimitive?.booleanOrNull != true
        ) {
            val reason = updateJson?.let { extractCfError(it) } ?: "HTTP ${updateResp.statusCode}"
            throw IllegalStateException("更新 $recordType 记录失败: $reason")
        }
        return "已更新"
    }

    private fun syncDuckDns(
        config: DdnsConfig,
        domain: String,
        ipv4: String?,
        ipv6: String?,
        selectedNetwork: Network?,
        ipSummary: String
    ): SyncResult {
        val token = config.duckDnsToken.trim()
        if (token.isEmpty()) {
            val msg = "DuckDNS Token 未配置"
            onLog(msg)
            return SyncResult(DdnsState.ERROR, ipSummary, msg)
        }
        val url = buildDuckDnsUpdateUrl(domain, token, ipv4, ipv6)
        val resp = executeHttp(url, "GET", emptyMap(), null, selectedNetwork)
        return if (resp.statusCode in 200..299 && resp.body.trim().startsWith("OK", ignoreCase = true)) {
            val msg = "DuckDNS 已同步: $domain -> $ipSummary"
            onLog(msg)
            SyncResult(DdnsState.SYNCED, ipSummary, msg)
        } else {
            val msg = "DuckDNS 更新失败 (HTTP ${resp.statusCode}: ${resp.body.take(80).trim()})"
            onLog(msg)
            SyncResult(DdnsState.ERROR, ipSummary, msg)
        }
    }

    private fun syncCustomWebhook(
        config: DdnsConfig,
        domain: String,
        ipv4: String?,
        ipv6: String?,
        selectedNetwork: Network?,
        ipSummary: String
    ): SyncResult {
        val template = config.customUpdateUrl.trim()
        if (template.isEmpty()) {
            val msg = "自定义 DDNS Webhook URL 未配置"
            onLog(msg)
            return SyncResult(DdnsState.ERROR, ipSummary, msg)
        }
        val token = config.cfApiToken.trim().ifEmpty { config.duckDnsToken.trim() }
        val targetUrl = expandCustomWebhookUrl(
            template = template,
            domain = domain,
            ipv4 = ipv4,
            ipv6 = ipv6,
            token = token
        )
        val resp = executeHttp(targetUrl, "GET", emptyMap(), null, selectedNetwork)
        return if (resp.statusCode in 200..299) {
            val msg = "自定义 DDNS 已同步: $ipSummary (HTTP ${resp.statusCode})"
            onLog(msg)
            SyncResult(DdnsState.SYNCED, ipSummary, msg)
        } else {
            val msg = "自定义 DDNS 请求失败 (HTTP ${resp.statusCode})"
            onLog(msg)
            SyncResult(DdnsState.ERROR, ipSummary, msg)
        }
    }

    private fun executeHttp(
        urlStr: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        selectedNetwork: Network?,
        timeoutMs: Int = 10_000
    ): HttpResponse {
        val url = URL(urlStr)
        val rawConn = if (selectedNetwork != null) {
            selectedNetwork.openConnection(url)
        } else {
            url.openConnection()
        }
        val conn = rawConn as HttpURLConnection
        return try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.useCaches = false
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DroidExit/0.1.1")
            for ((k, v) in headers) {
                conn.setRequestProperty(k, v)
            }
            if (body != null) {
                conn.doOutput = true
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(body)
                    writer.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val CF_API_BASE = "https://api.cloudflare.com/client/v4"

        private val TRACE_IPV6_URLS = listOf(
            "https://[2606:4700:4700::1111]/cdn-cgi/trace",
            "https://[2606:4700:4700::1001]/cdn-cgi/trace"
        )

        private val TRACE_IPV4_URLS = listOf(
            "https://1.1.1.1/cdn-cgi/trace",
            "https://1.0.0.1/cdn-cgi/trace"
        )

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun normalizeDomain(raw: String): String {
            return raw.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/', '.')
                .lowercase()
        }

        fun candidateZoneNames(domain: String): List<String> {
            val clean = normalizeDomain(domain)
            val labels = clean.split('.').filter { it.isNotEmpty() }
            if (labels.size < 2) return emptyList()
            val candidates = mutableListOf<String>()
            for (startIdx in 0..(labels.size - 2)) {
                candidates.add(labels.subList(startIdx, labels.size).joinToString("."))
            }
            return candidates
        }

        fun normalizeCloudflareTtl(ttl: Int, proxied: Boolean): Int {
            if (proxied || ttl == 1) return 1
            return ttl.coerceIn(60, 86_400)
        }

        fun buildCloudflareRecordPayload(
            type: String,
            name: String,
            content: String,
            ttl: Int,
            proxied: Boolean
        ): String {
            val obj = buildJsonObject {
                put("type", type)
                put("name", normalizeDomain(name))
                put("content", content.trim())
                put("ttl", normalizeCloudflareTtl(ttl, proxied))
                put("proxied", proxied)
            }
            return json.encodeToString(JsonObject.serializer(), obj)
        }

        fun parseCloudflareTraceIp(traceBody: String): String? {
            for (line in traceBody.lineSequence()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("ip=")) {
                    val value = trimmed.substringAfter("ip=").trim().substringBefore('%')
                    if (value.isNotEmpty()) return value
                }
            }
            return null
        }

        fun buildDuckDnsUpdateUrl(
            domain: String,
            token: String,
            ipv4: String?,
            ipv6: String?
        ): String {
            val subdomain = normalizeDomain(domain).removeSuffix(".duckdns.org")
            return buildString {
                append("https://www.duckdns.org/update?domains=")
                append(urlEncode(subdomain))
                append("&token=")
                append(urlEncode(token.trim()))
                if (!ipv4.isNullOrBlank()) {
                    append("&ip=")
                    append(urlEncode(ipv4.trim()))
                }
                if (!ipv6.isNullOrBlank()) {
                    append("&ipv6=")
                    append(urlEncode(ipv6.trim()))
                }
            }
        }

        fun expandCustomWebhookUrl(
            template: String,
            domain: String,
            ipv4: String?,
            ipv6: String?,
            token: String
        ): String {
            val primaryIp = ipv6 ?: ipv4 ?: ""
            return template.trim()
                .replace("{domain}", urlEncode(domain))
                .replace("{ip}", urlEncode(primaryIp))
                .replace("{ipv4}", urlEncode(ipv4.orEmpty()))
                .replace("{ipv6}", urlEncode(ipv6.orEmpty()))
                .replace("{token}", urlEncode(token))
        }

        private fun extractCfError(root: JsonObject): String {
            val errArr = root["errors"]?.jsonArray
            val firstMsg = errArr?.firstOrNull()?.jsonObject?.get("message")?.jsonPrimitive?.content
            return firstMsg ?: root.toString().take(120)
        }

        private fun urlEncode(value: String): String {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name())
                .replace("+", "%20")
        }
    }
}
