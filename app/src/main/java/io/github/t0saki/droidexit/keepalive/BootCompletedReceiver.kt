package io.github.t0saki.droidexit.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import io.github.t0saki.droidexit.core.EngineController
import io.github.t0saki.droidexit.core.storage.ConfigRepository

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) {
            return
        }

        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return
        }

        try {
            val appContext = context.applicationContext
            ConfigRepository.init(appContext)
            EngineController.init(appContext)

            val config = ConfigRepository.currentConfig()
            val shouldStart = when (action) {
                Intent.ACTION_MY_PACKAGE_REPLACED -> config.desiredRunning
                else -> config.keepAlive.autoStartOnBoot && config.desiredRunning
            }

            WatchdogWorker.syncSchedule(
                context = appContext,
                enabled = config.keepAlive.watchdogEnabled && config.desiredRunning
            )

            if (shouldStart) {
                EngineController.appendSystemLog("收到系统启动/更新广播 ($action)，自动启动出口节点服务")
                ExitNodeForegroundService.startService(appContext)
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )
    }
}
