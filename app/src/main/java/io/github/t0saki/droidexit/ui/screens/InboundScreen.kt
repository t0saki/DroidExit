package io.github.t0saki.droidexit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.HttpInboundConfig
import io.github.t0saki.droidexit.core.model.SocksInboundConfig
import io.github.t0saki.droidexit.core.model.VlessInboundConfig

@Composable
fun InboundScreen(
    config: AppConfig,
    isGeneratingKeypair: Boolean,
    onGenerateRandomUuid: () -> String,
    onGenerateRealityKeypair: ((privateKey: String, publicKey: String) -> Unit) -> Unit,
    onSaveInbound: (
        bindAddress: String,
        nodeRemark: String,
        vless: VlessInboundConfig,
        socks: SocksInboundConfig,
        http: HttpInboundConfig
    ) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var dirty by rememberSaveable { mutableStateOf(false) }

    var bindAddress by rememberSaveable { mutableStateOf(config.bindAddress) }
    var nodeRemark by rememberSaveable { mutableStateOf(config.nodeRemark) }

    // VLESS fields
    var vlessEnabled by rememberSaveable { mutableStateOf(config.vless.enabled) }
    var vlessPortText by rememberSaveable { mutableStateOf(config.vless.port.toString()) }
    var vlessUuid by rememberSaveable { mutableStateOf(config.vless.uuid) }
    var vlessWsEnabled by rememberSaveable { mutableStateOf(config.vless.wsEnabled) }
    var vlessWsPath by rememberSaveable { mutableStateOf(config.vless.wsPath) }
    var vlessRealityEnabled by rememberSaveable { mutableStateOf(config.vless.realityEnabled) }
    var vlessRealitySni by rememberSaveable { mutableStateOf(config.vless.realityServerName) }
    var vlessRealityPrivateKey by rememberSaveable { mutableStateOf(config.vless.realityPrivateKey) }
    var vlessRealityPublicKey by rememberSaveable { mutableStateOf(config.vless.realityPublicKey) }
    var vlessRealityShortId by rememberSaveable { mutableStateOf(config.vless.realityShortId) }

    // SOCKS5 fields
    var socksEnabled by rememberSaveable { mutableStateOf(config.socks.enabled) }
    var socksPortText by rememberSaveable { mutableStateOf(config.socks.port.toString()) }
    var socksEnableUdp by rememberSaveable { mutableStateOf(config.socks.enableUdp) }
    var socksUsername by rememberSaveable { mutableStateOf(config.socks.username) }
    var socksPassword by rememberSaveable { mutableStateOf(config.socks.password) }
    var showSocksPassword by remember { mutableStateOf(false) }

    // HTTP fields
    var httpEnabled by rememberSaveable { mutableStateOf(config.http.enabled) }
    var httpPortText by rememberSaveable { mutableStateOf(config.http.port.toString()) }
    var httpUsername by rememberSaveable { mutableStateOf(config.http.username) }
    var httpPassword by rememberSaveable { mutableStateOf(config.http.password) }
    var showHttpPassword by remember { mutableStateOf(false) }

    LaunchedEffect(config) {
        if (!dirty) {
            bindAddress = config.bindAddress
            nodeRemark = config.nodeRemark
            vlessEnabled = config.vless.enabled
            vlessPortText = config.vless.port.toString()
            vlessUuid = config.vless.uuid
            vlessWsEnabled = config.vless.wsEnabled
            vlessWsPath = config.vless.wsPath
            vlessRealityEnabled = config.vless.realityEnabled
            vlessRealitySni = config.vless.realityServerName
            vlessRealityPrivateKey = config.vless.realityPrivateKey
            vlessRealityPublicKey = config.vless.realityPublicKey
            vlessRealityShortId = config.vless.realityShortId
            socksEnabled = config.socks.enabled
            socksPortText = config.socks.port.toString()
            socksEnableUdp = config.socks.enableUdp
            socksUsername = config.socks.username
            socksPassword = config.socks.password
            httpEnabled = config.http.enabled
            httpPortText = config.http.port.toString()
            httpUsername = config.http.username
            httpPassword = config.http.password
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Basic listening settings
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
                Text(
                    text = "监听与节点标识",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedTextField(
                    value = bindAddress,
                    onValueChange = {
                        bindAddress = it
                        dirty = true
                    },
                    label = { Text("监听地址 (Bind Address)") },
                    placeholder = { Text("::") },
                    supportingText = {
                        Text("默认 :: 同时监听 IPv6 与 IPv4 双栈（推荐 5G 公网 IPv6 直连）；仅监听 IPv4 可填 0.0.0.0")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nodeRemark,
                    onValueChange = {
                        nodeRemark = it
                        dirty = true
                    },
                    label = { Text("节点备注名称") },
                    placeholder = { Text("DroidExit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // VLESS Card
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VLESS 入站",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "支持 TCP / WebSocket / XTLS-Reality 加密传输",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = vlessEnabled,
                        onCheckedChange = {
                            vlessEnabled = it
                            dirty = true
                        }
                    )
                }

                AnimatedVisibility(visible = vlessEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = vlessPortText,
                            onValueChange = {
                                vlessPortText = it.filter { ch -> ch.isDigit() }
                                dirty = true
                            },
                            label = { Text("监听端口") },
                            placeholder = { Text("10443") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = vlessUuid,
                            onValueChange = {
                                vlessUuid = it.trim()
                                dirty = true
                            },
                            label = { Text("用户 UUID") },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        vlessUuid = onGenerateRandomUuid()
                                        dirty = true
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "一键随机生成 UUID"
                                    )
                                }
                            },
                            supportingText = { Text("点击右侧刷新按钮可一键生成随机 UUID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "WebSocket 传输",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "适用于 CDN 或通用 WS 转发环境（与 Reality 互斥）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = vlessWsEnabled,
                                onCheckedChange = { checked ->
                                    vlessWsEnabled = checked
                                    if (checked) {
                                        vlessRealityEnabled = false
                                    }
                                    dirty = true
                                }
                            )
                        }

                        AnimatedVisibility(visible = vlessWsEnabled) {
                            OutlinedTextField(
                                value = vlessWsPath,
                                onValueChange = {
                                    vlessWsPath = it
                                    dirty = true
                                },
                                label = { Text("WebSocket 路径 (Path)") },
                                placeholder = { Text("/exit") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Reality 强伪装安全传输",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "公网 frps 穿透暴露时强烈推荐开启（XTLS Vision）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = vlessRealityEnabled,
                                onCheckedChange = { checked ->
                                    vlessRealityEnabled = checked
                                    if (checked) {
                                        vlessWsEnabled = false
                                    }
                                    dirty = true
                                }
                            )
                        }

                        AnimatedVisibility(visible = vlessRealityEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = vlessRealitySni,
                                    onValueChange = {
                                        vlessRealitySni = it.trim()
                                        dirty = true
                                    },
                                    label = { Text("伪装域名 (SNI / Handshake Server)") },
                                    placeholder = { Text("www.microsoft.com") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                FilledTonalButton(
                                    onClick = {
                                        onGenerateRealityKeypair { privKey, pubKey ->
                                            vlessRealityPrivateKey = privKey
                                            vlessRealityPublicKey = pubKey
                                            dirty = true
                                        }
                                    },
                                    enabled = !isGeneratingKeypair,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isGeneratingKeypair) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.VpnKey,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isGeneratingKeypair) "正在调用核心生成…" else "使用核心生成密钥对")
                                }

                                OutlinedTextField(
                                    value = vlessRealityPrivateKey,
                                    onValueChange = {
                                        vlessRealityPrivateKey = it.trim()
                                        dirty = true
                                    },
                                    label = { Text("Reality Private Key (服务端私钥)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                OutlinedTextField(
                                    value = vlessRealityPublicKey,
                                    onValueChange = {
                                        vlessRealityPublicKey = it.trim()
                                        dirty = true
                                    },
                                    label = { Text("Reality Public Key (客户端分享公钥 pbk)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                OutlinedTextField(
                                    value = vlessRealityShortId,
                                    onValueChange = {
                                        vlessRealityShortId = it.trim()
                                        dirty = true
                                    },
                                    label = { Text("ShortId (十六进制，1-16 位)") },
                                    placeholder = { Text("0123456789abcdef") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        // SOCKS5 Card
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "SOCKS5 入站",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "标准 SOCKS5 代理，适合局域网 / EasyTier / Tailscale 低开销直连",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = socksEnabled,
                        onCheckedChange = {
                            socksEnabled = it
                            dirty = true
                        }
                    )
                }

                AnimatedVisibility(visible = socksEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = socksPortText,
                            onValueChange = {
                                socksPortText = it.filter { ch -> ch.isDigit() }
                                dirty = true
                            },
                            label = { Text("监听端口") },
                            placeholder = { Text("1080") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
                                    text = "启用 UDP 转发 (UDP Relay)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "支持 QUIC / 游戏 / DNS over UDP 流量转发",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = socksEnableUdp,
                                onCheckedChange = {
                                    socksEnableUdp = it
                                    dirty = true
                                }
                            )
                        }

                        OutlinedTextField(
                            value = socksUsername,
                            onValueChange = {
                                socksUsername = it
                                dirty = true
                            },
                            label = { Text("认证用户名（留空则免密）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = socksPassword,
                            onValueChange = {
                                socksPassword = it
                                dirty = true
                            },
                            label = { Text("认证密码（可选）") },
                            visualTransformation = if (showSocksPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showSocksPassword = !showSocksPassword }) {
                                    Icon(
                                        imageVector = if (showSocksPassword) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = "切换密码可见"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // HTTP Card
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HTTP 代理入站",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "兼容系统 Wi-Fi 代理、浏览器与命令行 HTTP_PROXY",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = httpEnabled,
                        onCheckedChange = {
                            httpEnabled = it
                            dirty = true
                        }
                    )
                }

                AnimatedVisibility(visible = httpEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = httpPortText,
                            onValueChange = {
                                httpPortText = it.filter { ch -> ch.isDigit() }
                                dirty = true
                            },
                            label = { Text("监听端口") },
                            placeholder = { Text("8080") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = httpUsername,
                            onValueChange = {
                                httpUsername = it
                                dirty = true
                            },
                            label = { Text("认证用户名（留空则免密）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = httpPassword,
                            onValueChange = {
                                httpPassword = it
                                dirty = true
                            },
                            label = { Text("认证密码（可选）") },
                            visualTransformation = if (showHttpPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showHttpPassword = !showHttpPassword }) {
                                    Icon(
                                        imageVector = if (showHttpPassword) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = "切换密码可见"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                val vlessPort = vlessPortText.toIntOrNull()
                val socksPort = socksPortText.toIntOrNull()
                val httpPort = httpPortText.toIntOrNull()

                if (vlessPort == null || vlessPort !in 1..65535) {
                    onShowMessage("VLESS 端口必须在 1 ~ 65535 之间")
                    return@Button
                }
                if (socksPort == null || socksPort !in 1..65535) {
                    onShowMessage("SOCKS5 端口必须在 1 ~ 65535 之间")
                    return@Button
                }
                if (httpPort == null || httpPort !in 1..65535) {
                    onShowMessage("HTTP 代理端口必须在 1 ~ 65535 之间")
                    return@Button
                }
                if (!vlessEnabled && !socksEnabled && !httpEnabled && !config.cloudflare.enabled) {
                    onShowMessage("请至少启用一个入站协议（或在穿透页开启 Cloudflare Tunnel）")
                    return@Button
                }

                val activePorts = mutableSetOf<Int>()
                if (vlessEnabled && !activePorts.add(vlessPort)) {
                    onShowMessage("启用的入站监听端口不能重复")
                    return@Button
                }
                if (socksEnabled && !activePorts.add(socksPort)) {
                    onShowMessage("启用的入站监听端口不能重复 ($socksPort)")
                    return@Button
                }
                if (httpEnabled && !activePorts.add(httpPort)) {
                    onShowMessage("启用的入站监听端口不能重复 ($httpPort)")
                    return@Button
                }

                if (vlessEnabled && vlessUuid.isBlank()) {
                    onShowMessage("启用 VLESS 时 UUID 不能为空")
                    return@Button
                }
                if (vlessEnabled && vlessRealityEnabled && vlessRealityPrivateKey.isBlank()) {
                    onShowMessage("启用 Reality 时请填写私钥或点击“使用核心生成密钥对”")
                    return@Button
                }

                dirty = false
                onSaveInbound(
                    bindAddress,
                    nodeRemark,
                    VlessInboundConfig(
                        enabled = vlessEnabled,
                        port = vlessPort,
                        uuid = vlessUuid.trim(),
                        wsEnabled = vlessWsEnabled && !vlessRealityEnabled,
                        wsPath = vlessWsPath.trim().ifEmpty { "/exit" },
                        realityEnabled = vlessRealityEnabled,
                        realityServerName = vlessRealitySni.trim().ifEmpty { "www.microsoft.com" },
                        realityPrivateKey = vlessRealityPrivateKey.trim(),
                        realityPublicKey = vlessRealityPublicKey.trim(),
                        realityShortId = vlessRealityShortId.trim()
                    ),
                    SocksInboundConfig(
                        enabled = socksEnabled,
                        port = socksPort,
                        username = socksUsername.trim(),
                        password = socksPassword,
                        enableUdp = socksEnableUdp
                    ),
                    HttpInboundConfig(
                        enabled = httpEnabled,
                        port = httpPort,
                        username = httpUsername.trim(),
                        password = httpPassword
                    )
                )
            },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Save,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("保存并应用入站配置", style = MaterialTheme.typography.titleMedium)
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
