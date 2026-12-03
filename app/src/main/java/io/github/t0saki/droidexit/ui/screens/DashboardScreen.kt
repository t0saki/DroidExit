package io.github.t0saki.droidexit.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CfState
import io.github.t0saki.droidexit.core.model.DdnsState
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.core.model.ExitNetworkMode
import io.github.t0saki.droidexit.core.model.FrpState
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import io.github.t0saki.droidexit.core.model.RuntimeStatus
import io.github.t0saki.droidexit.core.share.ShareBundle
import java.util.Locale
import kotlinx.coroutines.delay

private data class QrDialogPayload(
    val title: String,
    val protocolLabel: String,
    val content: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    config: AppConfig,
    status: RuntimeStatus,
    shareBundles: List<ShareBundle>,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onRestartService: () -> Unit,
    onSelectExitMode: (ExitNetworkMode) -> Unit,
    onRefreshInterfaces: () -> Unit,
    onGenerateQrBitmap: suspend (String, Int) -> Bitmap?,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status.state, status.startedAtMs) {
        if (status.state == EngineState.RUNNING && status.startedAtMs != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }

    var activeQrPayload by remember { mutableStateOf<QrDialogPayload?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroStatusCard(
            config = config,
            status = status,
            nowMs = nowMs,
            onStartService = onStartService,
            onStopService = onStopService,
            onRestartService = onRestartService,
            onCopyCfUrl = { url ->
                copyText(context, "Cloudflare Tunnel Host", url)
                onShowMessage("已复制 Cloudflare 域名: $url")
            }
        )

        ExitNetworkSelectorCard(
            selectedMode = config.exitNetworkMode,
            onSelectMode = onSelectExitMode
        )

        LocalInterfacesCard(
            interfaces = status.localInterfaces,
            onRefresh = onRefreshInterfaces,
            onCopyIp = { ip ->
                copyText(context, "DroidExit IP", ip)
                onShowMessage("已复制本机地址: $ip")
            }
        )

        ShareBundlesSection(
            shareBundles = shareBundles,
            onCopy = { label, text ->
                copyText(context, label, text)
                onShowMessage("已复制 $label")
            },
            onOpenQr = { bundleTitle, protocolLabel, content ->
                activeQrPayload = QrDialogPayload(
                    title = bundleTitle,
                    protocolLabel = protocolLabel,
                    content = content
                )
            }
        )

        Spacer(modifier = Modifier.height(8.dp))
    }

    val payload = activeQrPayload
    if (payload != null) {
        QrShareDialog(
            payload = payload,
            onGenerateQrBitmap = onGenerateQrBitmap,
            onCopy = {
                copyText(context, payload.protocolLabel, payload.content)
                onShowMessage("已复制 ${payload.protocolLabel} 链接")
            },
            onDismiss = { activeQrPayload = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroStatusCard(
    config: AppConfig,
    status: RuntimeStatus,
    nowMs: Long,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onRestartService: () -> Unit,
    onCopyCfUrl: (String) -> Unit
) {
    val isRunning = status.state == EngineState.RUNNING
    val isStarting = status.state == EngineState.STARTING
    val isError = status.state == EngineState.ERROR

    val containerColor = when (status.state) {
        EngineState.RUNNING -> MaterialTheme.colorScheme.primaryContainer
        EngineState.STARTING -> MaterialTheme.colorScheme.secondaryContainer
        EngineState.ERROR -> MaterialTheme.colorScheme.errorContainer
        EngineState.STOPPED -> MaterialTheme.colorScheme.surfaceVariant
    }

    val contentColor = when (status.state) {
        EngineState.RUNNING -> MaterialTheme.colorScheme.onPrimaryContainer
        EngineState.STARTING -> MaterialTheme.colorScheme.onSecondaryContainer
        EngineState.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        EngineState.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val stateTitle = when (status.state) {
        EngineState.RUNNING -> "出口节点运行中"
        EngineState.STARTING -> "正在启动核心服务…"
        EngineState.ERROR -> "核心运行异常"
        EngineState.STOPPED -> "出口节点已停止"
    }

    val indicatorColor = when (status.state) {
        EngineState.RUNNING -> Color(0xFF10B981)
        EngineState.STARTING -> Color(0xFFF59E0B)
        EngineState.ERROR -> MaterialTheme.colorScheme.error
        EngineState.STOPPED -> MaterialTheme.colorScheme.outline
    }

    val uptimeText = if (isRunning && status.startedAtMs != null) {
        formatDuration((nowMs - status.startedAtMs).coerceAtLeast(0L))
    } else {
        "--:--:--"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(indicatorColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stateTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "节点标识: ${config.nodeRemark} · 运行时长 $uptimeText",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DdnsStatusBadge(ddnsState = status.ddnsState)
                CfStatusBadge(cfState = status.cfState)
                FrpStatusBadge(frpState = status.frpState)
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "当前出口网络",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = status.activeExitNetworkLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "出口网卡 IP",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = status.activeExitIp ?: "自动路由 / 待检测",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    val enabledProtocols = buildList {
                        if (config.vless.enabled) add("VLESS :${config.vless.port}")
                        if (config.socks.enabled) add("SOCKS5 :${config.socks.port}")
                        if (config.http.enabled) add("HTTP :${config.http.port}")
                        if (config.cloudflare.enabled) add("CF-WS :${config.cloudflare.localLoopbackPort}")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "启用入站端口",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (enabledProtocols.isEmpty()) "未启用入站" else enabledProtocols.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    if (config.ddns.enabled || !status.ddnsLastIp.isNullOrBlank()) {
                        val ddnsDomain = config.ddns.domain.trim()
                        val ddnsSummary = when {
                            ddnsDomain.isNotEmpty() && !status.ddnsLastIp.isNullOrBlank() ->
                                "$ddnsDomain (${status.ddnsLastIp})"
                            ddnsDomain.isNotEmpty() -> ddnsDomain
                            !status.ddnsLastIp.isNullOrBlank() -> status.ddnsLastIp
                            status.ddnsState == DdnsState.UPDATING -> "正在同步…"
                            else -> "待同步"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (ddnsDomain.isNotEmpty()) {
                                        Modifier.clickable { onCopyCfUrl(ddnsDomain) }
                                    } else {
                                        Modifier
                                    }
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DDNS 直连",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp)
                            ) {
                                Text(
                                    text = ddnsSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ddnsDomain.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "复制 DDNS 域名",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    if (config.cloudflare.enabled || !status.cfPublicUrl.isNullOrBlank()) {
                        val cfHost = status.cfPublicUrl
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (!cfHost.isNullOrBlank()) {
                                        Modifier.clickable { onCopyCfUrl(cfHost) }
                                    } else {
                                        Modifier
                                    }
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cloudflare 域名",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = when {
                                        !cfHost.isNullOrBlank() -> cfHost
                                        status.cfState == CfState.STARTING -> "正在分配域名…"
                                        status.cfState == CfState.RECONNECTING -> "重连中…"
                                        else -> "待连接"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!cfHost.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "复制 Cloudflare 域名",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!status.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = status.errorMessage,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isError) {
                    Button(
                        onClick = onRestartService,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "重试启动",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    OutlinedButton(
                        onClick = onStopService,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("停止服务")
                    }
                } else {
                    Button(
                        onClick = if (isRunning || isStarting) onStopService else onStartService,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        colors = if (isRunning || isStarting) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    ) {
                        if (isStarting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onError
                            )
                        } else {
                            Icon(
                                imageVector = if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRunning || isStarting) "停止节点服务" else "启动出口节点",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    if (isRunning) {
                        FilledTonalIconButton(
                            onClick = onRestartService,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "重启节点服务"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DdnsStatusBadge(ddnsState: DdnsState) {
    val (label, bgColor, fgColor) = when (ddnsState) {
        DdnsState.DISABLED -> Triple(
            "DDNS 未启用",
            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        DdnsState.UPDATING -> Triple(
            "DDNS 同步中",
            Color(0xFFFEF3C7),
            Color(0xFF92400E)
        )
        DdnsState.SYNCED -> Triple(
            "DDNS 已同步",
            Color(0xFFD1FAE5),
            Color(0xFF065F46)
        )
        DdnsState.ERROR -> Triple(
            "DDNS 异常",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        contentColor = fgColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun CfStatusBadge(cfState: CfState) {
    val (label, bgColor, fgColor) = when (cfState) {
        CfState.DISABLED -> Triple(
            "CF 隧道未启用",
            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        CfState.STARTING -> Triple(
            "CF 隧道启动中",
            Color(0xFFFEF3C7),
            Color(0xFF92400E)
        )
        CfState.CONNECTED -> Triple(
            "CF 隧道已连接",
            Color(0xFFD1FAE5),
            Color(0xFF065F46)
        )
        CfState.RECONNECTING -> Triple(
            "CF 隧道重连中",
            Color(0xFFFFEDD5),
            Color(0xFF9A3412)
        )
        CfState.ERROR -> Triple(
            "CF 隧道异常",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        contentColor = fgColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun FrpStatusBadge(frpState: FrpState) {
    val (label, bgColor, fgColor) = when (frpState) {
        FrpState.DISABLED -> Triple(
            "FRP 未启用",
            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        FrpState.CONNECTING -> Triple(
            "FRP 连接中",
            Color(0xFFFEF3C7),
            Color(0xFF92400E)
        )
        FrpState.CONNECTED -> Triple(
            "FRP 已连接",
            Color(0xFFD1FAE5),
            Color(0xFF065F46)
        )
        FrpState.RECONNECTING -> Triple(
            "FRP 重连中",
            Color(0xFFFFEDD5),
            Color(0xFF9A3412)
        )
        FrpState.ERROR -> Triple(
            "FRP 异常",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        contentColor = fgColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private data class ExitModeOption(
    val mode: ExitNetworkMode,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

@Composable
private fun ExitNetworkSelectorCard(
    selectedMode: ExitNetworkMode,
    onSelectMode: (ExitNetworkMode) -> Unit
) {
    val options = remember {
        listOf(
            ExitModeOption(
                mode = ExitNetworkMode.FOLLOW_SYSTEM,
                title = "跟随系统默认",
                subtitle = "由 Android 系统当前主用网络自动路由出站流量",
                icon = Icons.Default.SwapVert
            ),
            ExitModeOption(
                mode = ExitNetworkMode.FORCE_CELLULAR,
                title = "强制走蜂窝数据 (Wi-Fi 共存)",
                subtitle = "入站保留局域网/虚拟网连接，代理出站强制绑定蜂窝网卡",
                icon = Icons.Default.SignalCellularAlt
            ),
            ExitModeOption(
                mode = ExitNetworkMode.FORCE_WIFI,
                title = "强制走 Wi-Fi",
                subtitle = "代理出站流量强制绑定当前连接的无线局域网网卡",
                icon = Icons.Default.Wifi
            )
        )
    }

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
                text = "出口网络选择",
                style = MaterialTheme.typography.titleMedium
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, item ->
                        val selected = selectedMode == item.mode
                        val rowBg = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        } else {
                            Color.Transparent
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .clickable { onSelectMode(item.mode) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = item.subtitle,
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

                        if (index < options.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
                Text(
                    text = "连着局域网 Wi-Fi 供 EasyTier 访问时，可强制代理出口走 4G/5G 流量",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LocalInterfacesCard(
    interfaces: List<NetworkInterfaceInfo>,
    onRefresh: () -> Unit,
    onCopyIp: (String) -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "本机可用访问地址",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "支持显示 5G 公网 IPv6、局域网 IPv4 及外置 EasyTier / Tailscale 虚拟网卡地址",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "刷新网卡列表"
                    )
                }
            }

            if (interfaces.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = "暂未检测到活动 IPv4 / 公网 IPv6 网卡地址，请检查网络连接后点击右上角刷新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    interfaces.forEach { iface ->
                        val isOverlay = iface.kind.contains("VPN") || iface.kind.contains("Overlay")
                        val icon = when {
                            isOverlay -> Icons.Default.Public
                            iface.kind == "Wi-Fi" -> Icons.Default.Wifi
                            iface.kind == "Cellular" -> Icons.Default.SignalCellularAlt
                            else -> Icons.Default.SettingsEthernet
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isOverlay) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isOverlay) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    val isIpv6 = iface.ip.contains(":")
                                    val familyTag = if (isIpv6) "IPv6 公网" else "IPv4"
                                    Text(
                                        text = "${iface.kind} · ${iface.name} · $familyTag",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isIpv6) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Text(
                                        text = iface.ip,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                IconButton(onClick = { onCopyIp(iface.ip) }) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "复制 IP",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareBundlesSection(
    shareBundles: List<ShareBundle>,
    onCopy: (label: String, text: String) -> Unit,
    onOpenQr: (bundleTitle: String, protocolLabel: String, content: String) -> Unit
) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "一键分享节点 / 二维码",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "支持复制 VLESS / SOCKS5 / HTTP 链接，或直接生成客户端扫码导入二维码",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (shareBundles.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = "暂无可分享节点（请至少启用一个入站协议，并确保本机已连接网络或已配置 FRP 服务器地址）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            } else {
                shareBundles.forEach { bundle ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        ),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = bundle.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            bundle.vlessUri?.let { uri ->
                                ShareProtocolRow(
                                    protocolLabel = "VLESS",
                                    uriText = uri,
                                    onCopy = { onCopy("${bundle.host} VLESS 链接", uri) },
                                    onShowQr = { onOpenQr(bundle.title, "VLESS", uri) }
                                )
                            }

                            bundle.socksUri?.let { uri ->
                                ShareProtocolRow(
                                    protocolLabel = "SOCKS5",
                                    uriText = uri,
                                    onCopy = { onCopy("${bundle.host} SOCKS5 链接", uri) },
                                    onShowQr = { onOpenQr(bundle.title, "SOCKS5", uri) }
                                )
                            }

                            bundle.httpProxyText?.let { proxyText ->
                                ShareProtocolRow(
                                    protocolLabel = "HTTP 代理",
                                    uriText = proxyText,
                                    onCopy = { onCopy("${bundle.host} HTTP 代理地址", proxyText) },
                                    onShowQr = { onOpenQr(bundle.title, "HTTP 代理", proxyText) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareProtocolRow(
    protocolLabel: String,
    uriText: String,
    onCopy: () -> Unit,
    onShowQr: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AssistChip(
                    onClick = onShowQr,
                    label = { Text(protocolLabel) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.QrCode,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onCopy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("复制", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = onShowQr,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("二维码", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Text(
                text = uriText,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QrShareDialog(
    payload: QrDialogPayload,
    onGenerateQrBitmap: suspend (String, Int) -> Bitmap?,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    var bitmap by remember(payload.content) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(payload.content) { mutableStateOf(true) }

    LaunchedEffect(payload.content) {
        loading = true
        bitmap = onGenerateQrBitmap(payload.content, 640)
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "${payload.protocolLabel} 节点二维码",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = payload.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(248.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val currentBitmap = bitmap
                        when {
                            loading -> CircularProgressIndicator()
                            currentBitmap != null -> Image(
                                bitmap = currentBitmap.asImageBitmap(),
                                contentDescription = "${payload.protocolLabel} 二维码",
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> Text(
                                text = "二维码生成失败",
                                color = Color.DarkGray,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    SelectionContainer {
                        Text(
                            text = payload.content,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("复制链接")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000L
    val days = totalSeconds / 86_400L
    val hours = (totalSeconds % 86_400L) / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (days > 0) {
        String.format(Locale.US, "%dd %02d:%02d:%02d", days, hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}

private fun copyText(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
}
