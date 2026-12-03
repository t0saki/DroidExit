package io.github.t0saki.droidexit.core.network

import android.net.Network
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Fast local loopback SOCKS5 server (`127.0.0.1:<ephemeralPort>`) supporting RFC 1928
 * `CONNECT` (TCP) and `UDP ASSOCIATE` (UDP relay), binding every outbound Socket and
 * DatagramSocket via `selectedNetwork.bindSocket(...)` and resolving hostnames via
 * `selectedNetwork.getAllByName(...)`.
 */
class NetworkBoundSocksBridge(
    initialNetwork: Network,
    private val onLog: (String) -> Unit = {}
) {
    private val networkRef = AtomicReference<Network?>(initialNetwork)
    private val running = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    val port: Int
        get() = serverSocket?.localPort ?: -1

    fun updateNetwork(network: Network?) {
        networkRef.set(network)
    }

    fun start(): Int {
        if (!running.compareAndSet(false, true)) {
            return port
        }
        val loopback = InetAddress.getByName("127.0.0.1")
        val srv = ServerSocket(0, 256, loopback)
        srv.reuseAddress = true
        serverSocket = srv
        val boundPort = srv.localPort

        acceptJob = scope.launch {
            while (isActive && running.get()) {
                val client = try {
                    srv.accept()
                } catch (_: Exception) {
                    if (!running.get()) break
                    continue
                }
                launch {
                    handleClient(client)
                }
            }
        }
        return boundPort
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope.cancel()
    }

    private suspend fun handleClient(client: Socket) {
        try {
            client.tcpNoDelay = true
            client.soTimeout = 30_000
            val input = DataInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val ver = input.read()
            if (ver != SOCKS_VERSION_5) {
                client.close()
                return
            }
            val nMethods = input.read()
            if (nMethods <= 0) {
                client.close()
                return
            }
            val methods = ByteArray(nMethods)
            input.readFully(methods)

            // Reply NO AUTHENTICATION REQUIRED (0x00)
            output.write(byteArrayOf(SOCKS_VERSION_5.toByte(), 0x00))
            output.flush()

            // Read SOCKS5 request header: VER, CMD, RSV, ATYP
            val reqVer = input.read()
            val cmd = input.read()
            input.read() // RSV
            val atyp = input.read()
            if (reqVer != SOCKS_VERSION_5 || cmd < 0 || atyp < 0) {
                client.close()
                return
            }

            val targetHost = readTargetAddress(input, atyp)
            if (targetHost == null) {
                sendReply(output, REP_ADDRESS_TYPE_NOT_SUPPORTED)
                client.close()
                return
            }
            val portHi = input.read()
            val portLo = input.read()
            if (portHi < 0 || portLo < 0) {
                client.close()
                return
            }
            val targetPort = ((portHi and 0xFF) shl 8) or (portLo and 0xFF)

            // Clear handshake read timeout once tunnel phase starts
            client.soTimeout = 0

            when (cmd) {
                CMD_CONNECT -> handleTcpConnect(client, input, output, targetHost, targetPort)
                CMD_UDP_ASSOCIATE -> handleUdpAssociate(client, input, output)
                else -> {
                    sendReply(output, REP_COMMAND_NOT_SUPPORTED)
                    client.close()
                }
            }
        } catch (_: EOFException) {
            runCatching { client.close() }
        } catch (_: Exception) {
            runCatching { client.close() }
        }
    }

    private sealed interface TargetHost {
        data class Literal(val address: InetAddress) : TargetHost
        data class Domain(val host: String) : TargetHost
    }

    private fun readTargetAddress(input: DataInputStream, atyp: Int): TargetHost? {
        return when (atyp) {
            ATYP_IPV4 -> {
                val raw = ByteArray(4)
                input.readFully(raw)
                TargetHost.Literal(InetAddress.getByAddress(raw))
            }
            ATYP_DOMAIN -> {
                val len = input.read()
                if (len <= 0) return null
                val raw = ByteArray(len)
                input.readFully(raw)
                TargetHost.Domain(String(raw, StandardCharsets.UTF_8))
            }
            ATYP_IPV6 -> {
                val raw = ByteArray(16)
                input.readFully(raw)
                TargetHost.Literal(InetAddress.getByAddress(raw))
            }
            else -> null
        }
    }

    private fun resolveCandidates(network: Network, target: TargetHost): List<InetAddress> {
        return when (target) {
            is TargetHost.Literal -> listOf(target.address)
            is TargetHost.Domain -> {
                val all = network.getAllByName(target.host)
                // Prefer IPv4 first when dual-stack, falling back to IPv6 seamlessly
                all.sortedBy { if (it is Inet4Address) 0 else 1 }
            }
        }
    }

    private suspend fun handleTcpConnect(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        targetHost: TargetHost,
        targetPort: Int
    ) {
        val network = networkRef.get()
        if (network == null) {
            sendReply(clientOut, REP_NETWORK_UNREACHABLE)
            client.close()
            return
        }

        val candidates = try {
            resolveCandidates(network, targetHost)
        } catch (e: Exception) {
            onLog("DNS 解析失败 ($targetHost): ${e.message}")
            sendReply(clientOut, REP_HOST_UNREACHABLE)
            client.close()
            return
        }

        if (candidates.isEmpty()) {
            sendReply(clientOut, REP_HOST_UNREACHABLE)
            client.close()
            return
        }

        var outbound: Socket? = null
        var lastError: Exception? = null
        for (addr in candidates) {
            val candidateSocket = Socket()
            try {
                candidateSocket.tcpNoDelay = true
                network.bindSocket(candidateSocket)
                candidateSocket.connect(InetSocketAddress(addr, targetPort), CONNECT_TIMEOUT_MS)
                outbound = candidateSocket
                break
            } catch (e: Exception) {
                lastError = e
                runCatching { candidateSocket.close() }
            }
        }

        val remote = outbound
        if (remote == null) {
            onLog("出口 TCP 连接失败 ($targetHost:$targetPort): ${lastError?.message}")
            sendReply(clientOut, REP_HOST_UNREACHABLE)
            client.close()
            return
        }

        try {
            sendReply(clientOut, REP_SUCCEEDED, InetAddress.getByName("127.0.0.1"), remote.localPort.coerceAtLeast(0))
            val remoteIn = remote.getInputStream()
            val remoteOut = remote.getOutputStream()

            val upstreamJob = scope.launch {
                pipeStream(clientIn, remoteOut)
                runCatching { remote.shutdownOutput() }
            }
            val downstreamJob = scope.launch {
                pipeStream(remoteIn, clientOut)
                runCatching { client.shutdownOutput() }
            }

            upstreamJob.join()
            downstreamJob.join()
        } finally {
            runCatching { remote.close() }
            runCatching { client.close() }
        }
    }

    private suspend fun handleUdpAssociate(
        controlClient: Socket,
        controlIn: InputStream,
        controlOut: OutputStream
    ) {
        val initialNet = networkRef.get()
        if (initialNet == null) {
            sendReply(controlOut, REP_NETWORK_UNREACHABLE)
            controlClient.close()
            return
        }

        val localRelay = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val remoteSocket = DatagramSocket()
        try {
            initialNet.bindSocket(remoteSocket)
        } catch (e: Exception) {
            onLog("UDP Socket 绑定出口网络失败: ${e.message}")
            runCatching { localRelay.close() }
            runCatching { remoteSocket.close() }
            sendReply(controlOut, REP_GENERAL_FAILURE)
            controlClient.close()
            return
        }

        val clientUdpEndpoint = AtomicReference<SocketAddress?>(null)

        try {
            sendReply(
                controlOut,
                REP_SUCCEEDED,
                InetAddress.getByName("127.0.0.1"),
                localRelay.localPort
            )

            val txJob = scope.launch {
                val buf = ByteArray(MAX_UDP_PACKET_SIZE)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        localRelay.receive(pkt)
                    } catch (_: Exception) {
                        break
                    }
                    clientUdpEndpoint.set(pkt.socketAddress)
                    forwardUdpToRemote(pkt.data, pkt.offset, pkt.length, remoteSocket)
                }
            }

            val rxJob = scope.launch {
                val buf = ByteArray(MAX_UDP_PACKET_SIZE)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        remoteSocket.receive(pkt)
                    } catch (_: Exception) {
                        break
                    }
                    val clientAddr = clientUdpEndpoint.get() ?: continue
                    forwardUdpToClient(pkt, clientAddr, localRelay)
                }
            }

            // RFC 1928: UDP association terminates when TCP control socket closes
            val drain = ByteArray(64)
            while (running.get()) {
                val n = try {
                    controlIn.read(drain)
                } catch (_: Exception) {
                    -1
                }
                if (n < 0) break
            }

            txJob.cancel()
            rxJob.cancel()
        } finally {
            runCatching { localRelay.close() }
            runCatching { remoteSocket.close() }
            runCatching { controlClient.close() }
        }
    }

    private fun forwardUdpToRemote(
        data: ByteArray,
        offset: Int,
        length: Int,
        remoteSocket: DatagramSocket
    ) {
        if (length < 10) return
        val frag = data[offset + 2].toInt() and 0xFF
        if (frag != 0) return // Drop fragmented UDP frames per RFC 1928

        val atyp = data[offset + 3].toInt() and 0xFF
        var cursor = offset + 4
        val end = offset + length
        val network = networkRef.get() ?: return

        val destAddr: InetAddress = when (atyp) {
            ATYP_IPV4 -> {
                if (cursor + 6 > end) return
                val raw = data.copyOfRange(cursor, cursor + 4)
                cursor += 4
                runCatching { InetAddress.getByAddress(raw) }.getOrNull() ?: return
            }
            ATYP_DOMAIN -> {
                if (cursor + 1 > end) return
                val domainLen = data[cursor].toInt() and 0xFF
                cursor += 1
                if (cursor + domainLen + 2 > end) return
                val domain = String(data, cursor, domainLen, StandardCharsets.UTF_8)
                cursor += domainLen
                runCatching {
                    network.getAllByName(domain)
                        .sortedBy { if (it is Inet4Address) 0 else 1 }
                        .firstOrNull()
                }.getOrNull() ?: return
            }
            ATYP_IPV6 -> {
                if (cursor + 18 > end) return
                val raw = data.copyOfRange(cursor, cursor + 16)
                cursor += 16
                runCatching { InetAddress.getByAddress(raw) }.getOrNull() ?: return
            }
            else -> return
        }

        val destPort = ((data[cursor].toInt() and 0xFF) shl 8) or (data[cursor + 1].toInt() and 0xFF)
        cursor += 2
        val payloadLen = end - cursor
        if (payloadLen < 0) return

        runCatching {
            val outPkt = DatagramPacket(data, cursor, payloadLen, destAddr, destPort)
            remoteSocket.send(outPkt)
        }
    }

    private fun forwardUdpToClient(
        remotePacket: DatagramPacket,
        clientSocketAddress: SocketAddress,
        localRelay: DatagramSocket
    ) {
        val srcAddr = remotePacket.address ?: return
        val rawAddr = srcAddr.address ?: return
        val atyp = if (rawAddr.size == 4) ATYP_IPV4 else ATYP_IPV6
        val headerLen = 4 + rawAddr.size + 2
        val totalLen = headerLen + remotePacket.length
        val wrapped = ByteArray(totalLen)

        wrapped[0] = 0x00
        wrapped[1] = 0x00
        wrapped[2] = 0x00 // FRAG = 0
        wrapped[3] = atyp.toByte()
        System.arraycopy(rawAddr, 0, wrapped, 4, rawAddr.size)
        val portOffset = 4 + rawAddr.size
        val srcPort = remotePacket.port
        wrapped[portOffset] = ((srcPort ushr 8) and 0xFF).toByte()
        wrapped[portOffset + 1] = (srcPort and 0xFF).toByte()
        System.arraycopy(
            remotePacket.data,
            remotePacket.offset,
            wrapped,
            headerLen,
            remotePacket.length
        )

        runCatching {
            val reply = DatagramPacket(wrapped, 0, totalLen, clientSocketAddress)
            localRelay.send(reply)
        }
    }

    private fun pipeStream(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        try {
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) {
                    output.write(buffer, 0, read)
                    output.flush()
                }
            }
        } catch (_: Exception) {
            // Stream closed
        }
    }

    private fun sendReply(
        output: OutputStream,
        replyCode: Int,
        bindAddress: InetAddress = InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0)),
        bindPort: Int = 0
    ) {
        val rawAddr = bindAddress.address
        val atyp = if (rawAddr.size == 16) ATYP_IPV6 else ATYP_IPV4
        val resp = ByteArray(4 + rawAddr.size + 2)
        resp[0] = SOCKS_VERSION_5.toByte()
        resp[1] = replyCode.toByte()
        resp[2] = 0x00
        resp[3] = atyp.toByte()
        System.arraycopy(rawAddr, 0, resp, 4, rawAddr.size)
        val pOff = 4 + rawAddr.size
        resp[pOff] = ((bindPort ushr 8) and 0xFF).toByte()
        resp[pOff + 1] = (bindPort and 0xFF).toByte()
        runCatching {
            output.write(resp)
            output.flush()
        }
    }

    companion object {
        private const val SOCKS_VERSION_5 = 0x05
        private const val CMD_CONNECT = 0x01
        private const val CMD_UDP_ASSOCIATE = 0x03

        private const val ATYP_IPV4 = 0x01
        private const val ATYP_DOMAIN = 0x03
        private const val ATYP_IPV6 = 0x04

        private const val REP_SUCCEEDED = 0x00
        private const val REP_GENERAL_FAILURE = 0x01
        private const val REP_NETWORK_UNREACHABLE = 0x03
        private const val REP_HOST_UNREACHABLE = 0x04
        private const val REP_COMMAND_NOT_SUPPORTED = 0x07
        private const val REP_ADDRESS_TYPE_NOT_SUPPORTED = 0x08

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val MAX_UDP_PACKET_SIZE = 65_507
    }
}
