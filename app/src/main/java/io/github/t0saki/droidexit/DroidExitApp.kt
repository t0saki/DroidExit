package io.github.t0saki.droidexit

import android.app.Application
import android.os.UserManager
import io.github.t0saki.droidexit.core.EngineController
import io.github.t0saki.droidexit.core.storage.ConfigRepository
import io.github.t0saki.droidexit.keepalive.ExitNodeForegroundService
import io.github.t0saki.droidexit.keepalive.WatchdogWorker

class DroidExitApp : Application() {

    override fun onCreate() {
        super.onCreate()
        ExitNodeForegroundService.ensureNotificationChannel(this)

        val userManager = getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return
        }

        ConfigRepository.init(this)
        EngineController.init(this)

        val config = ConfigRepository.currentConfig()
        WatchdogWorker.syncSchedule(
            context = this,
            enabled = config.keepAlive.watchdogEnabled && config.desiredRunning
        )
    }
}
