package io.github.t0saki.droidexit.keepalive

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import io.github.t0saki.droidexit.core.model.KeepAliveConfig

class LockManager(context: Context) {

    private val appContext: Context = context.applicationContext

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Synchronized
    fun applyConfig(config: KeepAliveConfig) {
        if (config.wakeLockEnabled) {
            acquireWakeLock()
        } else {
            releaseWakeLock()
        }

        if (config.wifiLockEnabled) {
            acquireWifiLock()
        } else {
            releaseWifiLock()
        }
    }

    @Synchronized
    fun releaseAll() {
        releaseWakeLock()
        releaseWifiLock()
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        try {
            val lock = wakeLock ?: run {
                val powerManager = appContext.getSystemService(PowerManager::class.java) ?: return
                powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    WAKE_LOCK_TAG
                ).apply {
                    setReferenceCounted(false)
                }.also { wakeLock = it }
            }
            if (!lock.isHeld) {
                lock.acquire()
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        } catch (_: Throwable) {
        } finally {
            wakeLock = null
        }
    }

    private fun acquireWifiLock() {
        try {
            val lock = wifiLock ?: run {
                val wifiManager =
                    appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                        ?: return
                wifiManager.createWifiLock(resolveWifiLockMode(), WIFI_LOCK_TAG).apply {
                    setReferenceCounted(false)
                }.also { wifiLock = it }
            }
            if (!lock.isHeld) {
                lock.acquire()
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseWifiLock() {
        try {
            wifiLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        } catch (_: Throwable) {
        } finally {
            wifiLock = null
        }
    }

    private fun resolveWifiLockMode(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            legacyHighPerfWifiMode()
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyHighPerfWifiMode(): Int = WifiManager.WIFI_MODE_FULL_HIGH_PERF

    companion object {
        private const val WAKE_LOCK_TAG = "DroidExit::CoreWakeLock"
        private const val WIFI_LOCK_TAG = "DroidExit::CoreWifiLock"
    }
}
