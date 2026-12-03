package io.github.t0saki.droidexit.core.process

import android.content.Context
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.FrpState
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FrpcRunner(
    private val context: Context,
    private val onLog: (String) -> Unit,
    private val onStateChanged: (FrpState) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var currentProcess: Process? = null
    private var supervisorJob: Job? = null

    fun locateBinary(): File {
        return File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
    }

    fun start(config: AppConfig) {
        if (!config.frpc.enabled) {
            onStateChanged(FrpState.DISABLED)
            return
        }
        if (!running.compareAndSet(false, true)) return

        val frpc = config.frpc
        if (!frpc.useCustomToml && frpc.serverAddr.isBlank()) {
            running.set(false)
            onLog("frpc 未配置服务器地址 (serverAddr)，跳过启动")
            onStateChanged(FrpState.ERROR)
            return
        }
        if (frpc.useCustomToml && frpc.customToml.isBlank()) {
            running.set(false)
            onLog("frpc 已开启自定义 TOML 但内容为空，跳过启动")
            onStateChanged(FrpState.ERROR)
            return
        }

        val binary = locateBinary()
        if (!binary.exists()) {
            running.set(false)
            onLog("未找到 frpc 二进制文件: ${binary.absolutePath}")
            onStateChanged(FrpState.ERROR)
            return
        }
        runCatching { binary.setExecutable(true) }

        val runtimeDir = File(context.filesDir, "runtime").apply { mkdirs() }
        val configFile = File(runtimeDir, "frpc.toml")
        val tomlContent = buildConfigToml(config)
        configFile.writeText(tomlContent, StandardCharsets.UTF_8)

        onStateChanged(FrpState.CONNECTING)

        supervisorJob = scope.launch {
            var backoffMs = INITIAL_BACKOFF_MS
            var consecutiveQuickFailures = 0

            while (isActive && running.get()) {
                val startedAt = System.currentTimeMillis()
                val exitCode = runOnce(binary, runtimeDir, configFile)
                if (!running.get() || !isActive) break

                val aliveMs = System.currentTimeMillis() - startedAt
                if (aliveMs >= STABLE_RUN_THRESHOLD_MS) {
                    backoffMs = INITIAL_BACKOFF_MS
                    consecutiveQuickFailures = 0
                } else {
                    consecutiveQuickFailures++
                }

                if (consecutiveQuickFailures >= MAX_QUICK_FAILURES) {
                    onLog("frpc 连续启动失败 (exit=$exitCode)，请检查 frpc 配置或自定义 TOML 语法")
                    onStateChanged(FrpState.ERROR)
                    running.set(false)
                    break
                }

                onStateChanged(FrpState.RECONNECTING)
                onLog("frpc 进程已退出 (exit=$exitCode)，将在 ${backoffMs}ms 后重连...")
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
            }
        }
    }

    private fun runOnce(binary: File, runtimeDir: File, configFile: File): Int {
        val pb = ProcessBuilder(
            binary.absolutePath,
            "-c",
            configFile.absolutePath
        ).apply {
            directory(runtimeDir)
            redirectErrorStream(true)
            environment()["HOME"] = runtimeDir.absolutePath
            environment()["TMPDIR"] = context.cacheDir.absolutePath
        }

        val proc = try {
            pb.start()
        } catch (e: Exception) {
            onLog("无法启动 frpc 进程: ${e.message}")
            onStateChanged(FrpState.ERROR)
            return -1
        }

        currentProcess = proc
        onStateChanged(FrpState.CONNECTING)
        onLog("frpc 已启动，正在连接服务器...")

        try {
            BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    val cleaned = SingBoxRunner.stripAnsi(line).trim()
                    if (cleaned.isNotEmpty()) {
                        onLog(cleaned)
                        parseFrpcLogState(cleaned)?.let { newState ->
                            onStateChanged(newState)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Stream closed on stop
        }

        return try {
            proc.waitFor()
        } catch (_: InterruptedException) {
            destroyProcess(proc)
            -1
        } finally {
            if (currentProcess === proc) {
                currentProcess = null
            }
        }
    }

    fun stop() {
        running.set(false)
        supervisorJob?.cancel()
        supervisorJob = null
        currentProcess?.let { destroyProcess(it) }
        currentProcess = null
        scope.cancel()
    }

    private fun destroyProcess(process: Process) {
        runCatching {
            process.destroy()
            if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
            }
        }
    }

    companion object {
        const val BINARY_NAME = "libfrpc.so"
        private const val INITIAL_BACKOFF_MS = 1_500L
        private const val MAX_BACKOFF_MS = 20_000L
        private const val STABLE_RUN_THRESHOLD_MS = 5_000L
        private const val MAX_QUICK_FAILURES = 5

        fun parseFrpcLogState(line: String): FrpState? {
            val lower = line.lowercase()
            return when {
                lower.contains("login to server success") ||
                    lower.contains("start proxy success") -> FrpState.CONNECTED
                lower.contains("try to reconnect to server") ||
                    lower.contains("connect to server error") ||
                    lower.contains("login to server failed") ||
                    lower.contains("control writer is closing") ||
                    lower.contains("eof") -> FrpState.RECONNECTING
                lower.contains("parse conf error") ||
                    lower.contains("proxy") && lower.contains("already exists") -> FrpState.ERROR
                else -> null
            }
        }

        fun buildConfigToml(config: AppConfig): String {
            val frpc = config.frpc
            if (frpc.useCustomToml) {
                return frpc.customToml.trim() + "\n"
            }

            val dns = frpc.dnsServer.trim().ifEmpty { "223.5.5.5" }
            val localTargetIp = when (val bind = config.bindAddress.trim()) {
                "", "0.0.0.0", "::", "[::]" -> "127.0.0.1"
                else -> bind
            }
            val prefix = sanitizeProxyPrefix(config.nodeRemark)

            return buildString {
                appendLine("# Generated by DroidExit (frp v0.61+ TOML format)")
                appendLine("serverAddr = \"${escapeToml(frpc.serverAddr.trim())}\"")
                appendLine("serverPort = ${frpc.serverPort}")
                appendLine("loginFailExit = false")
                appendLine("dnsServer = \"${escapeToml(dns)}\"")
                appendLine()
                appendLine("log.to = \"console\"")
                appendLine("log.level = \"info\"")
                appendLine("log.disablePrintColor = true")
                appendLine()
                if (frpc.authToken.isNotBlank()) {
                    appendLine("auth.method = \"token\"")
                    appendLine("auth.token = \"${escapeToml(frpc.authToken)}\"")
                    appendLine()
                }
                appendLine("transport.protocol = \"tcp\"")
                appendLine("transport.tls.enable = ${frpc.tlsEnable}")

                if (frpc.exposeVless && config.vless.enabled) {
                    appendLine()
                    appendLine("[[proxies]]")
                    appendLine("name = \"${escapeToml("$prefix-vless")}\"")
                    appendLine("type = \"tcp\"")
                    appendLine("localIP = \"${escapeToml(localTargetIp)}\"")
                    appendLine("localPort = ${config.vless.port}")
                    appendLine("remotePort = ${frpc.remoteVlessPort}")
                }

                if (frpc.exposeSocks && config.socks.enabled) {
                    appendLine()
                    appendLine("[[proxies]]")
                    appendLine("name = \"${escapeToml("$prefix-socks5")}\"")
                    appendLine("type = \"tcp\"")
                    appendLine("localIP = \"${escapeToml(localTargetIp)}\"")
                    appendLine("localPort = ${config.socks.port}")
                    appendLine("remotePort = ${frpc.remoteSocksPort}")
                }

                if (frpc.exposeHttp && config.http.enabled) {
                    appendLine()
                    appendLine("[[proxies]]")
                    appendLine("name = \"${escapeToml("$prefix-http")}\"")
                    appendLine("type = \"tcp\"")
                    appendLine("localIP = \"${escapeToml(localTargetIp)}\"")
                    appendLine("localPort = ${config.http.port}")
                    appendLine("remotePort = ${frpc.remoteHttpPort}")
                }
            }
        }

        private fun sanitizeProxyPrefix(remark: String): String {
            val cleaned = remark.trim()
                .lowercase()
                .replace(Regex("[^a-z0-9_-]+"), "-")
                .trim('-')
            return cleaned.ifEmpty { "droidexit" }
        }

        private fun escapeToml(value: String): String {
            return buildString(value.length) {
                for (ch in value) {
                    when (ch) {
                        '\\' -> append("\\\\")
                        '"' -> append("\\\"")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> append(ch)
                    }
                }
            }
        }
    }
}
