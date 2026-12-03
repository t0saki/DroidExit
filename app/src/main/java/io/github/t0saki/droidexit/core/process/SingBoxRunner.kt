package io.github.t0saki.droidexit.core.process

import android.content.Context
import io.github.t0saki.droidexit.core.model.AppConfig
import io.github.t0saki.droidexit.core.model.EngineState
import io.github.t0saki.droidexit.core.share.ShareLinkGenerator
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SingBoxRunner(
    private val context: Context,
    private val onLog: (String) -> Unit,
    private val onStateChanged: (EngineState, String?) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var currentProcess: Process? = null
    private var supervisorJob: Job? = null

    fun locateBinary(): File {
        return File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
    }

    fun start(
        config: AppConfig,
        socksBridgePort: Int?,
        dnsServers: List<String>
    ) {
        if (!running.compareAndSet(false, true)) return

        val binary = locateBinary()
        if (!binary.exists()) {
            running.set(false)
            val msg = "未找到核心二进制文件: ${binary.absolutePath}"
            onLog(msg)
            onStateChanged(EngineState.ERROR, msg)
            return
        }
        runCatching { binary.setExecutable(true) }

        val runtimeDir = File(context.filesDir, "runtime").apply { mkdirs() }
        val configFile = File(runtimeDir, "sing-box.json")
        val configContent = try {
            buildConfigJson(config, socksBridgePort, dnsServers)
        } catch (e: Exception) {
            running.set(false)
            val msg = "生成 sing-box 配置失败: ${e.message}"
            onLog(msg)
            onStateChanged(EngineState.ERROR, msg)
            return
        }
        configFile.writeText(configContent, StandardCharsets.UTF_8)

        supervisorJob = scope.launch {
            var consecutiveQuickFailures = 0
            var backoffMs = INITIAL_BACKOFF_MS

            while (isActive && running.get()) {
                val startedAt = System.currentTimeMillis()
                val exitCode = runOnce(binary, runtimeDir, configFile)
                if (!running.get() || !isActive) break

                val aliveDuration = System.currentTimeMillis() - startedAt
                if (aliveDuration >= STABLE_RUN_THRESHOLD_MS) {
                    consecutiveQuickFailures = 0
                    backoffMs = INITIAL_BACKOFF_MS
                } else {
                    consecutiveQuickFailures++
                }

                if (consecutiveQuickFailures >= MAX_QUICK_FAILURES) {
                    val errMsg = "sing-box 连续启动失败 (exit=$exitCode)，请检查端口占用或 Reality 密钥配置"
                    onLog(errMsg)
                    running.set(false)
                    onStateChanged(EngineState.ERROR, errMsg)
                    break
                }

                onLog("sing-box 进程异常退出 (exit=$exitCode)，将在 ${backoffMs}ms 后自动重启...")
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
            }
        }
    }

    private fun runOnce(binary: File, runtimeDir: File, configFile: File): Int {
        val pb = ProcessBuilder(
            binary.absolutePath,
            "run",
            "-c",
            configFile.absolutePath,
            "-D",
            runtimeDir.absolutePath
        ).apply {
            directory(runtimeDir)
            redirectErrorStream(true)
            environment()["HOME"] = runtimeDir.absolutePath
            environment()["TMPDIR"] = context.cacheDir.absolutePath
            environment()["DISABLE_COLOR"] = "1"
        }

        val proc = try {
            pb.start()
        } catch (e: Exception) {
            onLog("无法启动 sing-box 进程: ${e.message}")
            return -1
        }

        currentProcess = proc
        onStateChanged(EngineState.RUNNING, null)
        onLog("sing-box 已启动 (PID=${getProcessIdSafe(proc)})")

        try {
            BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    val cleaned = stripAnsi(line).trim()
                    if (cleaned.isNotEmpty()) {
                        onLog(cleaned)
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
        const val BINARY_NAME = "libsingbox.so"
        private const val INITIAL_BACKOFF_MS = 1_000L
        private const val MAX_BACKOFF_MS = 15_000L
        private const val STABLE_RUN_THRESHOLD_MS = 5_000L
        private const val MAX_QUICK_FAILURES = 4

        private val prettyJson = Json {
            prettyPrint = true
            encodeDefaults = true
        }

        private val ansiRegex = Regex("\u001B\\[[;\\d]*m")

        internal fun stripAnsi(input: String): String = input.replace(ansiRegex, "")

        private fun getProcessIdSafe(process: Process): String {
            return runCatching {
                val pidMethod = Process::class.java.getMethod("pid")
                pidMethod.invoke(process)?.toString() ?: "?"
            }.getOrElse { "?" }
        }

        suspend fun generateRealityKeypair(context: Context): Pair<String, String>? =
            withContext(Dispatchers.IO) {
                val binary = File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
                if (!binary.exists()) return@withContext null
                runCatching { binary.setExecutable(true) }

                runCatching {
                    val proc = ProcessBuilder(
                        binary.absolutePath,
                        "generate",
                        "reality-keypair"
                    ).apply {
                        redirectErrorStream(true)
                        environment()["TMPDIR"] = context.cacheDir.absolutePath
                    }.start()

                    val output = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                    val finished = proc.waitFor(8, TimeUnit.SECONDS)
                    if (!finished) {
                        proc.destroyForcibly()
                        return@runCatching null
                    }
                    parseRealityKeypairOutput(output)
                }.getOrNull()
            }

        fun parseRealityKeypairOutput(output: String): Pair<String, String>? {
            var privateKey: String? = null
            var publicKey: String? = null
            for (rawLine in output.lineSequence()) {
                val line = stripAnsi(rawLine).trim()
                when {
                    line.startsWith("PrivateKey:", ignoreCase = true) -> {
                        privateKey = line.substringAfter(':').trim()
                    }
                    line.startsWith("PublicKey:", ignoreCase = true) -> {
                        publicKey = line.substringAfter(':').trim()
                    }
                }
            }
            val priv = privateKey?.takeIf { it.isNotEmpty() } ?: return null
            val pub = publicKey?.takeIf { it.isNotEmpty() } ?: return null
            return priv to pub
        }

        fun buildConfigJson(
            config: AppConfig,
            socksBridgePort: Int?,
            dnsServers: List<String> = listOf("1.1.1.1", "8.8.8.8")
        ): String {
            val effectiveDns = dnsServers
                .map { it.trim().substringBefore('%') }
                .filter { it.isNotEmpty() }
                .distinct()
                .ifEmpty { listOf("1.1.1.1", "8.8.8.8") }

            val bindAddr = config.bindAddress.trim().removeSurrounding("[", "]").ifEmpty { "::" }
            val useSocksBridge = socksBridgePort != null && socksBridgePort > 0

            val root = buildJsonObject {
                put(
                    "log",
                    buildJsonObject {
                        put("disabled", false)
                        put("level", "info")
                        put("timestamp", true)
                    }
                )

                put(
                    "dns",
                    buildJsonObject {
                        put(
                            "servers",
                            buildJsonArray {
                                effectiveDns.forEachIndexed { index, ip ->
                                    val formattedHost = if (ip.contains(":") && !ip.startsWith("[")) {
                                        "[$ip]"
                                    } else {
                                        ip
                                    }
                                    add(
                                        buildJsonObject {
                                            put("tag", "dns-$index")
                                            if (useSocksBridge) {
                                                put("address", "tcp://$formattedHost")
                                                put("detour", "exit-out")
                                            } else {
                                                put("address", "udp://$formattedHost")
                                            }
                                        }
                                    )
                                }
                            }
                        )
                        put("final", "dns-0")
                        put("strategy", "prefer_ipv4")
                    }
                )

                val inboundsList = mutableListOf<JsonElement>()
                if (config.vless.enabled) {
                    inboundsList.add(buildVlessInbound(config, bindAddr))
                }
                if (config.socks.enabled) {
                    inboundsList.add(buildSocksInbound(config, bindAddr))
                }
                if (config.http.enabled) {
                    inboundsList.add(buildHttpInbound(config, bindAddr))
                }
                if (config.cloudflare.enabled) {
                    inboundsList.add(buildCloudflareLoopbackInbound(config))
                }
                put("inbounds", JsonArray(inboundsList))

                put(
                    "outbounds",
                    buildJsonArray {
                        if (useSocksBridge) {
                            add(
                                buildJsonObject {
                                    put("type", "socks")
                                    put("tag", "exit-out")
                                    put("server", "127.0.0.1")
                                    put("server_port", socksBridgePort!!)
                                    put("version", "5")
                                }
                            )
                        } else {
                            add(
                                buildJsonObject {
                                    put("type", "direct")
                                    put("tag", "exit-out")
                                    put("domain_strategy", "prefer_ipv4")
                                }
                            )
                        }
                    }
                )

                put(
                    "route",
                    buildJsonObject {
                        if (config.socks.enabled && !config.socks.enableUdp) {
                            put(
                                "rules",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("inbound", JsonArray(listOf(JsonPrimitive("socks-in"))))
                                            put("network", JsonArray(listOf(JsonPrimitive("udp"))))
                                            put("action", "reject")
                                        }
                                    )
                                }
                            )
                        }
                        put("final", "exit-out")
                    }
                )
            }

            return prettyJson.encodeToString(JsonObject.serializer(), root)
        }

        private fun buildVlessInbound(config: AppConfig, bindAddr: String): JsonObject {
            val vless = config.vless
            val useReality = vless.realityEnabled && vless.realityPrivateKey.isNotBlank()
            val sni = vless.realityServerName.trim().ifEmpty { "www.microsoft.com" }

            return buildJsonObject {
                put("type", "vless")
                put("tag", "vless-in")
                put("listen", bindAddr)
                put("listen_port", vless.port)
                put(
                    "users",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("name", "droidexit")
                                put("uuid", vless.uuid.trim())
                                if (useReality) {
                                    put("flow", "xtls-rprx-vision")
                                }
                            }
                        )
                    }
                )

                if (useReality) {
                    put(
                        "tls",
                        buildJsonObject {
                            put("enabled", true)
                            put("server_name", sni)
                            put(
                                "reality",
                                buildJsonObject {
                                    put("enabled", true)
                                    put(
                                        "handshake",
                                        buildJsonObject {
                                            put("server", sni)
                                            put("server_port", 443)
                                        }
                                    )
                                    put("private_key", vless.realityPrivateKey.trim())
                                    put(
                                        "short_id",
                                        buildJsonArray {
                                            add(JsonPrimitive(vless.realityShortId.trim()))
                                        }
                                    )
                                }
                            )
                        }
                    )
                } else if (vless.wsEnabled) {
                    put(
                        "transport",
                        buildJsonObject {
                            put("type", "ws")
                            put("path", ShareLinkGenerator.normalizeWsPath(vless.wsPath))
                        }
                    )
                }
            }
        }

        private fun buildSocksInbound(config: AppConfig, bindAddr: String): JsonObject {
            val socks = config.socks
            return buildJsonObject {
                put("type", "socks")
                put("tag", "socks-in")
                put("listen", bindAddr)
                put("listen_port", socks.port)
                if (socks.username.isNotBlank()) {
                    put(
                        "users",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("username", socks.username)
                                    put("password", socks.password)
                                }
                            )
                        }
                    )
                }
            }
        }

        private fun buildHttpInbound(config: AppConfig, bindAddr: String): JsonObject {
            val http = config.http
            return buildJsonObject {
                put("type", "http")
                put("tag", "http-in")
                put("listen", bindAddr)
                put("listen_port", http.port)
                if (http.username.isNotBlank()) {
                    put(
                        "users",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("username", http.username)
                                    put("password", http.password)
                                }
                            )
                        }
                    )
                }
            }
        }

        private fun buildCloudflareLoopbackInbound(config: AppConfig): JsonObject {
            val cf = config.cloudflare
            return buildJsonObject {
                put("type", "vless")
                put("tag", "vless-cf-in")
                put("listen", "127.0.0.1")
                put("listen_port", cf.localLoopbackPort)
                put(
                    "users",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("name", "cloudflare")
                                put("uuid", config.vless.uuid.trim())
                            }
                        )
                    }
                )
                put(
                    "transport",
                    buildJsonObject {
                        put("type", "ws")
                        put("path", ShareLinkGenerator.normalizeWsPath(cf.wsPath))
                    }
                )
            }
        }
    }
}
