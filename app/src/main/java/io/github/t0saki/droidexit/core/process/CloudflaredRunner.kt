package io.github.t0saki.droidexit.core.process

import android.content.Context
import io.github.t0saki.droidexit.core.model.CfState
import io.github.t0saki.droidexit.core.model.CfTransportProtocol
import io.github.t0saki.droidexit.core.model.CfTunnelMode
import io.github.t0saki.droidexit.core.model.CloudflareConfig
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

class CloudflaredRunner(
    private val context: Context,
    private val onLog: (String) -> Unit,
    private val onStateChanged: (CfState, String?) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var currentProcess: Process? = null
    private var supervisorJob: Job? = null

    fun locateBinary(): File {
        return File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
    }

    fun start(config: CloudflareConfig) {
        if (!config.enabled) {
            onStateChanged(CfState.DISABLED, null)
            return
        }
        if (!running.compareAndSet(false, true)) return

        if (config.mode == CfTunnelMode.NAMED_TOKEN && config.tunnelToken.isBlank()) {
            running.set(false)
            onLog("Cloudflare Tunnel 已选择 Token 模式但未填写 Tunnel Token，跳过启动")
            onStateChanged(CfState.ERROR, null)
            return
        }

        val binary = locateBinary()
        if (!binary.exists()) {
            running.set(false)
            onLog("未找到 cloudflared 二进制文件: ${binary.absolutePath}")
            onStateChanged(CfState.ERROR, null)
            return
        }
        runCatching { binary.setExecutable(true) }

        val runtimeDir = File(context.filesDir, "runtime").apply { mkdirs() }
        val initialHost = if (config.mode == CfTunnelMode.NAMED_TOKEN) {
            sanitizePublicHostname(config.publicHostname)
        } else {
            null
        }

        onStateChanged(CfState.STARTING, initialHost)

        supervisorJob = scope.launch {
            var backoffMs = INITIAL_BACKOFF_MS
            var consecutiveQuickFailures = 0

            while (isActive && running.get()) {
                val startedAt = System.currentTimeMillis()
                val exitCode = runOnce(binary, runtimeDir, config)
                if (!running.get() || !isActive) break

                val aliveMs = System.currentTimeMillis() - startedAt
                if (aliveMs >= STABLE_RUN_THRESHOLD_MS) {
                    backoffMs = INITIAL_BACKOFF_MS
                    consecutiveQuickFailures = 0
                } else {
                    consecutiveQuickFailures++
                }

                if (consecutiveQuickFailures >= MAX_QUICK_FAILURES) {
                    onLog("cloudflared 连续启动失败 (exit=$exitCode)，请检查网络或 Tunnel Token 配置")
                    onStateChanged(CfState.ERROR, null)
                    running.set(false)
                    break
                }

                val retainedHost = if (config.mode == CfTunnelMode.NAMED_TOKEN) {
                    sanitizePublicHostname(config.publicHostname)
                } else {
                    null
                }
                onStateChanged(CfState.RECONNECTING, retainedHost)
                onLog("cloudflared 进程已退出 (exit=$exitCode)，将在 ${backoffMs}ms 后重连...")
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
            }
        }
    }

    private fun runOnce(binary: File, runtimeDir: File, config: CloudflareConfig): Int {
        val args = buildCommandArgs(binary.absolutePath, config)
        val pb = ProcessBuilder(args).apply {
            directory(runtimeDir)
            redirectErrorStream(true)
            environment()["HOME"] = context.filesDir.absolutePath
            environment()["TMPDIR"] = context.cacheDir.absolutePath
            environment()["GODEBUG"] = "netdns=cgo"
        }

        val proc = try {
            pb.start()
        } catch (e: Exception) {
            onLog("无法启动 cloudflared 进程: ${e.message}")
            onStateChanged(CfState.ERROR, null)
            return -1
        }

        currentProcess = proc
        var discoveredHost: String? = if (config.mode == CfTunnelMode.NAMED_TOKEN) {
            sanitizePublicHostname(config.publicHostname)
        } else {
            null
        }

        onStateChanged(CfState.STARTING, discoveredHost)
        onLog("cloudflared 已启动 (${config.mode.name}, protocol=${protocolFlag(config.protocol)})...")

        try {
            BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    val cleaned = SingBoxRunner.stripAnsi(line).trim()
                    if (cleaned.isEmpty()) continue
                    onLog(cleaned)

                    when (config.mode) {
                        CfTunnelMode.QUICK_TUNNEL -> {
                            val quickHost = extractQuickTunnelHost(cleaned)
                            if (quickHost != null) {
                                discoveredHost = quickHost
                                onStateChanged(CfState.CONNECTED, quickHost)
                            } else if (isFatalTokenOrAuthError(cleaned)) {
                                onStateChanged(CfState.ERROR, discoveredHost)
                            } else if (cleaned.contains("Registered tunnel connection", ignoreCase = true) &&
                                discoveredHost != null
                            ) {
                                onStateChanged(CfState.CONNECTED, discoveredHost)
                            }
                        }

                        CfTunnelMode.NAMED_TOKEN -> {
                            if (cleaned.contains("Registered tunnel connection", ignoreCase = true)) {
                                onStateChanged(CfState.CONNECTED, discoveredHost)
                            } else if (isFatalTokenOrAuthError(cleaned)) {
                                onStateChanged(CfState.ERROR, discoveredHost)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Stream closed during shutdown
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
        const val BINARY_NAME = "libcloudflared.so"
        private const val INITIAL_BACKOFF_MS = 1_500L
        private const val MAX_BACKOFF_MS = 20_000L
        private const val STABLE_RUN_THRESHOLD_MS = 5_000L
        private const val MAX_QUICK_FAILURES = 5

        private val quickTunnelRegex =
            Regex("https://([a-zA-Z0-9-]+\\.trycloudflare\\.com)", RegexOption.IGNORE_CASE)

        fun protocolFlag(protocol: CfTransportProtocol): String {
            return when (protocol) {
                CfTransportProtocol.HTTP2 -> "http2"
                CfTransportProtocol.QUIC -> "quic"
                CfTransportProtocol.AUTO -> "auto"
            }
        }

        fun buildCommandArgs(binaryPath: String, config: CloudflareConfig): List<String> {
            val proto = protocolFlag(config.protocol)
            return when (config.mode) {
                CfTunnelMode.QUICK_TUNNEL -> listOf(
                    binaryPath,
                    "tunnel",
                    "--no-autoupdate",
                    "--protocol",
                    proto,
                    "--url",
                    "http://127.0.0.1:${config.localLoopbackPort}"
                )

                CfTunnelMode.NAMED_TOKEN -> listOf(
                    binaryPath,
                    "tunnel",
                    "--no-autoupdate",
                    "--protocol",
                    proto,
                    "run",
                    "--token",
                    config.tunnelToken.trim()
                )
            }
        }

        fun extractQuickTunnelHost(line: String): String? {
            val match = quickTunnelRegex.find(line) ?: return null
            return match.groupValues.getOrNull(1)?.lowercase()?.takeIf { it.isNotBlank() }
        }

        fun sanitizePublicHostname(raw: String): String? {
            return raw.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
                .ifBlank { null }
        }

        internal fun isFatalTokenOrAuthError(line: String): Boolean {
            val lower = line.lowercase()
            return lower.contains("provided tunnel token is not valid") ||
                lower.contains("invalid tunnel secret") ||
                lower.contains("failed to parse token") ||
                lower.contains("unauthorized")
        }
    }
}
