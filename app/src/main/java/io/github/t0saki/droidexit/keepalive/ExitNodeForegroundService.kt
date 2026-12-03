package io.github.t0saki.droidexit.keepalive

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.t0saki.droidexit.R
import io.github.t0saki.droidexit.core.EngineController
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.CfState
import io.github.t0saki.droidexit.core.model.DdnsState
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.core.model.ExitNetworkMode
import io.github.t0saki.droidexit.core.model.FrpState
import io.github.t0saki.droidexit.core.model.RuntimeStatus
import io.github.t0saki.droidexit.core.storage.ConfigRepository
import io.github.t0saki.droidexit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ExitNodeForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commandMutex = Mutex()

    private lateinit var lockManager: LockManager
    private val silentAudioKeepAlive = SilentAudioKeepAlive()

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallbackRegistered = false
    private var networkRefreshJob: Job? = null

    @Volatile
    private var stopping = false

    @Volatile
    private var engineStoppedCleanly = false

    private val defaultNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scheduleNetworkRefresh()
        }

        override fun onLost(network: Network) {
            scheduleNetworkRefresh()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            scheduleNetworkRefresh()
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceRunning = true
        stopping = false

        ConfigRepository.init(applicationContext)
        EngineController.init(applicationContext)
        ensureNotificationChannel(applicationContext)

        lockManager = LockManager(applicationContext)
        connectivityManager = applicationContext.getSystemService(ConnectivityManager::class.java)
        registerSystemNetworkCallback()
        observeStateAndConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val initialConfig = ConfigRepository.currentConfig()
        val initialStatus = EngineController.statusFlow.value

        // Always promote within milliseconds of onStartCommand to satisfy Android 8–15 FGS contract.
        promoteToForeground(buildNotification(initialStatus, initialConfig))

        when (action) {
            ACTION_STOP -> {
                stopping = true
                serviceScope.launch {
                    commandMutex.withLock {
                        ConfigRepository.updateConfig { it.copy(desiredRunning = false) }
                        WatchdogWorker.syncSchedule(applicationContext, enabled = false)
                        silentAudioKeepAlive.stop()
                        lockManager.releaseAll()
                        EngineController.stop()
                        engineStoppedCleanly = true
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
                return START_NOT_STICKY
            }

            ACTION_RESTART -> {
                stopping = false
                engineStoppedCleanly = false
                applyKeepAliveSettings(initialConfig)
                serviceScope.launch {
                    commandMutex.withLock {
                        if (!ConfigRepository.currentConfig().desiredRunning) {
                            ConfigRepository.updateConfig { it.copy(desiredRunning = true) }
                        }
                        val latestConfig = ConfigRepository.currentConfig()
                        applyKeepAliveSettings(latestConfig)
                        EngineController.restart(latestConfig)
                    }
                }
                return START_STICKY
            }

            else -> {
                // ACTION_START or null (START_STICKY recreation by Android after process reclaim)
                if (action == null && !initialConfig.desiredRunning) {
                    stopping = true
                    engineStoppedCleanly = true
                    silentAudioKeepAlive.stop()
                    lockManager.releaseAll()
                    stopForegroundCompat()
                    stopSelf()
                    return START_NOT_STICKY
                }

                stopping = false
                engineStoppedCleanly = false
                applyKeepAliveSettings(initialConfig)
                serviceScope.launch {
                    commandMutex.withLock {
                        if (action == ACTION_START && !ConfigRepository.currentConfig().desiredRunning) {
                            ConfigRepository.updateConfig { it.copy(desiredRunning = true) }
                        }
                        val latestConfig = ConfigRepository.currentConfig()
                        applyKeepAliveSettings(latestConfig)
                        val state = EngineController.statusFlow.value.state
                        if (state != EngineState.RUNNING && state != EngineState.STARTING) {
                            EngineController.start(latestConfig)
                        }
                    }
                }
                return START_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val config = ConfigRepository.currentConfig()
        if (config.desiredRunning && !stopping) {
            EngineController.appendSystemLog("检测到任务卡片被移除，已注册保活自恢复任务")
            scheduleImmediateRestart()
            WatchdogWorker.syncSchedule(applicationContext, enabled = true)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceRunning = false
        networkRefreshJob?.cancel()
        unregisterSystemNetworkCallback()
        silentAudioKeepAlive.stop()
        if (::lockManager.isInitialized) {
            lockManager.releaseAll()
        }
        serviceScope.cancel()

        // Ensure native child processes are stopped cleanly if service was destroyed externally.
        if (!engineStoppedCleanly) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    if (!serviceRunning) {
                        EngineController.stop()
                    }
                } catch (_: Throwable) {
                }
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeStateAndConfig() {
        serviceScope.launch {
            combine(
                EngineController.statusFlow,
                ConfigRepository.configFlow
            ) { status, config ->
                status to config
            }
                .distinctUntilChanged()
                .collect { (status, config) ->
                    if (!stopping) {
                        lockManager.applyConfig(config.keepAlive)
                        silentAudioKeepAlive.setEnabled(config.keepAlive.silentAudioEnabled)
                        WatchdogWorker.syncSchedule(
                            context = applicationContext,
                            enabled = config.keepAlive.watchdogEnabled && config.desiredRunning
                        )
                        updateNotificationIfPermitted(buildNotification(status, config))
                    }
                }
        }
    }

    private fun applyKeepAliveSettings(config: AppConfig) {
        lockManager.applyConfig(config.keepAlive)
        silentAudioKeepAlive.setEnabled(config.keepAlive.silentAudioEnabled)
        WatchdogWorker.syncSchedule(
            context = applicationContext,
            enabled = config.keepAlive.watchdogEnabled && (config.desiredRunning || !stopping)
        )
    }

    private fun promoteToForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            EngineController.appendSystemLog("提升前台服务状态异常: ${e.message}")
        }
    }

    private fun stopForegroundCompat() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
    }

    private fun updateNotificationIfPermitted(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(status: RuntimeStatus, config: AppConfig): Notification {
        ensureNotificationChannel(this)

        val remark = config.nodeRemark.trim().ifEmpty { "DroidExit" }
        val title = when (status.state) {
            EngineState.RUNNING -> "$remark · 出口节点运行中"
            EngineState.STARTING -> "$remark · 正在启动节点…"
            EngineState.ERROR -> "$remark · 运行异常"
            EngineState.STOPPED -> "$remark · 已停止"
        }

        val exitModeDesc = when (config.exitNetworkMode) {
            ExitNetworkMode.FOLLOW_SYSTEM -> status.activeExitNetworkLabel.ifBlank { "跟随系统" }
            ExitNetworkMode.FORCE_CELLULAR -> "强制蜂窝数据"
            ExitNetworkMode.FORCE_WIFI -> "强制 Wi-Fi"
        }
        val exitLine = buildString {
            append("出口: ")
            append(exitModeDesc)
            if (!status.activeExitIp.isNullOrBlank()) {
                append(" (")
                append(status.activeExitIp)
                append(")")
            }
        }

        val portsList = buildList {
            if (config.vless.enabled) add("VLESS:${config.vless.port}")
            if (config.socks.enabled) add("SOCKS5:${config.socks.port}")
            if (config.http.enabled) add("HTTP:${config.http.port}")
            if (config.cloudflare.enabled) add("CF-WS:${config.cloudflare.localLoopbackPort}")
        }
        val portsLine = if (portsList.isNotEmpty()) {
            "入站: ${portsList.joinToString(" / ")}"
        } else {
            "入站: 未启用任何协议"
        }

        val tunnelLines = buildList {
            if (config.frpc.enabled) {
                val frpDesc = when (status.frpState) {
                    FrpState.CONNECTED -> "已连接 (${config.frpc.serverAddr}:${config.frpc.serverPort})"
                    FrpState.CONNECTING -> "正在连接…"
                    FrpState.RECONNECTING -> "断线重连中…"
                    FrpState.ERROR -> "连接异常"
                    FrpState.DISABLED -> "待启动"
                }
                add("FRP 穿透: frpc $frpDesc")
            }
            if (config.cloudflare.enabled) {
                val cfHost = status.cfPublicUrl?.trim()?.takeIf { it.isNotEmpty() }
                val cfHostSuffix = if (cfHost != null) " ($cfHost)" else ""
                val cfDesc = when (status.cfState) {
                    CfState.CONNECTED -> "已连接$cfHostSuffix"
                    CfState.STARTING -> "正在建立隧道…"
                    CfState.RECONNECTING -> "断线重连中$cfHostSuffix"
                    CfState.ERROR -> "隧道异常"
                    CfState.DISABLED -> "待启动"
                }
                add("CF 隧道: cloudflared $cfDesc")
            }
            if (config.ddns.enabled) {
                val domainLabel = config.ddns.domain.trim().ifEmpty { "未配置域名" }
                val ipSuffix = status.ddnsLastIp?.trim()?.takeIf { it.isNotEmpty() }?.let { " -> $it" } ?: ""
                val errSuffix = status.ddnsMessage?.trim()?.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""
                val ddnsDesc = when (status.ddnsState) {
                    DdnsState.SYNCED -> "已同步 ($domainLabel$ipSuffix)"
                    DdnsState.UPDATING -> "正在更新 ($domainLabel)…"
                    DdnsState.ERROR -> "同步失败 ($domainLabel)$errSuffix"
                    DdnsState.DISABLED -> "待同步 ($domainLabel)"
                }
                add("DDNS 直连: $ddnsDesc")
            }
            if (isEmpty()) {
                add("公网/穿透: 未启用 DDNS / frpc / CF 隧道 (局域网 / EasyTier / Tailscale 直连)")
            }
        }

        val shortPorts = if (portsList.isNotEmpty()) portsList.joinToString("/") else "未启用入站"
        val activeCfUrl = status.cfPublicUrl?.trim()?.takeIf { config.cloudflare.enabled && it.isNotEmpty() }
        val activeDdnsDomain = config.ddns.domain.trim().takeIf {
            config.ddns.enabled && status.ddnsState == DdnsState.SYNCED && it.isNotEmpty()
        }
        val collapsedText = when {
            status.state == EngineState.ERROR && !status.errorMessage.isNullOrBlank() ->
                status.errorMessage
            activeCfUrl != null ->
                "$exitLine · CF:$activeCfUrl"
            activeDdnsDomain != null ->
                "$exitLine · DDNS:$activeDdnsDomain"
            else ->
                "$exitLine · $shortPorts"
        }

        val bigText = buildString {
            if (status.state == EngineState.ERROR && !status.errorMessage.isNullOrBlank()) {
                append("错误: ")
                append(status.errorMessage)
                append('\n')
            }
            append(exitLine)
            append('\n')
            append(portsLine)
            for (line in tunnelLines) {
                append('\n')
                append(line)
            }
        }

        val openUiIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_UI,
            openUiIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val restartIntent = Intent(this, ExitNodeForegroundService::class.java).apply {
            action = ACTION_RESTART
        }
        val restartPendingIntent = PendingIntent.getForegroundService(
            this,
            REQUEST_CODE_RESTART,
            restartIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ExitNodeForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getForegroundService(
            this,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(collapsedText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(status.startedAtMs != null)
            .setWhen(status.startedAtMs ?: System.currentTimeMillis())
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "重启", restartPendingIntent)
            .addAction(0, "停止", stopPendingIntent)
            .build()
    }

    private fun registerSystemNetworkCallback() {
        if (networkCallbackRegistered) return
        try {
            connectivityManager?.registerDefaultNetworkCallback(defaultNetworkCallback)
            networkCallbackRegistered = true
        } catch (e: Exception) {
            EngineController.appendSystemLog("注册系统网络监听失败: ${e.message}")
        }
    }

    private fun unregisterSystemNetworkCallback() {
        if (!networkCallbackRegistered) return
        try {
            connectivityManager?.unregisterNetworkCallback(defaultNetworkCallback)
        } catch (_: Exception) {
        } finally {
            networkCallbackRegistered = false
        }
    }

    private fun scheduleNetworkRefresh() {
        if (stopping) return
        networkRefreshJob?.cancel()
        networkRefreshJob = serviceScope.launch {
            delay(350L)
            if (!stopping) {
                EngineController.onSystemNetworkChanged()
            }
        }
    }

    @SuppressLint("MissingPermission", "ScheduleExactAlarm")
    private fun scheduleImmediateRestart() {
        val appContext = applicationContext
        val restartIntent = Intent(appContext, ExitNodeForegroundService::class.java).apply {
            action = ACTION_START
        }
        val pendingIntent = PendingIntent.getForegroundService(
            appContext,
            REQUEST_CODE_TASK_REMOVED_RESTART,
            restartIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAtMs = SystemClock.elapsedRealtime() + 1_500L
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
            } else {
                alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            try {
                alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
            } catch (_: Throwable) {
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "droidexit_exit_node_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "io.github.t0saki.droidexit.action.START"
        const val ACTION_STOP = "io.github.t0saki.droidexit.action.STOP"
        const val ACTION_RESTART = "io.github.t0saki.droidexit.action.RESTART"

        private const val REQUEST_CODE_OPEN_UI = 2001
        private const val REQUEST_CODE_RESTART = 2002
        private const val REQUEST_CODE_STOP = 2003
        private const val REQUEST_CODE_TASK_REMOVED_RESTART = 2004

        @Volatile
        private var serviceRunning: Boolean = false

        fun isServiceRunning(): Boolean = serviceRunning

        fun ensureNotificationChannel(context: Context) {
            try {
                val nm = context.applicationContext.getSystemService(NotificationManager::class.java)
                    ?: return
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "DroidExit 出口节点服务",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "保持 sing-box、frpc 与 cloudflared 代理出口节点在后台稳定运行"
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            } catch (_: Throwable) {
            }
        }

        fun startService(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, ExitNodeForegroundService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                try {
                    EngineController.init(appContext)
                    EngineController.appendSystemLog("启动前台服务失败: ${e.message}")
                } catch (_: Throwable) {
                }
            }
        }

        fun stopService(context: Context) {
            val appContext = context.applicationContext
            if (serviceRunning) {
                try {
                    val stopActionIntent = Intent(appContext, ExitNodeForegroundService::class.java).apply {
                        action = ACTION_STOP
                    }
                    appContext.startService(stopActionIntent)
                    return
                } catch (_: Exception) {
                }
            }
            try {
                appContext.stopService(Intent(appContext, ExitNodeForegroundService::class.java))
            } catch (_: Throwable) {
            }
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    EngineController.init(appContext)
                    EngineController.stop()
                } catch (_: Throwable) {
                }
            }
        }

        fun restartService(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, ExitNodeForegroundService::class.java).apply {
                action = ACTION_RESTART
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                try {
                    EngineController.init(appContext)
                    EngineController.appendSystemLog("重启前台服务失败: ${e.message}")
                } catch (_: Throwable) {
                }
            }
        }
    }
}
