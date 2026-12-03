package io.github.t0saki.droidexit.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CfState
import io.github.t0saki.droidexit.core.model.CfTransportProtocol
import io.github.t0saki.droidexit.core.model.CfTunnelMode
import io.github.t0saki.droidexit.core.model.CloudflareConfig
import io.github.t0saki.droidexit.core.model.DdnsConfig
import io.github.t0saki.droidexit.core.model.DdnsIpSource
import io.github.t0saki.droidexit.core.model.DdnsProvider
import io.github.t0saki.droidexit.core.model.DdnsRecordMode
import io.github.t0saki.droidexit.core.model.DdnsState
import io.github.t0saki.droidexit.core.model.FrpcConfig
import io.github.t0saki.droidexit.core.model.RuntimeStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrpScreen(
    config: AppConfig,
    status: RuntimeStatus,
    isSyncingDdns: Boolean,
    onSaveDdns: (DdnsConfig) -> Unit,
    onTriggerDdnsSync: (DdnsConfig?) -> Unit,
    onSaveCloudflare: (CloudflareConfig) -> Unit,
    onSaveFrpc: (FrpcConfig) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ddns = config.ddns
    val cf = config.cloudflare
    val frp = config.frpc

    // DDNS local draft state
    var ddnsDirty by rememberSaveable { mutableStateOf(false) }
    var ddnsEnabled by rememberSaveable { mutableStateOf(ddns.enabled) }
    var ddnsProviderName by rememberSaveable { mutableStateOf(ddns.provider.name) }
    var ddnsDomain by rememberSaveable { mutableStateOf(ddns.domain) }
    var ddnsCfApiToken by rememberSaveable { mutableStateOf(ddns.cfApiToken) }
    var showDdnsCfToken by remember { mutableStateOf(false) }
    var ddnsCfZoneId by rememberSaveable { mutableStateOf(ddns.cfZoneId) }
    var ddnsCfProxied by rememberSaveable { mutableStateOf(ddns.cfProxied) }
    var ddnsTtlText by rememberSaveable { mutableStateOf(ddns.ttl.toString()) }
    var ddnsRecordModeName by rememberSaveable { mutableStateOf(ddns.recordMode.name) }
    var ddnsIpSourceName by rememberSaveable { mutableStateOf(ddns.ipSource.name) }
    var ddnsDuckToken by rememberSaveable { mutableStateOf(ddns.duckDnsToken) }
    var showDdnsDuckToken by remember { mutableStateOf(false) }
    var ddnsCustomUrl by rememberSaveable { mutableStateOf(ddns.customUpdateUrl) }
    var ddnsIntervalText by rememberSaveable { mutableStateOf(ddns.updateIntervalMinutes.toString()) }

    val ddnsProvider = remember(ddnsProviderName) {
        DdnsProvider.entries.firstOrNull { it.name == ddnsProviderName } ?: DdnsProvider.CLOUDFLARE
    }
    val ddnsRecordMode = remember(ddnsRecordModeName) {
        DdnsRecordMode.entries.firstOrNull { it.name == ddnsRecordModeName } ?: DdnsRecordMode.IPV6_AAAA
    }
    val ddnsIpSource = remember(ddnsIpSourceName) {
        DdnsIpSource.entries.firstOrNull { it.name == ddnsIpSourceName } ?: DdnsIpSource.INTERFACE_FIRST
    }

    LaunchedEffect(ddns) {
        if (!ddnsDirty) {
            ddnsEnabled = ddns.enabled
            ddnsProviderName = ddns.provider.name
            ddnsDomain = ddns.domain
            ddnsCfApiToken = ddns.cfApiToken
            ddnsCfZoneId = ddns.cfZoneId
            ddnsCfProxied = ddns.cfProxied
            ddnsTtlText = ddns.ttl.toString()
            ddnsRecordModeName = ddns.recordMode.name
            ddnsIpSourceName = ddns.ipSource.name
            ddnsDuckToken = ddns.duckDnsToken
            ddnsCustomUrl = ddns.customUpdateUrl
            ddnsIntervalText = ddns.updateIntervalMinutes.toString()
        }
    }

    // Cloudflare Tunnel local draft state
    var cfDirty by rememberSaveable { mutableStateOf(false) }
    var cfEnabled by rememberSaveable { mutableStateOf(cf.enabled) }
    var cfModeName by rememberSaveable { mutableStateOf(cf.mode.name) }
    var cfTunnelToken by rememberSaveable { mutableStateOf(cf.tunnelToken) }
    var showCfToken by remember { mutableStateOf(false) }
    var cfPublicHostname by rememberSaveable { mutableStateOf(cf.publicHostname) }
    var cfWsPath by rememberSaveable { mutableStateOf(cf.wsPath) }
    var cfLocalLoopbackPortText by rememberSaveable { mutableStateOf(cf.localLoopbackPort.toString()) }
    var cfProtocolName by rememberSaveable { mutableStateOf(cf.protocol.name) }

    val cfMode = remember(cfModeName) {
        CfTunnelMode.entries.firstOrNull { it.name == cfModeName } ?: CfTunnelMode.QUICK_TUNNEL
    }
    val cfProtocol = remember(cfProtocolName) {
        CfTransportProtocol.entries.firstOrNull { it.name == cfProtocolName } ?: CfTransportProtocol.AUTO
    }

    LaunchedEffect(cf) {
        if (!cfDirty) {
            cfEnabled = cf.enabled
            cfModeName = cf.mode.name
            cfTunnelToken = cf.tunnelToken
            cfPublicHostname = cf.publicHostname
            cfWsPath = cf.wsPath
            cfLocalLoopbackPortText = cf.localLoopbackPort.toString()
            cfProtocolName = cf.protocol.name
        }
    }

    // frpc local draft state
    var frpDirty by rememberSaveable { mutableStateOf(false) }
    var frpEnabled by rememberSaveable { mutableStateOf(frp.enabled) }
    var serverAddr by rememberSaveable { mutableStateOf(frp.serverAddr) }
    var serverPortText by rememberSaveable { mutableStateOf(frp.serverPort.toString()) }
    var authToken by rememberSaveable { mutableStateOf(frp.authToken) }
    var showAuthToken by remember { mutableStateOf(false) }
    var tlsEnable by rememberSaveable { mutableStateOf(frp.tlsEnable) }
    var dnsServer by rememberSaveable { mutableStateOf(frp.dnsServer) }

    var exposeVless by rememberSaveable { mutableStateOf(frp.exposeVless) }
    var remoteVlessPortText by rememberSaveable { mutableStateOf(frp.remoteVlessPort.toString()) }
    var exposeSocks by rememberSaveable { mutableStateOf(frp.exposeSocks) }
    var remoteSocksPortText by rememberSaveable { mutableStateOf(frp.remoteSocksPort.toString()) }
    var exposeHttp by rememberSaveable { mutableStateOf(frp.exposeHttp) }
    var remoteHttpPortText by rememberSaveable { mutableStateOf(frp.remoteHttpPort.toString()) }

    var useCustomToml by rememberSaveable { mutableStateOf(frp.useCustomToml) }
    var customToml by rememberSaveable { mutableStateOf(frp.customToml) }

    LaunchedEffect(frp) {
        if (!frpDirty) {
            frpEnabled = frp.enabled
            serverAddr = frp.serverAddr
            serverPortText = frp.serverPort.toString()
            authToken = frp.authToken
            tlsEnable = frp.tlsEnable
            dnsServer = frp.dnsServer
            exposeVless = frp.exposeVless
            remoteVlessPortText = frp.remoteVlessPort.toString()
            exposeSocks = frp.exposeSocks
            remoteSocksPortText = frp.remoteSocksPort.toString()
            exposeHttp = frp.exposeHttp
            remoteHttpPortText = frp.remoteHttpPort.toString()
            useCustomToml = frp.useCustomToml
            customToml = frp.customToml
        }
    }

    fun buildCurrentDdnsConfigOrNull(): DdnsConfig? {
        val ttlVal = ddnsTtlText.toIntOrNull() ?: 60
        val intervalVal = (ddnsIntervalText.toIntOrNull() ?: 5).coerceIn(1, 1440)
        val trimmedDomain = ddnsDomain.trim()

        if (ddnsEnabled) {
            if (trimmedDomain.isBlank() && ddnsProvider != DdnsProvider.CUSTOM_URL) {
                onShowMessage("请填写需要更新的 DDNS 完整域名")
                return null
            }
            when (ddnsProvider) {
                DdnsProvider.CLOUDFLARE -> {
                    if (ddnsCfApiToken.isBlank()) {
                        onShowMessage("Cloudflare DDNS 请填写具备 DNS 编辑权限的 API Token")
                        return null
                    }
                }
                DdnsProvider.DUCKDNS -> {
                    if (ddnsDuckToken.isBlank()) {
                        onShowMessage("DuckDNS 模式请填写 DuckDNS Token")
                        return null
                    }
                }
                DdnsProvider.CUSTOM_URL -> {
                    if (ddnsCustomUrl.isBlank()) {
                        onShowMessage("自定义 URL 模式请填写 Webhook 更新地址")
                        return null
                    }
                }
            }
        }

        return DdnsConfig(
            enabled = ddnsEnabled,
            provider = ddnsProvider,
            domain = trimmedDomain,
            cfApiToken = ddnsCfApiToken.trim(),
            cfZoneId = ddnsCfZoneId.trim(),
            cfProxied = ddnsCfProxied,
            ttl = ttlVal.coerceAtLeast(1),
            recordMode = ddnsRecordMode,
            ipSource = ddnsIpSource,
            duckDnsToken = ddnsDuckToken.trim(),
            customUpdateUrl = ddnsCustomUrl.trim(),
            updateIntervalMinutes = intervalVal
        )
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Overview info banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Text(
                    text = "5G 手机有公网 IPv6 / IPv4 时推荐开启 DDNS 动态域名直连（跑满原生带宽）；若运营商拦截入站连接或无公网 IP，可开启内置 Cloudflare Tunnel 或自建 frps 穿透；若使用外置 EasyTier / Tailscale / 局域网直连，全部保持关闭即可直接通过本机网卡 IP 访问。",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // ==========================================
        // Section 1: Built-in DDNS Direct Public Access
        // ==========================================
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = Color(0xFF06B6D4),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "DDNS 动态域名公网直连",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "自动同步 5G 公网 IPv6 (AAAA) / IPv4 (A) 至 Cloudflare DNS 等服务商",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = ddnsEnabled,
                        onCheckedChange = {
                            ddnsEnabled = it
                            ddnsDirty = true
                        }
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = "5G 公网直连提示：5G 蜂窝网络通常分配全球唯一公网 IPv6（无 NAT），配合入站监听 :: 可零中转直连本机 VLESS Reality / SOCKS5；注意部分移动运营商基站防火墙可能默认拦截外部入站连接，若直连不通可同时开启下方 Cloudflare Tunnel 穿透保底。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }

                // Live DDNS status & sync now bar
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    ),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "DDNS 同步状态",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                DdnsInlineBadge(ddnsState = status.ddnsState)
                            }

                            FilledTonalButton(
                                onClick = {
                                    val draft = buildCurrentDdnsConfigOrNull() ?: return@FilledTonalButton
                                    ddnsDirty = false
                                    onTriggerDdnsSync(draft)
                                },
                                enabled = !isSyncingDdns,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                if (isSyncingDdns || status.ddnsState == DdnsState.UPDATING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("立即同步 DDNS", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        val lastTimeStr = status.ddnsLastUpdatedMs?.let { ts ->
                            SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ts))
                        }
                        Text(
                            text = buildString {
                                append("最近同步 IP: ")
                                append(status.ddnsLastIp ?: "暂无")
                                if (lastTimeStr != null) {
                                    append(" · 更新于 ")
                                    append(lastTimeStr)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )

                        if (!status.ddnsMessage.isNullOrBlank()) {
                            Text(
                                text = status.ddnsMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (status.ddnsState == DdnsState.ERROR) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                HorizontalDivider()

                // DDNS Provider chips
                Text(
                    text = "DNS 服务商",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val providers = listOf(
                        DdnsProvider.CLOUDFLARE to "Cloudflare DNS (推荐)",
                        DdnsProvider.DUCKDNS to "DuckDNS",
                        DdnsProvider.CUSTOM_URL to "自定义 Webhook URL"
                    )
                    providers.forEach { (prov, label) ->
                        val selected = ddnsProvider == prov
                        FilterChip(
                            selected = selected,
                            onClick = {
                                ddnsProviderName = prov.name
                                ddnsDirty = true
                            },
                            label = { Text(label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = ddnsDomain,
                    onValueChange = {
                        ddnsDomain = it.trim()
                        ddnsDirty = true
                    },
                    label = { Text("完整解析域名 (Domain)") },
                    placeholder = {
                        Text(
                            when (ddnsProvider) {
                                DdnsProvider.CLOUDFLARE -> "例如: s20-5g.example.com"
                                DdnsProvider.DUCKDNS -> "例如: myphone.duckdns.org"
                                DdnsProvider.CUSTOM_URL -> "例如: home-exit.example.com"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Record Mode selector
                Text(
                    text = "解析记录类型",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val recordOptions = listOf(
                        DdnsRecordMode.IPV6_AAAA to "仅 IPv6 AAAA (推荐·5G 蜂窝)",
                        DdnsRecordMode.IPV4_A to "仅 IPv4 A",
                        DdnsRecordMode.DUAL_STACK to "双栈 A+AAAA"
                    )
                    recordOptions.forEach { (mode, label) ->
                        val selected = ddnsRecordMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = {
                                ddnsRecordModeName = mode.name
                                ddnsDirty = true
                            },
                            label = { Text(label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }

                // IP Source selector
                Text(
                    text = "公网 IP 获取方式",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val sourceOptions = listOf(
                        DdnsIpSource.INTERFACE_FIRST to "网卡直读优先 (快速省流)",
                        DdnsIpSource.TRACE_API to "外部 Trace API 探测 (1.1.1.1)"
                    )
                    sourceOptions.forEach { (src, label) ->
                        val selected = ddnsIpSource == src
                        FilterChip(
                            selected = selected,
                            onClick = {
                                ddnsIpSourceName = src.name
                                ddnsDirty = true
                            },
                            label = { Text(label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }

                // Provider-specific fields
                AnimatedVisibility(visible = ddnsProvider == DdnsProvider.CLOUDFLARE) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = ddnsCfApiToken,
                            onValueChange = {
                                ddnsCfApiToken = it.trim()
                                ddnsDirty = true
                            },
                            label = { Text("Cloudflare API Token (需 Zone.DNS 编辑权限)") },
                            visualTransformation = if (showDdnsCfToken) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showDdnsCfToken = !showDdnsCfToken }) {
                                    Icon(
                                        imageVector = if (showDdnsCfToken) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = "切换 API Token 可见"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = ddnsCfZoneId,
                                onValueChange = {
                                    ddnsCfZoneId = it.trim()
                                    ddnsDirty = true
                                },
                                label = { Text("Zone ID (留空自动识别)") },
                                placeholder = { Text("自动匹配根域名 Zone") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )

                            OutlinedTextField(
                                value = ddnsTtlText,
                                onValueChange = {
                                    ddnsTtlText = it.filter { ch -> ch.isDigit() }
                                    ddnsDirty = true
                                },
                                label = { Text("TTL (秒)") },
                                placeholder = { Text("60") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Cloudflare 橙云代理 (Proxied)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "默认关闭（灰云 DNS-Only）：直连 VLESS Reality / SOCKS5 / 非标端口请保持关闭！",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = ddnsCfProxied,
                                onCheckedChange = {
                                    ddnsCfProxied = it
                                    ddnsDirty = true
                                }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = ddnsProvider == DdnsProvider.DUCKDNS) {
                    OutlinedTextField(
                        value = ddnsDuckToken,
                        onValueChange = {
                            ddnsDuckToken = it.trim()
                            ddnsDirty = true
                        },
                        label = { Text("DuckDNS Token") },
                        visualTransformation = if (showDdnsDuckToken) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showDdnsDuckToken = !showDdnsDuckToken }) {
                                Icon(
                                    imageVector = if (showDdnsDuckToken) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = "切换 DuckDNS Token 可见"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AnimatedVisibility(visible = ddnsProvider == DdnsProvider.CUSTOM_URL) {
                    OutlinedTextField(
                        value = ddnsCustomUrl,
                        onValueChange = {
                            ddnsCustomUrl = it.trim()
                            ddnsDirty = true
                        },
                        label = { Text("自定义 Webhook 更新 URL") },
                        placeholder = { Text("https://ddns.example.com/update?domain={domain}&ip={ip}") },
                        supportingText = {
                            Text("支持变量占位符: {domain}、{ip}、{ipv4}、{ipv6}、{token}")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = ddnsIntervalText,
                    onValueChange = {
                        ddnsIntervalText = it.filter { ch -> ch.isDigit() }
                        ddnsDirty = true
                    },
                    label = { Text("后台定时检查周期（分钟，网络切换时会自动立即同步）") },
                    placeholder = { Text("5") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        val validated = buildCurrentDdnsConfigOrNull() ?: return@Button
                        ddnsDirty = false
                        onSaveDdns(validated)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("保存并应用 DDNS 配置", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        // ==========================================
        // Section 2: Cloudflare Tunnel (cloudflared)
        // ==========================================
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = null,
                            tint = Color(0xFFF97316),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Cloudflare Tunnel 公网发布 (cloudflared)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "免公网 IP / 免买 VPS，通过 443 TLS 边缘节点转发",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = cfEnabled,
                        onCheckedChange = {
                            cfEnabled = it
                            cfDirty = true
                        }
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = "原理说明：Cloudflare 免费边缘网络支持 443 端口 HTTPS / WebSocket 流量代理。开启后 DroidExit 会自动在本地环回开启专属 VLESS + WebSocket 入站（不影响主 VLESS 入站的 Reality/TCP 配置），并在概览页自动生成 443 TLS 分享链接与二维码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }

                // Live CF Public URL & Status bar
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    ),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "隧道公网域名",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                CfInlineBadge(cfState = status.cfState)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val liveUrl = status.cfPublicUrl
                            Text(
                                text = when {
                                    !liveUrl.isNullOrBlank() -> liveUrl
                                    status.cfState == CfState.STARTING -> "正在连接边缘网络并分配域名…"
                                    status.cfState == CfState.RECONNECTING -> "隧道断线重连中…"
                                    status.cfState == CfState.ERROR -> "隧道连接失败，请查看日志"
                                    else -> "未连接（保存并启动服务后在此显示公网域名）"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (!liveUrl.isNullOrBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!status.cfPublicUrl.isNullOrBlank()) {
                            val hostToCopy = status.cfPublicUrl
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Cloudflare Host", hostToCopy))
                                    onShowMessage("已复制公网域名: $hostToCopy")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "复制公网域名"
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Mode selector
                Text(
                    text = "运行模式",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CfModeRow(
                            title = "免账号临时域名 TryCloudflare",
                            subtitle = "零配置即开即用，每次启动自动分配随机 *.trycloudflare.com 域名",
                            selected = cfMode == CfTunnelMode.QUICK_TUNNEL,
                            onClick = {
                                cfModeName = CfTunnelMode.QUICK_TUNNEL.name
                                cfDirty = true
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        CfModeRow(
                            title = "固定域名 Token 模式",
                            subtitle = "使用 Cloudflare Zero Trust 控制台创建的 Tunnel Token 绑定固定自有域名",
                            selected = cfMode == CfTunnelMode.NAMED_TOKEN,
                            onClick = {
                                cfModeName = CfTunnelMode.NAMED_TOKEN.name
                                cfDirty = true
                            }
                        )
                    }
                }

                AnimatedVisibility(visible = cfMode == CfTunnelMode.NAMED_TOKEN) {
                    val displayPort = cfLocalLoopbackPortText.ifBlank { "18443" }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = cfTunnelToken,
                            onValueChange = {
                                cfTunnelToken = it.trim()
                                cfDirty = true
                            },
                            label = { Text("Cloudflare Tunnel Token") },
                            placeholder = { Text("eyJhIjoi...") },
                            visualTransformation = if (showCfToken) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showCfToken = !showCfToken }) {
                                    Icon(
                                        imageVector = if (showCfToken) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = "切换 Token 可见"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = cfPublicHostname,
                            onValueChange = {
                                cfPublicHostname = it.trim()
                                cfDirty = true
                            },
                            label = { Text("绑定的固定域名 (Public Hostname)") },
                            placeholder = { Text("例如: exit.example.com") },
                            supportingText = {
                                Text("Zero Trust 后台 Public Hostname 的 Service URL 请填 http://127.0.0.1:$displayPort")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val displayPort = cfLocalLoopbackPortText.ifBlank { "18443" }
                    OutlinedTextField(
                        value = cfLocalLoopbackPortText,
                        onValueChange = {
                            cfLocalLoopbackPortText = it.filter { ch -> ch.isDigit() }
                            cfDirty = true
                        },
                        label = { Text("本地环回端口") },
                        placeholder = { Text("18443") },
                        supportingText = {
                            Text("Zero Trust 填 http://127.0.0.1:$displayPort")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = cfWsPath,
                        onValueChange = {
                            cfWsPath = it.trim()
                            cfDirty = true
                        },
                        label = { Text("WebSocket 路径") },
                        placeholder = { Text("/cf-exit") },
                        supportingText = {
                            Text("客户端 WS Path 自动同步")
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "边缘连接传输协议",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val protocolOptions = listOf(
                        CfTransportProtocol.AUTO to "AUTO (默认·海外/SG 低延迟 QUIC 优先)",
                        CfTransportProtocol.QUIC to "QUIC",
                        CfTransportProtocol.HTTP2 to "HTTP2 (可选·UDP 受限网络)"
                    )
                    protocolOptions.forEach { (proto, label) ->
                        val selected = cfProtocol == proto
                        FilterChip(
                            selected = selected,
                            onClick = {
                                cfProtocolName = proto.name
                                cfDirty = true
                            },
                            label = { Text(label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }

                Button(
                    onClick = {
                        val loopbackPort = cfLocalLoopbackPortText.toIntOrNull()
                        if (loopbackPort == null || loopbackPort !in 1..65535) {
                            onShowMessage("Cloudflare 本地环回端口必须在 1 ~ 65535 之间")
                            return@Button
                        }

                        val conflictWithInbound =
                            (config.vless.enabled && loopbackPort == config.vless.port) ||
                                (config.socks.enabled && loopbackPort == config.socks.port) ||
                                (config.http.enabled && loopbackPort == config.http.port)
                        if (conflictWithInbound) {
                            onShowMessage("本地环回端口 ($loopbackPort) 不能与已启用的主入站监听端口相同")
                            return@Button
                        }

                        if (cfEnabled && cfMode == CfTunnelMode.NAMED_TOKEN && cfTunnelToken.isBlank()) {
                            onShowMessage("固定域名 Token 模式下请填写 Cloudflare Tunnel Token")
                            return@Button
                        }

                        val normalizedWsPath = cfWsPath.trim().let { raw ->
                            when {
                                raw.isEmpty() -> "/cf-exit"
                                raw.startsWith("/") -> raw
                                else -> "/$raw"
                            }
                        }

                        cfDirty = false
                        onSaveCloudflare(
                            CloudflareConfig(
                                enabled = cfEnabled,
                                mode = cfMode,
                                tunnelToken = cfTunnelToken.trim(),
                                publicHostname = cfPublicHostname.trim(),
                                wsPath = normalizedWsPath,
                                localLoopbackPort = loopbackPort,
                                protocol = cfProtocol
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("保存并应用 Cloudflare 隧道", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        // ==========================================
        // Section 3: Built-in frpc Reverse Tunnel
        // ==========================================
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "内置 frpc 反向穿透 (自建 frps)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "适合自有公网 VPS，支持全端口 TCP / Reality / SOCKS5 映射",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = frpEnabled,
                        onCheckedChange = {
                            frpEnabled = it
                            frpDirty = true
                        }
                    )
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = serverAddr,
                    onValueChange = {
                        serverAddr = it.trim()
                        frpDirty = true
                    },
                    label = { Text("frps 服务器地址 (serverAddr)") },
                    placeholder = { Text("例如: frp.example.com 或 203.0.113.10") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = serverPortText,
                        onValueChange = {
                            serverPortText = it.filter { ch -> ch.isDigit() }
                            frpDirty = true
                        },
                        label = { Text("frps 端口") },
                        placeholder = { Text("7000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = dnsServer,
                        onValueChange = {
                            dnsServer = it.trim()
                            frpDirty = true
                        },
                        label = { Text("DNS 解析服务器") },
                        placeholder = { Text("1.1.1.1") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = authToken,
                    onValueChange = {
                        authToken = it
                        frpDirty = true
                    },
                    label = { Text("认证密钥 (auth.token)") },
                    visualTransformation = if (showAuthToken) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showAuthToken = !showAuthToken }) {
                            Icon(
                                imageVector = if (showAuthToken) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = "切换 Token 可见"
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "启用 TLS 传输加密 (transport.tls.enable)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "保护 frpc 与 frps 之间的控制与数据通道",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = tlsEnable,
                        onCheckedChange = {
                            tlsEnable = it
                            frpDirty = true
                        }
                    )
                }

                AnimatedVisibility(visible = !useCustomToml) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalDivider()
                        Text(
                            text = "协议端口穿透映射",
                            style = MaterialTheme.typography.titleMedium
                        )

                        PortMappingItem(
                            title = "映射 VLESS 入站",
                            subtitle = "本机端口 127.0.0.1:${config.vless.port}" +
                                if (!config.vless.enabled) "（当前入站未启用）" else "",
                            checked = exposeVless,
                            onCheckedChange = {
                                exposeVless = it
                                frpDirty = true
                            },
                            remotePortText = remoteVlessPortText,
                            onRemotePortChange = {
                                remoteVlessPortText = it
                                frpDirty = true
                            },
                            placeholderPort = "20443"
                        )

                        HorizontalDivider()

                        PortMappingItem(
                            title = "映射 SOCKS5 入站",
                            subtitle = "本机端口 127.0.0.1:${config.socks.port}" +
                                if (!config.socks.enabled) "（当前入站未启用）" else "（TCP + UDP）",
                            checked = exposeSocks,
                            onCheckedChange = {
                                exposeSocks = it
                                frpDirty = true
                            },
                            remotePortText = remoteSocksPortText,
                            onRemotePortChange = {
                                remoteSocksPortText = it
                                frpDirty = true
                            },
                            placeholderPort = "21080"
                        )

                        HorizontalDivider()

                        PortMappingItem(
                            title = "映射 HTTP 代理入站",
                            subtitle = "本机端口 127.0.0.1:${config.http.port}" +
                                if (!config.http.enabled) "（当前入站未启用）" else "",
                            checked = exposeHttp,
                            onCheckedChange = {
                                exposeHttp = it
                                frpDirty = true
                            },
                            remotePortText = remoteHttpPortText,
                            onRemotePortChange = {
                                remoteHttpPortText = it
                                frpDirty = true
                            },
                            placeholderPort = "28080"
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "自定义 frpc.toml",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "高级模式：开启后将直接使用下方完整 TOML 内容运行 frpc",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = useCustomToml,
                        onCheckedChange = {
                            useCustomToml = it
                            frpDirty = true
                        }
                    )
                }

                AnimatedVisibility(visible = useCustomToml) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(
                            onClick = {
                                val sPort = serverPortText.toIntOrNull() ?: 7000
                                val rVless = remoteVlessPortText.toIntOrNull() ?: 20443
                                customToml = buildSampleFrpcToml(
                                    serverAddr = serverAddr.ifBlank { "203.0.113.10" },
                                    serverPort = sPort,
                                    dnsServer = dnsServer.ifBlank { "1.1.1.1" },
                                    authToken = authToken,
                                    tlsEnable = tlsEnable,
                                    localVlessPort = config.vless.port,
                                    remoteVlessPort = rVless
                                )
                                frpDirty = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("填入 frp v0.61+ TOML 示例模板")
                        }

                        OutlinedTextField(
                            value = customToml,
                            onValueChange = {
                                customToml = it
                                frpDirty = true
                            },
                            label = { Text("自定义 frpc.toml 内容") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            minLines = 9,
                            maxLines = 18,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Button(
                    onClick = {
                        val serverPort = serverPortText.toIntOrNull() ?: 7000
                        val remoteVlessPort = remoteVlessPortText.toIntOrNull() ?: 20443
                        val remoteSocksPort = remoteSocksPortText.toIntOrNull() ?: 21080
                        val remoteHttpPort = remoteHttpPortText.toIntOrNull() ?: 28080

                        if (serverPort !in 1..65535 ||
                            remoteVlessPort !in 1..65535 ||
                            remoteSocksPort !in 1..65535 ||
                            remoteHttpPort !in 1..65535
                        ) {
                            onShowMessage("端口号必须在 1 ~ 65535 之间")
                            return@Button
                        }

                        if (frpEnabled) {
                            if (useCustomToml && customToml.isBlank()) {
                                onShowMessage("启用自定义 frpc.toml 模式时，配置内容不能为空")
                                return@Button
                            }
                            if (!useCustomToml && serverAddr.isBlank()) {
                                onShowMessage("启用 frpc 穿透时，请填写 frps 服务器地址")
                                return@Button
                            }
                        }

                        frpDirty = false
                        onSaveFrpc(
                            FrpcConfig(
                                enabled = frpEnabled,
                                serverAddr = serverAddr.trim(),
                                serverPort = serverPort,
                                authToken = authToken,
                                tlsEnable = tlsEnable,
                                dnsServer = dnsServer.trim().ifEmpty { "1.1.1.1" },
                                exposeVless = exposeVless,
                                remoteVlessPort = remoteVlessPort,
                                exposeSocks = exposeSocks,
                                remoteSocksPort = remoteSocksPort,
                                exposeHttp = exposeHttp,
                                remoteHttpPort = remoteHttpPort,
                                useCustomToml = useCustomToml,
                                customToml = customToml
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("保存并应用 frpc 配置", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun DdnsInlineBadge(ddnsState: DdnsState) {
    val (text, bg, fg) = when (ddnsState) {
        DdnsState.DISABLED -> Triple(
            "未启用",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        DdnsState.UPDATING -> Triple(
            "同步中",
            Color(0xFFFEF3C7),
            Color(0xFF92400E)
        )
        DdnsState.SYNCED -> Triple(
            "已同步",
            Color(0xFFD1FAE5),
            Color(0xFF065F46)
        )
        DdnsState.ERROR -> Triple(
            "异常",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        contentColor = fg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun CfModeRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CfInlineBadge(cfState: CfState) {
    val (text, bg, fg) = when (cfState) {
        CfState.DISABLED -> Triple(
            "未启用",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        CfState.STARTING -> Triple(
            "启动中",
            Color(0xFFFEF3C7),
            Color(0xFF92400E)
        )
        CfState.CONNECTED -> Triple(
            "已连接",
            Color(0xFFD1FAE5),
            Color(0xFF065F46)
        )
        CfState.RECONNECTING -> Triple(
            "重连中",
            Color(0xFFFFEDD5),
            Color(0xFF9A3412)
        )
        CfState.ERROR -> Triple(
            "异常",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        contentColor = fg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun PortMappingItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    remotePortText: String,
    onRemotePortChange: (String) -> Unit,
    placeholderPort: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }

        AnimatedVisibility(visible = checked) {
            OutlinedTextField(
                value = remotePortText,
                onValueChange = { onRemotePortChange(it.filter { ch -> ch.isDigit() }) },
                label = { Text("远端公网端口 (remotePort)") },
                placeholder = { Text(placeholderPort) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun buildSampleFrpcToml(
    serverAddr: String,
    serverPort: Int,
    dnsServer: String,
    authToken: String,
    tlsEnable: Boolean,
    localVlessPort: Int,
    remoteVlessPort: Int
): String = buildString {
    appendLine("serverAddr = \"$serverAddr\"")
    appendLine("serverPort = $serverPort")
    appendLine("dnsServer = \"$dnsServer\"")
    appendLine()
    if (authToken.isNotBlank()) {
        appendLine("auth.method = \"token\"")
        appendLine("auth.token = \"$authToken\"")
        appendLine()
    }
    appendLine("transport.tls.enable = $tlsEnable")
    appendLine()
    appendLine("[[proxies]]")
    appendLine("name = \"droidexit-vless\"")
    appendLine("type = \"tcp\"")
    appendLine("localIP = \"127.0.0.1\"")
    appendLine("localPort = $localVlessPort")
    appendLine("remotePort = $remoteVlessPort")
}
