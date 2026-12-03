package io.github.t0saki.droidexit.core

import android.content.Context
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CfState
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object EngineController {
    private const val MAX_LOG_LINES = 500

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val logLock = Any()
    private val logRing = ArrayDeque<LogEntry>(MAX_LOG_LINES)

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

    fun onSystemNetworkChanged() {
        refreshInterfaces()
        networkChangeDebounceJob?.cancel()
        networkChangeDebounceJob = controllerScope.launch {
            delay(500L)
            lifecycleMutex.withLock {
                val currentStatus = _statusFlow.value
                val cfg = activeConfig
                val selector = networkSelector
                if (selector == null) return@withLock

                if (currentStatus.state != EngineState.RUNNING || cfg == null) {
                    val sys = selector.inspectSystemDefault()
                    _statusFlow.update {
                        it.copy(
                            localInterfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces(),
                            activeExitNetworkLabel = if (it.state == EngineState.STOPPED) sys.label else it.activeExitNetworkLabel,
                            activeExitIp = if (it.state == EngineState.STOPPED) sys.exitIp else it.activeExitIp
                        )
                    }
                    return@withLock
                }

                val interfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces()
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
            }
        }
    }

    fun refreshInterfaces() {
        controllerScope.launch {
            val interfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces()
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
                    errorMessage = err,
                    startedAtMs = null,
                    localInterfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces()
                )
            }
            appendLog(LogSource.SYSTEM, err)
            return
        }

        stopLocked(resetToStopped = false)
        activeConfig = config

        val interfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces()
        _statusFlow.update {
            it.copy(
                state = EngineState.STARTING,
                frpState = if (config.frpc.enabled) FrpState.CONNECTING else FrpState.DISABLED,
                cfState = if (config.cloudflare.enabled) CfState.STARTING else CfState.DISABLED,
                cfPublicUrl = null,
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
                        localInterfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces()
                    )
                }
                if (updatedNetwork == null) {
                    appendLog(LogSource.NETWORK, "强制绑定的出口网络暂时断开，等待系统恢复...")
                } else {
                    appendLog(LogSource.NETWORK, "强制出口网络已更新: IP=${updatedIp ?: "未知"}")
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
                localInterfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces(),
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
                    activeExitNetworkLabel = sys?.label ?: "Follow System",
                    activeExitIp = sys?.exitIp,
                    localInterfaces = NetworkInterfaceInfo.scanActiveIpv4Interfaces(),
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
