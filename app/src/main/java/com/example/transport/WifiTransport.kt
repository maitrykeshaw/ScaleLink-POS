package com.example.transport

import com.example.data.ConnectionStatus
import com.example.data.WifiMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList

class WifiTransport(private val scope: CoroutineScope) {

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    val incoming: SharedFlow<ByteArray> = _incoming.asSharedFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var activeJob: Job? = null
    private var tcpClientSocket: Socket? = null
    private var serverSocket: ServerSocket? = null
    private val serverClients = CopyOnWriteArrayList<Socket>()
    private var udpSocket: DatagramSocket? = null
    private var targetHost: String = "192.168.1.100"
    private var targetPort: Int = 8000
    private var broadcastEnabled: Boolean = false
    private var currentMode: WifiMode = WifiMode.TCP_CLIENT

    fun connect(
        mode: WifiMode,
        host: String,
        port: Int,
        broadcast: Boolean,
    ) {
        disconnect()
        if (port !in 1..65535) {
            _status.value = ConnectionStatus.Error("Port must be between 1 and 65535")
            return
        }

        currentMode = mode
        targetHost = host.trim()
        targetPort = port
        broadcastEnabled = broadcast

        when (mode) {
            WifiMode.TCP_CLIENT -> startTcpClient(targetHost, port)
            WifiMode.TCP_SERVER -> startTcpServer(port)
            WifiMode.UDP -> startUdp(targetHost, port, broadcast)
        }
    }

    private fun startTcpClient(host: String, port: Int) {
        if (host.isEmpty()) {
            _status.value = ConnectionStatus.Error("Enter target POS IP address")
            return
        }
        _status.value = ConnectionStatus.Connecting("$host:$port")
        activeJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = Socket()
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, port), 5000)
                tcpClientSocket = socket
                _status.value = ConnectionStatus.Connected("$host:$port", "TCP Client")
                _events.emit("Wi-Fi TCP connected to $host:$port")

                val input = socket.getInputStream()
                val buffer = ByteArray(1024)
                while (isActive && !socket.isClosed) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read > 0) {
                        _incoming.emit(buffer.copyOf(read))
                    }
                }
                if (isActive) {
                    _events.emit("TCP connection closed by $host:$port")
                    cleanupResources()
                    _status.value = ConnectionStatus.Disconnected
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to connect"
                _status.value = ConnectionStatus.Error("TCP Client failed: $msg")
                _events.emit("Wi-Fi TCP error: $msg")
                cleanupResources()
            }
        }
    }

    private fun startTcpServer(port: Int) {
        val localIp = getLocalIpv4Address() ?: "0.0.0.0"
        _status.value = ConnectionStatus.Connecting("Port $port")
        activeJob = scope.launch(Dispatchers.IO) {
            try {
                val server = ServerSocket()
                server.reuseAddress = true
                server.bind(InetSocketAddress(port))
                serverSocket = server
                _status.value = ConnectionStatus.Listening("$localIp:$port")
                _events.emit("TCP Server listening on $localIp:$port")

                while (isActive && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (e: IOException) {
                        break
                    }
                    client.tcpNoDelay = true
                    serverClients.add(client)
                    val remote = "${client.inetAddress.hostAddress}:${client.port}"
                    _status.value = ConnectionStatus.Connected(
                        endpoint = "$localIp:$port",
                        detail = "${serverClients.size} POS client(s)",
                    )
                    _events.emit("POS client connected: $remote")

                    launch(Dispatchers.IO) {
                        try {
                            val input = client.getInputStream()
                            val buffer = ByteArray(1024)
                            while (isActive && !client.isClosed) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                if (read > 0) {
                                    _incoming.emit(buffer.copyOf(read))
                                }
                            }
                        } catch (_: IOException) {
                        } finally {
                            serverClients.remove(client)
                            runCatching { client.close() }
                            _events.emit("POS client disconnected: $remote")
                            if (serverSocket?.isClosed == false) {
                                if (serverClients.isEmpty()) {
                                    _status.value = ConnectionStatus.Listening("$localIp:$port")
                                } else {
                                    _status.value = ConnectionStatus.Connected(
                                        endpoint = "$localIp:$port",
                                        detail = "${serverClients.size} POS client(s)",
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to start server"
                _status.value = ConnectionStatus.Error("TCP Server failed: $msg")
                _events.emit("Wi-Fi TCP Server error: $msg")
                cleanupResources()
            }
        }
    }

    private fun startUdp(host: String, port: Int, broadcast: Boolean) {
        if (!broadcast && host.isEmpty()) {
            _status.value = ConnectionStatus.Error("Enter target IP or enable Broadcast")
            return
        }
        val dest = if (broadcast) "255.255.255.255" else host
        _status.value = ConnectionStatus.Connecting("UDP $dest:$port")
        activeJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    this.broadcast = true
                    soTimeout = 1000
                    bind(InetSocketAddress(port))
                }
                udpSocket = socket
                val localIp = getLocalIpv4Address() ?: "0.0.0.0"
                _status.value = ConnectionStatus.Connected(
                    endpoint = "$dest:$port",
                    detail = "UDP listen $localIp:$port",
                )
                _events.emit("UDP ready → $dest:$port (listening on :$port)")

                val buffer = ByteArray(1024)
                val packet = DatagramPacket(buffer, buffer.size)
                while (isActive && !socket.isClosed) {
                    try {
                        socket.receive(packet)
                        if (packet.length > 0) {
                            val senderIp = packet.address?.hostAddress
                            if (senderIp != null && senderIp != localIp) {
                                _incoming.emit(packet.data.copyOf(packet.length))
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        // Normal polling timeout for cancellation check
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Fallback to ephemeral local port if target port is already bound
                try {
                    val socket = DatagramSocket().apply {
                        this.broadcast = true
                        soTimeout = 1000
                    }
                    udpSocket = socket
                    _status.value = ConnectionStatus.Connected(
                        endpoint = "$dest:$port",
                        detail = "UDP send-only (:${socket.localPort})",
                    )
                    _events.emit("UDP ready → $dest:$port (local :${socket.localPort})")
                } catch (inner: Exception) {
                    val msg = inner.message ?: e.message ?: "UDP error"
                    _status.value = ConnectionStatus.Error("UDP failed: $msg")
                    _events.emit("Wi-Fi UDP error: $msg")
                    cleanupResources()
                }
            }
        }
    }

    suspend fun send(bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            when (currentMode) {
                WifiMode.TCP_CLIENT -> {
                    val sock = tcpClientSocket
                        ?: return@withContext Result.failure(IOException("TCP client not connected"))
                    sock.getOutputStream().apply {
                        write(bytes)
                        flush()
                    }
                    Result.success(Unit)
                }

                WifiMode.TCP_SERVER -> {
                    if (serverClients.isEmpty()) {
                        return@withContext Result.failure(IOException("No POS client connected yet"))
                    }
                    var sentCount = 0
                    val dead = mutableListOf<Socket>()
                    for (client in serverClients) {
                        try {
                            client.getOutputStream().apply {
                                write(bytes)
                                flush()
                            }
                            sentCount++
                        } catch (_: IOException) {
                            dead.add(client)
                        }
                    }
                    dead.forEach {
                        serverClients.remove(it)
                        runCatching { it.close() }
                    }
                    if (sentCount > 0) Result.success(Unit)
                    else Result.failure(IOException("All connected clients dropped"))
                }

                WifiMode.UDP -> {
                    val sock = udpSocket
                        ?: return@withContext Result.failure(IOException("UDP socket not ready"))
                    val dest = if (broadcastEnabled) "255.255.255.255" else targetHost
                    val address = InetAddress.getByName(dest)
                    val packet = DatagramPacket(bytes, bytes.size, address, targetPort)
                    sock.send(packet)
                    Result.success(Unit)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnect() {
        activeJob?.cancel()
        activeJob = null
        cleanupResources()
        _status.value = ConnectionStatus.Disconnected
    }

    private fun cleanupResources() {
        runCatching { tcpClientSocket?.close() }
        tcpClientSocket = null
        serverClients.forEach { runCatching { it.close() } }
        serverClients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { udpSocket?.close() }
        udpSocket = null
    }

    companion object {
        fun getLocalIpv4Address(): String? {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
                var fallback: String? = null
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    for (addr in intf.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (intf.name.startsWith("wlan", ignoreCase = true) ||
                                intf.name.startsWith("eth", ignoreCase = true)
                            ) {
                                return ip
                            }
                            if (fallback == null) fallback = ip
                        }
                    }
                }
                fallback
            } catch (_: Exception) {
                null
            }
        }
    }
}
