package io.github.t0saki.droidexit.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.ui.screens.DashboardScreen
import io.github.t0saki.droidexit.ui.screens.FrpScreen
import io.github.t0saki.droidexit.ui.screens.InboundScreen
import io.github.t0saki.droidexit.ui.screens.KeepAliveScreen
import io.github.t0saki.droidexit.ui.screens.LogsScreen
import io.github.t0saki.droidexit.ui.theme.DroidExitTheme

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Foreground notification updates automatically once granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            DroidExitTheme {
                DroidExitAppRoot(viewModel = mainViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mainViewModel.refreshBatteryOptimizationStatus()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private enum class AppTab(
    val title: String,
    val subtitle: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("概览", "网络出口状态与快速分享", Icons.Default.Dashboard, Icons.Outlined.Dashboard),
    INBOUND("入站", "双栈监听与 VLESS / SOCKS5 / HTTP", Icons.Default.Dns, Icons.Outlined.Dns),
    FRP("公网", "5G DDNS 直连 / Cloudflare 隧道 / frpc", Icons.Default.Public, Icons.Outlined.Public),
    KEEPALIVE("保活", "省电白名单与多层防杀守护", Icons.Default.Security, Icons.Outlined.Security),
    LOGS("日志", "核心进程与网络运行实时输出", Icons.Default.Code, Icons.Outlined.Code)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DroidExitAppRoot(viewModel: MainViewModel) {
    val config by viewModel.configFlow.collectAsStateWithLifecycle()
    val status by viewModel.statusFlow.collectAsStateWithLifecycle()
    val logs by viewModel.logsFlow.collectAsStateWithLifecycle()
    val shareBundles by viewModel.shareBundlesFlow.collectAsStateWithLifecycle()
    val ignoringBattery by viewModel.ignoringBatteryOptimizations.collectAsStateWithLifecycle()
    val isGeneratingKeypair by viewModel.isGeneratingKeypair.collectAsStateWithLifecycle()
    val isSyncingDdns by viewModel.isSyncingDdns.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.uiMessages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    var selectedTabName by rememberSaveable { mutableStateOf(AppTab.DASHBOARD.name) }
    val selectedTab = remember(selectedTabName) {
        AppTab.entries.firstOrNull { it.name == selectedTabName } ?: AppTab.DASHBOARD
    }

    val (oemBrand, oemSteps) = viewModel.oemGuideInfo

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "DroidExit",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = selectedTab.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TopStatusChip(
                        state = status.state,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTabName = tab.name },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.title
                            )
                        },
                        label = { Text(tab.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                AppTab.DASHBOARD -> DashboardScreen(
                    config = config,
                    status = status,
                    shareBundles = shareBundles,
                    onStartService = viewModel::startService,
                    onStopService = viewModel::stopService,
                    onRestartService = viewModel::restartService,
                    onSelectExitMode = viewModel::setExitNetworkMode,
                    onRefreshInterfaces = viewModel::refreshInterfaces,
                    onGenerateQrBitmap = viewModel::generateQrBitmap,
                    onShowMessage = viewModel::showMessage
                )

                AppTab.INBOUND -> InboundScreen(
                    config = config,
                    isGeneratingKeypair = isGeneratingKeypair,
                    onGenerateRandomUuid = viewModel::generateRandomUuid,
                    onGenerateRealityKeypair = viewModel::generateRealityKeypair,
                    onSaveInbound = viewModel::saveInboundSettings,
                    onShowMessage = viewModel::showMessage
                )

                AppTab.FRP -> FrpScreen(
                    config = config,
                    status = status,
                    isSyncingDdns = isSyncingDdns,
                    onSaveDdns = viewModel::saveDdnsConfig,
                    onTriggerDdnsSync = viewModel::triggerDdnsSyncNow,
                    onSaveCloudflare = viewModel::saveCloudflareConfig,
                    onSaveFrpc = viewModel::saveFrpcConfig,
                    onShowMessage = viewModel::showMessage
                )

                AppTab.KEEPALIVE -> KeepAliveScreen(
                    keepAlive = config.keepAlive,
                    ignoringBatteryOptimizations = ignoringBattery,
                    oemBrand = oemBrand,
                    oemSteps = oemSteps,
                    onRefreshBatteryStatus = viewModel::refreshBatteryOptimizationStatus,
                    onUpdateKeepAlive = viewModel::updateKeepAliveConfig,
                    onShowMessage = viewModel::showMessage
                )

                AppTab.LOGS -> LogsScreen(
                    logs = logs,
                    onClearLogs = viewModel::clearLogs,
                    onShowMessage = viewModel::showMessage
                )
            }
        }
    }
}

@Composable
private fun TopStatusChip(
    state: EngineState,
    modifier: Modifier = Modifier
) {
    val (label, dotColor, bgColor) = when (state) {
        EngineState.RUNNING -> Triple(
            "运行中",
            Color(0xFF10B981),
            MaterialTheme.colorScheme.primaryContainer
        )
        EngineState.STARTING -> Triple(
            "启动中",
            Color(0xFFF59E0B),
            MaterialTheme.colorScheme.secondaryContainer
        )
        EngineState.ERROR -> Triple(
            "异常",
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer
        )
        EngineState.STOPPED -> Triple(
            "已停止",
            MaterialTheme.colorScheme.outline,
            MaterialTheme.colorScheme.surfaceVariant
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}
