package io.github.t0saki.droidexit.core.share

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.HttpInboundConfig
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import io.github.t0saki.droidexit.core.model.SocksInboundConfig
import io.github.t0saki.droidexit.core.model.VlessInboundConfig
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

typealias ShareBundle = ShareLinkGenerator.ShareBundle

object ShareLinkGenerator {

    data class ShareBundle(
        val title: String,
        val host: String,
        val vlessUri: String?,
        val socksUri: String?,
        val httpProxyText: String?
    )

    fun buildShareBundles(
        config: AppConfig,
        interfaces: List<NetworkInterfaceInfo>,
        cfPublicHost: String? = null
    ): List<ShareBundle> {
        val bundles = mutableListOf<ShareBundle>()
        val baseRemark = config.nodeRemark.trim().ifEmpty { "DroidExit" }

        val ddnsDomain = config.ddns.domain
            .trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
        if (config.ddns.enabled && ddnsDomain.isNotEmpty()) {
            val remark = "$baseRemark-DDNS"
            val vlessUri = if (config.vless.enabled) {
                buildVlessUri(config.vless, ddnsDomain, config.vless.port, remark)
            } else {
                null
            }
            val socksUri = if (config.socks.enabled) {
                buildSocksUri(config.socks, ddnsDomain, config.socks.port, remark)
            } else {
                null
            }
            val httpText = if (config.http.enabled) {
                buildHttpProxyText(config.http, ddnsDomain, config.http.port)
            } else {
                null
            }
            if (vlessUri != null || socksUri != null || httpText != null) {
                bundles.add(
                    ShareBundle(
                        title = "DDNS 公网直连 ($ddnsDomain)",
                        host = ddnsDomain,
                        vlessUri = vlessUri,
                        socksUri = socksUri,
                        httpProxyText = httpText
                    )
                )
            }
        }

        for (iface in interfaces) {
            val host = iface.ip.trim().substringBefore('%')
            if (host.isEmpty()) continue
            val isIpv6 = host.contains(':')
            val remarkSuffix = if (isIpv6) "${iface.name}-v6" else iface.name
            val remark = "$baseRemark-$remarkSuffix"
            val vlessUri = if (config.vless.enabled) {
                buildVlessUri(config.vless, host, config.vless.port, remark)
            } else {
                null
            }
            val socksUri = if (config.socks.enabled) {
                buildSocksUri(config.socks, host, config.socks.port, remark)
            } else {
                null
            }
            val httpText = if (config.http.enabled) {
                buildHttpProxyText(config.http, host, config.http.port)
            } else {
                null
            }
            if (vlessUri != null || socksUri != null || httpText != null) {
                val ipLabel = if (isIpv6) "IPv6 [$host]" else host
                bundles.add(
                    ShareBundle(
                        title = "${iface.kind} (${iface.name}: $ipLabel)",
                        host = host,
                        vlessUri = vlessUri,
                        socksUri = socksUri,
                        httpProxyText = httpText
                    )
                )
            }
        }

        val frp = config.frpc
        val frpHost = frp.serverAddr.trim()
        if (frp.enabled && frpHost.isNotEmpty()) {
            val remark = "$baseRemark-FRP"
            val vlessUri = if (config.vless.enabled && frp.exposeVless) {
                buildVlessUri(config.vless, frpHost, frp.remoteVlessPort, remark)
            } else {
                null
            }
            val socksUri = if (config.socks.enabled && frp.exposeSocks) {
                buildSocksUri(config.socks, frpHost, frp.remoteSocksPort, remark)
            } else {
                null
            }
            val httpText = if (config.http.enabled && frp.exposeHttp) {
                buildHttpProxyText(config.http, frpHost, frp.remoteHttpPort)
            } else {
                null
            }
            if (vlessUri != null || socksUri != null || httpText != null) {
                bundles.add(
                    ShareBundle(
                        title = "FRP 公网穿透 ($frpHost)",
                        host = frpHost,
                        vlessUri = vlessUri,
                        socksUri = socksUri,
                        httpProxyText = httpText
                    )
                )
            }
        }

        val cleanCfHost = cfPublicHost
            ?.trim()
            ?.removePrefix("https://")
            ?.removePrefix("http://")
            ?.trimEnd('/')
            .orEmpty()
        if (config.cloudflare.enabled && cleanCfHost.isNotEmpty()) {
            val normalizedPath = normalizeWsPath(config.cloudflare.wsPath)
            val encodedPath = URLEncoder.encode(normalizedPath, StandardCharsets.UTF_8.name())
            val encodedRemark = URLEncoder.encode("$baseRemark-CF", StandardCharsets.UTF_8.name())
                .replace("+", "%20")
            val cfVlessUri =
                "vless://${config.vless.uuid.trim()}@$cleanCfHost:443" +
                    "?encryption=none&security=tls&type=ws" +
                    "&host=$cleanCfHost&sni=$cleanCfHost&path=$encodedPath#$encodedRemark"
            bundles.add(
                ShareBundle(
                    title = "Cloudflare 公网隧道 ($cleanCfHost)",
                    host = cleanCfHost,
                    vlessUri = cfVlessUri,
                    socksUri = null,
                    httpProxyText = null
                )
            )
        }

        return bundles
    }

    fun buildVlessUri(
        vless: VlessInboundConfig,
        host: String,
        port: Int,
        remark: String
    ): String {
        val formattedHost = formatHost(host)
        val params = LinkedHashMap<String, String>()
        params["encryption"] = "none"

        if (vless.realityEnabled) {
            params["flow"] = "xtls-rprx-vision"
            params["security"] = "reality"
            params["sni"] = vless.realityServerName.trim().ifEmpty { "www.microsoft.com" }
            params["fp"] = "chrome"
            if (vless.realityPublicKey.isNotBlank()) {
                params["pbk"] = vless.realityPublicKey.trim()
            }
            if (vless.realityShortId.isNotBlank()) {
                params["sid"] = vless.realityShortId.trim()
            }
            params["type"] = "tcp"
        } else if (vless.wsEnabled) {
            params["security"] = "none"
            params["type"] = "ws"
            val normalizedPath = normalizeWsPath(vless.wsPath)
            params["path"] = normalizedPath
        } else {
            params["security"] = "none"
            params["type"] = "tcp"
        }

        val query = params.entries.joinToString("&") { (k, v) ->
            "${urlEncode(k)}=${urlEncode(v)}"
        }
        val encodedRemark = urlEncode(remark)
        return "vless://${vless.uuid.trim()}@$formattedHost:$port?$query#$encodedRemark"
    }

    fun buildSocksUri(
        socks: SocksInboundConfig,
        host: String,
        port: Int,
        remark: String
    ): String {
        val formattedHost = formatHost(host)
        val encodedRemark = urlEncode(remark)
        return if (socks.username.isNotBlank()) {
            val rawCreds = "${socks.username}:${socks.password}"
            val encodedCreds = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(rawCreds.toByteArray(StandardCharsets.UTF_8))
            "socks://$encodedCreds@$formattedHost:$port#$encodedRemark"
        } else {
            "socks://$formattedHost:$port#$encodedRemark"
        }
    }

    fun buildHttpProxyText(
        http: HttpInboundConfig,
        host: String,
        port: Int
    ): String {
        val formattedHost = formatHost(host)
        return if (http.username.isNotBlank()) {
            "http://${urlEncode(http.username)}:${urlEncode(http.password)}@$formattedHost:$port"
        } else {
            "http://$formattedHost:$port"
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1
            )
            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = bitMatrix.width
            val height = bitMatrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    internal fun normalizeWsPath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return "/"
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    internal fun formatHost(host: String): String {
        val trimmed = host.trim().substringBefore('%')
        return if (trimmed.contains(":") && !trimmed.startsWith("[") && !trimmed.endsWith("]")) {
            "[$trimmed]"
        } else {
            trimmed
        }
    }

    private fun urlEncode(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
    }
}
