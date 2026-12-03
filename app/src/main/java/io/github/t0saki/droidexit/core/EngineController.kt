package io.github.t0saki.droidexit.core

import android.content.Context
import io.github.t0saki.droidexit.core.ddns.DdnsUpdater
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CfState
import io.github.t0saki.droidexit.core.model.DdnsState
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.core.model.ExitNetworkMode
import io.github.t0saki.droidexit.core.model.FrpState
import io.github.t0saki.droidexit.core.model.LogEntry
import io.github.t0saki.droidexit.core.model.LogSource
import io.github.t0saki.droidexit.core.model.NetworkInterfaceInfo
import io.github.t0saki.droidexit.core.model.RuntimeStatus
import io.github.t0saki.droidexit.core.network.ExitNetworkSelector
import io.github.t0saki.droidexit.core.network.NetworkBoundSocksBridge
import io.github.t0saki.droidexit.core.process.CloudflaredRunner
import io.github.t0saki.droidexit.core.process.FrpcRunner
import io.github.t0saki.droidexit.core.process.SingBoxRunner
import io.github.t0saki.droidexit.core.storage.ConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object EngineController {
    private const val MAX_LOG_LINES = 500
    private const val DDNS_NETWORK_CHANGE_DEBOUNCE_MS = 2_000L

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val ddnsMutex = Mutex()
    private val logLock = Any()
    private val logRing = ArrayDeque<LogEntry>(MAX_LOG_LINES)

    private val ddnsUpdater = DdnsUpdater(
        onLog = { msg -> appendLog(LogSource.DDNS, msg) }
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var networkSelector: ExitNetworkSelector? = null

    private var socksBridge: NetworkBoundSocksBridge? = null
    private var singBoxRunner: SingBoxRunner? = null
    private var frpcRunner: FrpcRunner? = null
    private var cloudflaredRunner: CloudflaredRunner? = null
    private var activeConfig: AppConfig? = null
    private var activeDnsServers: List<String> = emptyList()
    private var networkChangeDebounceJob: Job? = null
    private var ddnsPeriodicJob: Job? = null
    private var ddnsNetworkDebounceJob: Job? = null

    private val _statusFlow = MutableStateFlow(RuntimeStatus())
    val statusFlow: StateFlow<RuntimeStatus> = _statusFlow.asStateFlow()

    private val _logsFlow = MutableStateFlow<List<LogEntry>>(emptyList())
    val logsFlow: StateFlow<List<LogEntry>> = _logsFlow.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        val firstInit = appContext == null
        appContext = ctx
        ConfigRepository.init(ctx)
        if (networkSelector == null) {
            networkSelector = ExitNetworkSelector(ctx)
        }
        if (firstInit) {
            refreshInterfaces()
        }
    }

    suspend fun start(config: AppConfig = ConfigRepository.currentConfig()) {
        lifecycleMutex.withLock {
            startLocked(config)
        }
    }

    suspend fun stop() {
        lifecycleMutex.withLock {
            stopLocked(resetToStopped = true)
            appendLog(LogSource.SYSTEM, "出口节点服务已停止")
        }
    }

    suspend fun restart(config: AppConfig = ConfigRepository.currentConfig()) {
        lifecycleMutex.withLock {
            appendLog(LogSource.SYSTEM, "正在应用配置并重启出口节点...")
            startLocked(config)
        }
    }

    suspend fun triggerDdnsUpdateNow() {
        val cfg = activeConfig ?: ConfigRepository.currentConfig()
        if (!cfg.ddns.enabled) {
            _statusFlow.update {
                it.copy(
                    ddnsState = DdnsState.DISABLED,
                    ddnsMessage = "DDNS 未启用"
                )
            }
            return
        }
        runDdnsSyncInternal(cfg)
    }

    fun onSystemNetworkChanged() {
        refreshInterfaces()
        networkChangeDebounceJob?.cancel()
        networkChangeDebounceJob = controllerScope.launch {
            delay(500L)
            var shouldTriggerDdns = false
            lifecycleMutex.withLock {
                val currentStatus = _statusFlow.value
                val cfg = activeConfig
                val selector = networkSelector
                if (selector == null) return@withLock

                if (currentStatus.state != EngineState.RUNNING || cfg == null) {
                    val sys = selector.inspectSystemDefault()
                    _statusFlow.update {
                        it.copy(
                            localInterfaces = NetworkInterfaceInfo.scanActiveInterfaces(),
                            activeExitNetworkLabel = if (it.state == EngineState.STOPPED) sys.label else it.activeExitNetworkLabel,
                            activeExitIp = if (it.state == EngineState.STOPPED) sys.exitIp else it.activeExitIp
                        )
                    }
                    return@withLock
                }

                val interfaces = NetworkInterfaceInfo.scanActiveInterfaces()
                when (cfg.exitNetworkMode) {
                    ExitNetworkMode.FOLLOW_SYSTEM -> {
                        val sys = selector.inspectSystemDefault()
                        _statusFlow.update {
                            it.copy(
                                activeExitNetworkLabel = sys.label,
                                activeExitIp = sys.exitIp,
                                localInterfaces = interfaces
                            )
                        }
                        if (sys.dnsServers != activeDnsServers) {
                            appendLog(
                                LogSource.NETWORK,
                                "系统默认网络变化: ${sys.label} (${sys.exitIp ?: "无IP"}), 更新 DNS=${sys.dnsServers.joinToString()}"
                            )
                            activeDnsServers = sys.dnsServers
                            val ctx = appContext
                            if (ctx != null) {
                                singBoxRunner?.stop()
                                val newRunner = createSingBoxRunner(ctx)
                                singBoxRunner = newRunner
                                newRunner.start(cfg, socksBridgePort = null, dnsServers = sys.dnsServers)
                            }
                        }
                    }

                    ExitNetworkMode.FORCE_CELLULAR,
                    ExitNetworkMode.FORCE_WIFI -> {
                        val currentSelection = selector.currentBoundSelection(cfg.exitNetworkMode)
                        _statusFlow.update {
                            it.copy(
                                activeExitNetworkLabel = currentSelection.label,
                                activeExitIp = currentSelection.exitIp,
                                localInterfaces = interfaces
                            )
                        }
                    }
                }

                if (cfg.ddns.enabled) {
                    shouldTriggerDdns = true
                }
            }

            if (shouldTriggerDdns) {
                scheduleDebouncedDdnsSync()
            }
        }
    }

    fun refreshInterfaces() {
        controllerScope.launch {
            val interfaces = NetworkInterfaceInfo.scanActiveInterfaces()
            val selector = networkSelector
            _statusFlow.update { current ->
                if (current.state == EngineState.STOPPED && selector != null) {
                    val sys = selector.inspectSystemDefault()
                    current.copy(
                        localInterfaces = interfaces,
                        activeExitNetworkLabel = sys.label,
                        activeExitIp = sys.exitIp
                    )
                } else {
                    current.copy(localInterfaces = interfaces)
                }
            }
        }
    }

    fun clearLogs() {
        synchronized(logLock) {
            logRing.clear()
            _logsFlow.value = emptyList()
        }
    }

    fun appendSystemLog(message: String) {
        appendLog(LogSource.SYSTEM, message)
    }

    suspend fun generateRealityKeypair(): Pair<String, String>? {
        val ctx = appContext ?: return null
        val pair = SingBoxRunner.generateRealityKeypair(ctx)
        if (pair != null) {
            appendLog(LogSource.SYSTEM, "已通过 sing-box 生成新的 Reality 密钥对")
        } else {
            appendLog(LogSource.SYSTEM, "生成 Reality 密钥对失败，请确认 libsingbox.so 已就绪")
        }
        return pair
    }

    private suspend fun startLocked(config: AppConfig) {
        val ctx = appContext
        val selector = networkSelector
        if (ctx == null || selector == null) {
            val err = "EngineController 尚未初始化"
            _statusFlow.update {
                it.copy(state = EngineState.ERROR, errorMessage = err)
            }
            appendLog(LogSource.SYSTEM, err)
            return
        }

        if (!config.vless.enabled && !config.socks.enabled && !config.http.enabled && !config.cloudflare.enabled) {
            stopLocked(resetToStopped = false)
            val err = "请至少启用一个入站协议 (VLESS / SOCKS5 / HTTP) 或 Cloudflare 隧道"
            _statusFlow.update {
                it.copy(
                    state = EngineState.ERROR,
                    frpState = FrpState.DISABLED,
                    cfState = CfState.DISABLED,
                    cfPublicUrl = null,
                    ddnsState = DdnsState.DISABLED,
                    errorMessage = err,
                    startedAtMs = null,
                    localInterfaces = NetworkInterfaceInfo.scanActiveInterfaces()
                )
            }
            appendLog(LogSource.SYSTEM, err)
            return
        }

        stopLocked(resetToStopped = false)
        activeConfig = config

        val interfaces = NetworkInterfaceInfo.scanActiveInterfaces()
        _statusFlow.update {
            it.copy(
                state = EngineState.STARTING,
                frpState = if (config.frpc.enabled) FrpState.CONNECTING else FrpState.DISABLED,
                cfState = if (config.cloudflare.enabled) CfState.STARTING else CfState.DISABLED,
                cfPublicUrl = null,
                ddnsState = if (config.ddns.enabled) DdnsState.UPDATING else DdnsState.DISABLED,
                ddnsMessage = if (config.ddns.enabled) "正在检测公网 IP 并同步 DDNS..." else null,
                localInterfaces = interfaces,
                errorMessage = null
            )
        }

        val selection = selector.acquire(
            mode = config.exitNetworkMode,
            onSelectedNetworkChanged = { updatedNetwork, updatedIp, _ ->
                socksBridge?.updateNetwork(updatedNetwork)
                _statusFlow.update { current ->
                    current.copy(
                        activeExitIp = updatedIp,
                        localInterfaces = NetworkInterfaceInfo.scanActiveInterfaces()
                    )
                }
                if (updatedNetwork == null) {
                    appendLog(LogSource.NETWORK, "强制绑定的出口网络暂时断开，等待系统恢复...")
                } else {
                    appendLog(LogSource.NETWORK, "强制出口网络已更新: IP=${updatedIp ?: "未知"}")
                    if (activeConfig?.ddns?.enabled == true) {
                        scheduleDebouncedDdnsSync()
                    }
                }
            }
        )

        var bridgePort: Int? = null
        if (config.exitNetworkMode != ExitNetworkMode.FOLLOW_SYSTEM) {
            val targetNet = selection.network
            if (targetNet == null) {
                val modeDesc = if (config.exitNetworkMode == ExitNetworkMode.FORCE_CELLULAR) {
                    "蜂窝移动数据"
                } else {
                    "Wi-Fi 网络"
                }
                val err = "无法获取并绑定 $modeDesc，请确认对应网络开关已打开且具备互联网连接"
                appendLog(LogSource.NETWORK, err)
                _statusFlow.update {
                    it.copy(
                        state = EngineState.ERROR,
                        frpState = FrpState.DISABLED,
                        cfState = CfState.DISABLED,
                        cfPublicUrl = null,
                        ddnsState = DdnsState.DISABLED,
                        activeExitNetworkLabel = selection.label,
                        activeExitIp = null,
                        startedAtMs = null,
                        errorMessage = err
                    )
                }
                return
            }

            val bridge = NetworkBoundSocksBridge(
                initialNetwork = targetNet,
                onLog = { msg -> appendLog(LogSource.NETWORK, msg) }
            )
            bridgePort = try {
                bridge.start()
            } catch (e: Exception) {
                bridge.stop()
                selector.release()
                val err = "启动本地出口网络 SOCKS5 桥接失败: ${e.message}"
                appendLog(LogSource.NETWORK, err)
                _statusFlow.update {
                    it.copy(
                        state = EngineState.ERROR,
                        frpState = FrpState.DISABLED,
                        cfState = CfState.DISABLED,
                        cfPublicUrl = null,
                        ddnsState = DdnsState.DISABLED,
                        errorMessage = err,
                        startedAtMs = null
                    )
                }
                return
            }
            socksBridge = bridge
            appendLog(
                LogSource.NETWORK,
                "已锁定出口网络: ${selection.label} (出口 IP=${selection.exitIp ?: "获取中"}, 本地桥接=127.0.0.1:$bridgePort)"
            )
        } else {
            appendLog(
                LogSource.NETWORK,
                "出口模式: ${selection.label} (出口 IP=${selection.exitIp ?: "自动"}, DNS=${selection.dnsServers.joinToString()})"
            )
        }

        activeDnsServers = selection.dnsServers
        val startedNow = System.currentTimeMillis()
        _statusFlow.update {
            it.copy(
                activeExitNetworkLabel = selection.label,
                activeExitIp = selection.exitIp,
                localInterfaces = NetworkInterfaceInfo.scanActiveInterfaces(),
                startedAtMs = startedNow,
                errorMessage = null
            )
        }

        val sbRunner = createSingBoxRunner(ctx)
        singBoxRunner = sbRunner
        sbRunner.start(
            config = config,
            socksBridgePort = bridgePort,
            dnsServers = selection.dnsServers
        )

        if (config.frpc.enabled && _statusFlow.value.state != EngineState.ERROR) {
            val fRunner = FrpcRunner(
                context = ctx,
                onLog = { line -> appendLog(LogSource.FRPC, line) },
                onStateChanged = { frpState ->
                    _statusFlow.update { it.copy(frpState = frpState) }
                }
            )
            frpcRunner = fRunner
            fRunner.start(config)
        } else if (!config.frpc.enabled) {
            _statusFlow.update { it.copy(frpState = FrpState.DISABLED) }
        }

        if (config.cloudflare.enabled && _statusFlow.value.state != EngineState.ERROR) {
            val cfRunner = CloudflaredRunner(
                context = ctx,
                onLog = { line -> appendLog(LogSource.CLOUDFLARED, line) },
                onStateChanged = { cfState, publicUrl ->
                    _statusFlow.update {
                        it.copy(
                            cfState = cfState,
                            cfPublicUrl = publicUrl
                        )
                    }
                }
            )
            cloudflaredRunner = cfRunner
            cfRunner.start(config.cloudflare)
        } else if (!config.cloudflare.enabled) {
            _statusFlow.update { it.copy(cfState = CfState.DISABLED, cfPublicUrl = null) }
        }

        if (config.ddns.enabled && _statusFlow.value.state != EngineState.ERROR) {
            startDdnsPeriodicLoop(config)
        } else if (!config.ddns.enabled) {
            _statusFlow.update {
                it.copy(
                    ddnsState = DdnsState.DISABLED,
                    ddnsMessage = null
                )
            }
        }
    }

    private fun startDdnsPeriodicLoop(config: AppConfig) {
        ddnsPeriodicJob?.cancel()
        val intervalMs = config.ddns.updateIntervalMinutes.coerceAtLeast(1) * 60_000L
        ddnsPeriodicJob = controllerScope.launch {
            while (isActive) {
                val latestCfg = activeConfig ?: config
                if (!latestCfg.ddns.enabled) break
                runDdnsSyncInternal(latestCfg)
                delay(intervalMs)
            }
        }
    }

    private fun scheduleDebouncedDdnsSync() {
        ddnsNetworkDebounceJob?.cancel()
        ddnsNetworkDebounceJob = controllerScope.launch {
            delay(DDNS_NETWORK_CHANGE_DEBOUNCE_MS)
            val cfg = activeConfig ?: return@launch
            if (cfg.ddns.enabled && _statusFlow.value.state == EngineState.RUNNING) {
                runDdnsSyncInternal(cfg)
            }
        }
    }

    private suspend fun runDdnsSyncInternal(config: AppConfig) {
        ddnsMutex.withLock {
            _statusFlow.update {
                it.copy(ddnsState = DdnsState.UPDATING)
            }
            val selector = networkSelector
            val (targetNet, linkProps) = if (selector != null) {
                selector.getTargetNetworkAndLinkProperties(config.exitNetworkMode)
            } else {
                null to null
            }
            val result = ddnsUpdater.syncOnce(
                config = config.ddns,
                selectedNetwork = targetNet,
                linkProperties = linkProps
            )
            val nowMs = System.currentTimeMillis()
            _statusFlow.update { current ->
                current.copy(
                    ddnsState = result.state,
                    ddnsLastIp = result.lastIp ?: current.ddnsLastIp,
                    ddnsLastUpdatedMs = if (result.state == DdnsState.SYNCED) nowMs else current.ddnsLastUpdatedMs,
                    ddnsMessage = result.message
                )
            }
        }
    }

    private fun createSingBoxRunner(ctx: Context): SingBoxRunner {
        return SingBoxRunner(
            context = ctx,
            onLog = { line -> appendLog(LogSource.SINGBOX, line) },
            onStateChanged = { newState, errMsg ->
                _statusFlow.update { current ->
                    current.copy(
                        state = newState,
                        errorMessage = errMsg,
                        startedAtMs = if (newState == EngineState.ERROR) null else (current.startedAtMs ?: System.currentTimeMillis())
                    )
                }
            }
        )
    }

    private fun stopLocked(resetToStopped: Boolean) {
        ddnsPeriodicJob?.cancel()
        ddnsPeriodicJob = null
        ddnsNetworkDebounceJob?.cancel()
        ddnsNetworkDebounceJob = null

        cloudflaredRunner?.stop()
        cloudflaredRunner = null

        frpcRunner?.stop()
        frpcRunner = null

        singBoxRunner?.stop()
        singBoxRunner = null

        socksBridge?.stop()
        socksBridge = null

        networkSelector?.release()

        if (resetToStopped) {
            activeConfig = null
            activeDnsServers = emptyList()
            val sys = networkSelector?.inspectSystemDefault()
            _statusFlow.update {
                RuntimeStatus(
                    state = EngineState.STOPPED,
                    frpState = FrpState.DISABLED,
                    cfState = CfState.DISABLED,
                    cfPublicUrl = null,
                    ddnsState = DdnsState.DISABLED,
                    ddnsLastIp = null,
                    ddnsLastUpdatedMs = null,
                    ddnsMessage = null,
                    activeExitNetworkLabel = sys?.label ?: "Follow System",
                    activeExitIp = sys?.exitIp,
                    localInterfaces = NetworkInterfaceInfo.scanActiveInterfaces(),
                    startedAtMs = null,
                    errorMessage = null
                )
            }
        }
    }

    internal fun appendLog(source: LogSource, message: String) {
        val snapshot = synchronized(logLock) {
            if (logRing.size >= MAX_LOG_LINES) {
                logRing.removeFirst()
            }
            logRing.addLast(
                LogEntry(
                    timestampMs = System.currentTimeMillis(),
                    source = source,
                    message = message
                )
            )
            logRing.toList()
        }
        _logsFlow.value = snapshot
    }
}
