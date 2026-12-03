package io.github.t0saki.droidexit.core.storage

import android.content.Context
import android.content.SharedPreferences
import io.github.t0saki.droidexit.core.model.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object ConfigRepository {
    private const val PREFS_NAME = "droidexit_prefs"
    private const val KEY_APP_CONFIG = "app_config_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val mutex = Mutex()

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _configFlow = MutableStateFlow(AppConfig())
    val configFlow: StateFlow<AppConfig> = _configFlow.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val appContext = context.applicationContext ?: context
        val sharedPrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sharedPrefs

        val raw = sharedPrefs.getString(KEY_APP_CONFIG, null)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { json.decodeFromString<AppConfig>(raw) }.getOrNull()
            if (parsed != null) {
                _configFlow.value = parsed
                return
            }
        }

        val initial = _configFlow.value
        val encoded = runCatching { json.encodeToString(initial) }.getOrNull()
        if (encoded != null) {
            sharedPrefs.edit().putString(KEY_APP_CONFIG, encoded).apply()
        }
    }

    fun currentConfig(): AppConfig = _configFlow.value

    suspend fun updateConfig(transform: (AppConfig) -> AppConfig) {
        mutex.withLock {
            val updated = transform(_configFlow.value)
            _configFlow.value = updated
            val sharedPrefs = prefs
            if (sharedPrefs != null) {
                withContext(Dispatchers.IO) {
                    val encoded = json.encodeToString(updated)
                    sharedPrefs.edit().putString(KEY_APP_CONFIG, encoded).apply()
                }
            }
        }
    }
}
