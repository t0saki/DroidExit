package io.github.t0saki.droidexit.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.t0saki.droidexit.core.EngineController
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CloudflareConfig
import io.github.t0saki.droidexit.core.model.DdnsConfig
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.core.model.ExitNetworkMode
import io.github.t0saki.droidexit.core.model.FrpcConfig
import io.github.t0saki.droidexit.core.model.HttpInboundConfig
import io.github.t0saki.droidexit.core.model.KeepAliveConfig
import io.github.t0saki.droidexit.core.model.LogEntry
import io.github.t0saki.droidexit.core.model.RuntimeStatus
import io.github.t0saki.droidexit.core.model.SocksInboundConfig
import io.github.t0saki.droidexit.core.model.VlessInboundConfig
import io.github.t0saki.droidexit.core.share.ShareBundle
import io.github.t0saki.droidexit.core.share.ShareLinkGenerator
import io.github.t0saki.droidexit.core.storage.ConfigRepository
import io.github.t0saki.droidexit.keepalive.BatteryOptimizationHelper
import io.github.t0saki.droidexit.keepalive.ExitNodeForegroundService
import io.github.t0saki.droidexit.keepalive.WatchdogWorker
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    val configFlow: StateFlow<AppConfig>
    val statusFlow: StateFlow<RuntimeStatus>
    val logsFlow: StateFlow<List<LogEntry>>
    val shareBundlesFlow: StateFlow<List<ShareBundle>>

    private val _ignoringBatteryOptimizations = MutableStateFlow(false)
    val ignoringBatteryOptimizations: StateFlow<Boolean> = _ignoringBatteryOptimizations.asStateFlow()

    private val _isGeneratingKeypair = MutableStateFlow(false)
    val isGeneratingKeypair: StateFlow<Boolean> = _isGeneratingKeypair.asStateFlow()

    private val _isSyncingDdns = MutableStateFlow(false)
    val isSyncingDdns: StateFlow<Boolean> = _isSyncingDdns.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    val oemGuideInfo: Pair<String, String> by lazy {
        val guide = BatteryOptimizationHelper.detectOemGuide()
        guide.brand to guide.steps
    }

    init {
        ConfigRepository.init(appContext)
        EngineController.init(appContext)

        configFlow = ConfigRepository.configFlow
        statusFlow = EngineController.statusFlow
        logsFlow = EngineController.logsFlow

        shareBundlesFlow = combine(configFlow, statusFlow) { config, status ->
            ShareLinkGenerator.buildShareBundles(
                config = config,
                interfaces = status.localInterfaces,
                cfPublicHost = status.cfPublicUrl
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ShareLinkGenerator.buildShareBundles(
                config = ConfigRepository.currentConfig(),
                interfaces = EngineController.statusFlow.value.localInterfaces,
                cfPublicHost = EngineController.statusFlow.value.cfPublicUrl
            )
        )

        EngineController.refreshInterfaces()
        refreshBatteryOptimizationStatus()
    }

    fun showMessage(message: String) {
        _uiMessages.tryEmit(message)
    }

    fun refreshBatteryOptimizationStatus() {
        _ignoringBatteryOptimizations.value =
            BatteryOptimizationHelper.isIgnoringBatteryOptimizations(appContext)
    }

    fun refreshInterfaces() {
        EngineController.refreshInterfaces()
        _uiMessages.tryEmit("已刷新本机网卡与访问地址")
    }

    fun startService() {
        viewModelScope.launch {
            ConfigRepository.updateConfig { it.copy(desiredRunning = true) }
            val current = ConfigRepository.currentConfig()
            WatchdogWorker.syncSchedule(appContext, current.keepAlive.watchdogEnabled)
            ExitNodeForegroundService.startService(appContext)
            _uiMessages.tryEmit("正在启动出口节点服务…")
        }
    }

    fun stopService() {
        viewModelScope.launch {
            ConfigRepository.updateConfig { it.copy(desiredRunning = false) }
            WatchdogWorker.syncSchedule(appContext, false)
            ExitNodeForegroundService.stopService(appContext)
            _uiMessages.tryEmit("已停止出口节点服务")
        }
    }

    fun restartService() {
        viewModelScope.launch {
            ConfigRepository.updateConfig { it.copy(desiredRunning = true) }
            val current = ConfigRepository.currentConfig()
            WatchdogWorker.syncSchedule(appContext, current.keepAlive.watchdogEnabled)
            ExitNodeForegroundService.restartService(appContext)
            _uiMessages.tryEmit("正在重启出口节点服务…")
        }
    }

    fun toggleService() {
        val currentState = statusFlow.value.state
        if (currentState == EngineState.RUNNING || currentState == EngineState.STARTING) {
            stopService()
        } else {
            startService()
        }
    }

    fun setExitNetworkMode(mode: ExitNetworkMode) {
        viewModelScope.launch {
            val previous = ConfigRepository.currentConfig()
            if (previous.exitNetworkMode == mode) return@launch

            ConfigRepository.updateConfig { it.copy(exitNetworkMode = mode) }
            val modeLabel = when (mode) {
                ExitNetworkMode.FOLLOW_SYSTEM -> "跟随系统默认"
                ExitNetworkMode.FORCE_CELLULAR -> "强制走蜂窝数据"
                ExitNetworkMode.FORCE_WIFI -> "强制走 Wi-Fi"
            }

            if (isEngineActive()) {
                ExitNodeForegroundService.restartService(appContext)
                _uiMessages.tryEmit("出口网络已切换为「$modeLabel」，正在热重载…")
            } else {
                _uiMessages.tryEmit("出口网络已设为「$modeLabel」")
            }
        }
    }

    fun saveInboundSettings(
        bindAddress: String,
        nodeRemark: String,
        vless: VlessInboundConfig,
        socks: SocksInboundConfig,
        http: HttpInboundConfig
    ) {
        viewModelScope.launch {
            val cleanBind = bindAddress.trim().ifEmpty { "::" }
            val cleanRemark = nodeRemark.trim().ifEmpty { "DroidExit" }
            ConfigRepository.updateConfig { current ->
                current.copy(
                    bindAddress = cleanBind,
                    nodeRemark = cleanRemark,
                    vless = vless,
                    socks = socks,
                    http = http
                )
            }
            if (isEngineActive()) {
                ExitNodeForegroundService.restartService(appContext)
                _uiMessages.tryEmit("入站配置已保存并自动重启生效")
            } else {
                _uiMessages.tryEmit("入站配置已保存")
            }
        }
    }

    fun generateRandomUuid(): String = UUID.randomUUID().toString()

    fun generateRealityKeypair(onGenerated: (privateKey: String, publicKey: String) -> Unit) {
        if (_isGeneratingKeypair.value) return
        viewModelScope.launch {
            _isGeneratingKeypair.value = true
            try {
                val keypair = EngineController.generateRealityKeypair()
                if (keypair != null && keypair.first.isNotBlank() && keypair.second.isNotBlank()) {
                    onGenerated(keypair.first, keypair.second)
                    _uiMessages.tryEmit("已生成 Reality 密钥对，请点击底部保存以应用")
                } else {
                    _uiMessages.tryEmit("密钥对生成失败，请检查核心状态或系统日志")
                }
            } catch (e: Exception) {
                _uiMessages.tryEmit("密钥对生成异常: ${e.message ?: "未知错误"}")
            } finally {
                _isGeneratingKeypair.value = false
            }
        }
    }

    fun saveFrpcConfig(frpcConfig: FrpcConfig) {
        viewModelScope.launch {
            ConfigRepository.updateConfig { current ->
                current.copy(frpc = frpcConfig)
            }
            if (isEngineActive()) {
                ExitNodeForegroundService.restartService(appContext)
                _uiMessages.tryEmit("FRP 穿透配置已保存并自动重启生效")
            } else {
                _uiMessages.tryEmit("FRP 穿透配置已保存")
            }
        }
    }

    fun saveCloudflareConfig(cloudflareConfig: CloudflareConfig) {
        viewModelScope.launch {
            ConfigRepository.updateConfig { current ->
                current.copy(cloudflare = cloudflareConfig)
            }
            if (isEngineActive()) {
                ExitNodeForegroundService.restartService(appContext)
                _uiMessages.tryEmit("Cloudflare Tunnel 配置已保存并自动重启生效")
            } else {
                _uiMessages.tryEmit("Cloudflare Tunnel 配置已保存")
            }
        }
    }

    fun saveDdnsConfig(ddnsConfig: DdnsConfig) {
        viewModelScope.launch {
            ConfigRepository.updateConfig { current ->
                current.copy(ddns = ddnsConfig)
            }
            if (isEngineActive()) {
                ExitNodeForegroundService.restartService(appContext)
                _uiMessages.tryEmit("DDNS 配置已保存并自动应用")
            } else {
                _uiMessages.tryEmit("DDNS 配置已保存")
            }
        }
    }

    fun triggerDdnsSyncNow(draftConfig: DdnsConfig? = null) {
        if (_isSyncingDdns.value) return
        viewModelScope.launch {
            _isSyncingDdns.value = true
            try {
                if (draftConfig != null) {
                    ConfigRepository.updateConfig { current ->
                        current.copy(ddns = draftConfig)
                    }
                }
                EngineController.triggerDdnsUpdateNow()
                val msg = EngineController.statusFlow.value.ddnsMessage
                _uiMessages.tryEmit(
                    if (!msg.isNullOrBlank()) "DDNS: $msg" else "已完成 DDNS 同步触发"
                )
            } catch (e: Exception) {
                _uiMessages.tryEmit("DDNS 同步异常: ${e.message ?: "未知错误"}")
            } finally {
                _isSyncingDdns.value = false
            }
        }
    }

    fun updateKeepAliveConfig(transform: (KeepAliveConfig) -> KeepAliveConfig) {
        viewModelScope.launch {
            ConfigRepository.updateConfig { current ->
                current.copy(keepAlive = transform(current.keepAlive))
            }
            val updated = ConfigRepository.currentConfig()
            WatchdogWorker.syncSchedule(
                appContext,
                updated.keepAlive.watchdogEnabled && updated.desiredRunning
            )
        }
    }

    fun clearLogs() {
        EngineController.clearLogs()
        _uiMessages.tryEmit("日志已清空")
    }

    suspend fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        return withContext(Dispatchers.Default) {
            ShareLinkGenerator.generateQrBitmap(content, sizePx)
        }
    }

    private fun isEngineActive(): Boolean {
        val state = statusFlow.value.state
        return state == EngineState.RUNNING ||
            state == EngineState.STARTING ||
            ConfigRepository.currentConfig().desiredRunning
    }
}
