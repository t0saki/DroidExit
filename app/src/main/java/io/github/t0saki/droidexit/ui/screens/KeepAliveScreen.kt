package io.github.t0saki.droidexit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.t0saki.droidexit.core.model.KeepAliveConfig
import io.github.t0saki.droidexit.keepalive.BatteryOptimizationHelper

@Composable
fun KeepAliveScreen(
    keepAlive: KeepAliveConfig,
    ignoringBatteryOptimizations: Boolean,
    oemBrand: String,
    oemSteps: String,
    onRefreshBatteryStatus: () -> Unit,
    onUpdateKeepAlive: ((KeepAliveConfig) -> KeepAliveConfig) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshBatteryStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var oemGuideExpanded by rememberSaveable { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Battery optimization status card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (ignoringBatteryOptimizations) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                contentColor = if (ignoringBatteryOptimizations) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (ignoringBatteryOptimizations) {
                            Icons.Default.BatteryChargingFull
                        } else {
                            Icons.Default.BatteryAlert
                        },
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (ignoringBatteryOptimizations) {
                                "已忽略电池优化（后台白名单已生效）"
                            } else {
                                "尚未忽略电池优化（容易被系统休眠断流）"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (ignoringBatteryOptimizations) {
                                "系统 Doze 模式将允许 DroidExit 保持长连接与网络监听"
                            } else {
                                "强烈建议立即点击下方按钮加入系统电池无限制白名单"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (ignoringBatteryOptimizations) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "已优化",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!ignoringBatteryOptimizations) {
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(
                                        BatteryOptimizationHelper.buildIgnoreBatteryOptimizationsIntent(context)
                                    )
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(
                                            BatteryOptimizationHelper.buildAppDetailsIntent(context)
                                        )
                                    } catch (_: Exception) {
                                        onShowMessage("无法跳转系统设置，请手动前往设置 -> 应用管理开启无限制省电策略")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("一键申请忽略电池优化")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onRefreshBatteryStatus,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("重新检测白名单状态")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(
                                    BatteryOptimizationHelper.buildAppDetailsIntent(context)
                                )
                            } catch (_: Exception) {
                                onShowMessage("无法打开应用详情页")
                            }
                        }
                    ) {
                        Text("应用详情")
                    }
                }
            }
        }

        // Standard keep-alive switches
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
                    text = "基础保活机制",
                    style = MaterialTheme.typography.titleMedium
                )

                KeepAliveSwitchRow(
                    title = "开机自动启动",
                    subtitle = "系统重启或解锁后若上次处于运行状态，自动拉起代理与穿透服务",
                    checked = keepAlive.autoStartOnBoot,
                    onCheckedChange = { enabled ->
                        onUpdateKeepAlive { it.copy(autoStartOnBoot = enabled) }
                    }
                )

                HorizontalDivider()

                KeepAliveSwitchRow(
                    title = "CPU 唤醒锁 (WakeLock)",
                    subtitle = "持有 PARTIAL_WAKE_LOCK 防止息屏后 CPU 深度休眠导致转发延迟飙升",
                    checked = keepAlive.wakeLockEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateKeepAlive { it.copy(wakeLockEnabled = enabled) }
                    }
                )

                HorizontalDivider()

                KeepAliveSwitchRow(
                    title = "Wi-Fi 高性能锁 (WifiLock)",
                    subtitle = "启用低延迟无线网卡锁，防止锁屏后系统降低 Wi-Fi 吞吐或断开连接",
                    checked = keepAlive.wifiLockEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateKeepAlive { it.copy(wifiLockEnabled = enabled) }
                    }
                )
            }
        }

        // Enhanced keep-alive switches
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
                    text = "增强防杀与自愈",
                    style = MaterialTheme.typography.titleMedium
                )

                KeepAliveSwitchRow(
                    title = "无声音频后台循环",
                    subtitle = "后台循环播放零振幅静音音频（不抢占其他音乐/视频焦点），可有效防止严苛系统杀进程",
                    checked = keepAlive.silentAudioEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateKeepAlive { it.copy(silentAudioEnabled = enabled) }
                    }
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "耗电提示：开启无声音频后台循环会使音频子系统保持活动，小幅增加待机功耗，建议长期插电做出口节点或系统杀后台严重时开启。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider()

                KeepAliveSwitchRow(
                    title = "WorkManager 定时巡检自愈",
                    subtitle = "每 15 分钟在系统级调度器检查核心存活状态，异常退出时自动拉起恢复",
                    checked = keepAlive.watchdogEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateKeepAlive { it.copy(watchdogEnabled = enabled) }
                    }
                )
            }
        }

        // Expandable OEM guide card
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { oemGuideExpanded = !oemGuideExpanded }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "厂商定制 ROM 后台防杀指南（可选）",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "当前识别系统: $oemBrand（点击展开参考）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Icon(
                        imageVector = if (oemGuideExpanded) {
                            Icons.Default.ExpandLess
                        } else {
                            Icons.Default.ExpandMore
                        },
                        contentDescription = if (oemGuideExpanded) "收起指南" else "展开指南"
                    )
                }

                AnimatedVisibility(visible = oemGuideExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = oemSteps,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun KeepAliveSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
