package io.github.t0saki.droidexit.keepalive

import android.content.Context
import android.os.UserManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.t0saki.droidexit.core.EngineController
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.core.storage.ConfigRepository
import java.util.concurrent.TimeUnit

class WatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val userManager = applicationContext.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return Result.success()
        }

        ConfigRepository.init(applicationContext)
        EngineController.init(applicationContext)

        val config = ConfigRepository.currentConfig()
        if (!config.desiredRunning || !config.keepAlive.watchdogEnabled) {
            return Result.success()
        }

        val currentState = EngineController.statusFlow.value.state
        if (currentState == EngineState.STOPPED || !ExitNodeForegroundService.isServiceRunning()) {
            EngineController.appendSystemLog(
                "Watchdog 定时巡检发现服务处于停止状态 (state=$currentState)，正在尝试自动拉起…"
            )
            ExitNodeForegroundService.startService(applicationContext)
        }

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "droidexit_keepalive_watchdog"

        fun syncSchedule(context: Context, enabled: Boolean) {
            try {
                val appContext = context.applicationContext
                val workManager = WorkManager.getInstance(appContext)
                if (enabled) {
                    val request = PeriodicWorkRequestBuilder<WatchdogWorker>(
                        15L,
                        TimeUnit.MINUTES
                    ).build()
                    workManager.enqueueUniquePeriodicWork(
                        UNIQUE_WORK_NAME,
                        ExistingPeriodicWorkPolicy.UPDATE,
                        request
                    )
                } else {
                    workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                }
            } catch (_: Throwable) {
            }
        }
    }
}
