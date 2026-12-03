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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.FrpcConfig

@Composable
fun FrpScreen(
    config: AppConfig,
    onSaveFrpc: (FrpcConfig) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val frp = config.frpc
    var dirty by rememberSaveable { mutableStateOf(false) }

    var enabled by rememberSaveable { mutableStateOf(frp.enabled) }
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
        if (!dirty) {
            enabled = frp.enabled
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

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Info banner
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
                    text = "内置 frpc 可直接发布到公网 frps；若使用外置 EasyTier / Tailscale / 局域网直连，保持关闭即可直接通过本机虚拟网卡 IP 访问。",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Master switch & server connection card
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
                            text = "启用内置 frpc 反向穿透",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "将本机代理端口自动映射至远端 frps 公网服务器",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = {
                            enabled = it
                            dirty = true
                        }
                    )
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = serverAddr,
                    onValueChange = {
                        serverAddr = it.trim()
                        dirty = true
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
                            dirty = true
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
                            dirty = true
                        },
                        label = { Text("DNS 解析服务器") },
                        placeholder = { Text("223.5.5.5") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = authToken,
                    onValueChange = {
                        authToken = it
                        dirty = true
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
                            dirty = true
                        }
                    )
                }
            }
        }

        // Port mappings card
        AnimatedVisibility(visible = !useCustomToml) {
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
                        text = "协议端口穿透映射",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "勾选需要暴露到远端 frps 的入站协议及对应远端端口",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    PortMappingItem(
                        title = "映射 VLESS 入站",
                        subtitle = "本机端口 127.0.0.1:${config.vless.port}" +
                            if (!config.vless.enabled) "（当前入站未启用）" else "",
                        checked = exposeVless,
                        onCheckedChange = {
                            exposeVless = it
                            dirty = true
                        },
                        remotePortText = remoteVlessPortText,
                        onRemotePortChange = {
                            remoteVlessPortText = it
                            dirty = true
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
                            dirty = true
                        },
                        remotePortText = remoteSocksPortText,
                        onRemotePortChange = {
                            remoteSocksPortText = it
                            dirty = true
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
                            dirty = true
                        },
                        remotePortText = remoteHttpPortText,
                        onRemotePortChange = {
                            remoteHttpPortText = it
                            dirty = true
                        },
                        placeholderPort = "28080"
                    )
                }
            }
        }

        // Custom TOML override card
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
                            dirty = true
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
                                    dnsServer = dnsServer.ifBlank { "223.5.5.5" },
                                    authToken = authToken,
                                    tlsEnable = tlsEnable,
                                    localVlessPort = config.vless.port,
                                    remoteVlessPort = rVless
                                )
                                dirty = true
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
                                dirty = true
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

                if (enabled) {
                    if (useCustomToml && customToml.isBlank()) {
                        onShowMessage("启用自定义 frpc.toml 模式时，配置内容不能为空")
                        return@Button
                    }
                    if (!useCustomToml && serverAddr.isBlank()) {
                        onShowMessage("启用 frpc 穿透时，请填写 frps 服务器地址")
                        return@Button
                    }
                }

                dirty = false
                onSaveFrpc(
                    FrpcConfig(
                        enabled = enabled,
                        serverAddr = serverAddr.trim(),
                        serverPort = serverPort,
                        authToken = authToken,
                        tlsEnable = tlsEnable,
                        dnsServer = dnsServer.trim().ifEmpty { "223.5.5.5" },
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
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Save,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("保存并应用穿透配置", style = MaterialTheme.typography.titleMedium)
        }

        Spacer(modifier = Modifier.height(8.dp))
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
