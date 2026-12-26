package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.BtDeviceDetails
import com.example.data.BtDeviceInfo
import com.example.data.ConnectionStatus
import com.example.data.ScaleProtocol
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class BluetoothSppTransport(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _deviceDetails = MutableStateFlow<BtDeviceDetails?>(null)
    val deviceDetails: StateFlow<BtDeviceDetails?> = _deviceDetails.asStateFlow()

    private val _incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    val incoming: SharedFlow<ByteArray> = _incoming.asSharedFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var activeJob: Job? = null
    private var activeSocket: BluetoothSocket? = null
    private var serverSocket: BluetoothServerSocket? = null

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isSupported(): Boolean = adapter != null

    fun isEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BtDeviceInfo> {
        if (!hasConnectPermission() || !isEnabled()) return emptyList()
        return try {
            adapter?.bondedDevices
                ?.map { dev ->
                    BtDeviceInfo(
                        name = dev.name ?: "Unknown Device",
                        address = dev.address ?: "",
                    )
                }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun inspectDevice(address: String): BtDeviceDetails? {
        if (!hasConnectPermission() || !isEnabled()) return null
        val btAdapter = adapter ?: return null
        return try {
            val device = btAdapter.getRemoteDevice(address)
            buildDeviceDetails(
                device = device,
                socket = null,
                role = "Not connected (Paired info)",
                securityMode = "—",
                notes = listOf("Read from Android Bluetooth device cache"),
            )
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun connectClient(address: String) {
        disconnect()
        if (!hasConnectPermission()) {
            _status.value = ConnectionStatus.Error("Bluetooth permission not granted")
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _status.value = ConnectionStatus.Error("Bluetooth is disabled")
            return
        }

        _status.value = ConnectionStatus.Connecting(address)
        activeJob = scope.launch(Dispatchers.IO) {
            val notes = mutableListOf<String>()
            try {
                runCatching { btAdapter.cancelDiscovery() }
                val device = btAdapter.getRemoteDevice(address)
                val name = device.name ?: address
                notes.add("Connecting via SPP UUID 00001101…")

                val (socket, securityUsed) = try {
                    val secure = device.createRfcommSocketToServiceRecord(SPP_UUID)
                    secure.connect()
                    notes.add("Secure RFCOMM handshake succeeded")
                    secure to "Secure RFCOMM"
                } catch (secureErr: IOException) {
                    notes.add("Secure failed (${secureErr.message}), retrying insecure…")
                    _events.emit("Secure RFCOMM failed for $name, retrying insecure…")
                    val insecure = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                    try {
                        insecure.connect()
                        notes.add("Insecure RFCOMM handshake succeeded")
                        insecure to "Insecure RFCOMM (Fallback)"
                    } catch (insecureErr: IOException) {
                        runCatching { insecure.close() }
                        throw secureErr
                    }
                }

                activeSocket = socket
                val details = buildDeviceDetails(
                    device = device,
                    socket = socket,
                    role = "RFCOMM Client",
                    securityMode = securityUsed,
                    notes = notes.toList(),
                )
                _deviceDetails.value = details
                _status.value = ConnectionStatus.Connected(name, address)
                _events.emit("BT SPP connected to $name ($address)")
                readLoop(socket, name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rawMsg = e.message ?: "RFCOMM connection failed"
                val hint = if (rawMsg.contains("read failed", ignoreCase = true) ||
                    rawMsg.contains("closed", ignoreCase = true)
                ) {
                    " ($rawMsg — use 'Wait for POS (Server)' for a POS terminal, or check if the scale is already connected elsewhere)"
                } else {
                    ": $rawMsg"
                }
                _status.value = ConnectionStatus.Error("BT SPP failed$hint")
                _events.emit("BT SPP error: $rawMsg")
                cleanup()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startServer(insecure: Boolean = false) {
        disconnect()
        if (!hasConnectPermission()) {
            _status.value = ConnectionStatus.Error("Bluetooth permission not granted")
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _status.value = ConnectionStatus.Error("Bluetooth is disabled")
            return
        }

        val securityLabel = if (insecure) "Insecure RFCOMM" else "Secure RFCOMM"
        val modeLabel = if (insecure) "SPP Server (Insecure)" else "SPP Server"
        _status.value = ConnectionStatus.Connecting(modeLabel)
        activeJob = scope.launch(Dispatchers.IO) {
            try {
                val srv = if (insecure) {
                    btAdapter.listenUsingInsecureRfcommWithServiceRecord("ScaleLinkPOS", SPP_UUID)
                } else {
                    btAdapter.listenUsingRfcommWithServiceRecord("ScaleLinkPOS", SPP_UUID)
                }
                serverSocket = srv
                _status.value = ConnectionStatus.Listening("SPP UUID 1101" + if (insecure) " · Insecure" else "")
                _events.emit("BT $modeLabel waiting for incoming connection…")

                val client = srv.accept()
                runCatching { srv.close() }
                serverSocket = null

                activeSocket = client
                val remoteDevice = client.remoteDevice
                val remoteName = remoteDevice?.name ?: remoteDevice?.address ?: "Remote Device"
                if (remoteDevice != null) {
                    _deviceDetails.value = buildDeviceDetails(
                        device = remoteDevice,
                        socket = client,
                        role = "RFCOMM Server",
                        securityMode = securityLabel,
                        notes = listOf(
                            "Listening on SPP UUID 00001101",
                            "Accepted incoming connection from $remoteName",
                        ),
                    )
                }
                _status.value = ConnectionStatus.Connected(remoteName, modeLabel)
                _events.emit("BT SPP connected: $remoteName")
                readLoop(client, remoteName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "SPP Server error"
                _status.value = ConnectionStatus.Error("BT SPP Server failed: $msg")
                _events.emit("BT SPP Server error: $msg")
                cleanup()
            }
        }
    }

    private suspend fun readLoop(socket: BluetoothSocket, label: String) {
        val input = socket.inputStream
        val buffer = ByteArray(1024)
        try {
            while (socket.isConnected) {
                val read = input.read(buffer)
                if (read == -1) break
                if (read > 0) {
                    val chunk = buffer.copyOf(read)
                    recordIncomingMetadata(chunk)
                    _incoming.emit(chunk)
                }
            }
        } catch (_: IOException) {
        } finally {
            _events.emit("BT SPP disconnected from $label")
            markDetailsDisconnected()
            cleanup()
            _status.value = ConnectionStatus.Disconnected
        }
    }

    private fun recordIncomingMetadata(bytes: ByteArray) {
        val current = _deviceDetails.value ?: return
        val firstAscii = current.firstRxAscii ?: ScaleProtocol.toVisibleAscii(bytes)
        val firstHex = current.firstRxHex ?: ScaleProtocol.toHexString(bytes)
        _deviceDetails.value = current.copy(
            firstRxAscii = firstAscii,
            firstRxHex = firstHex,
            totalRxBytes = current.totalRxBytes + bytes.size.toLong(),
        )
    }

    private fun markDetailsDisconnected() {
        val current = _deviceDetails.value ?: return
        _deviceDetails.value = current.copy(
            isLiveConnection = false,
            handshakeNotes = current.handshakeNotes + "Disconnected at ${currentTimestamp()}",
        )
    }

    suspend fun send(bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val socket = activeSocket
            ?: return@withContext Result.failure(IOException("Bluetooth SPP not connected"))
        try {
            socket.outputStream.apply {
                write(bytes)
                flush()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnect() {
        activeJob?.cancel()
        activeJob = null
        markDetailsDisconnected()
        cleanup()
        _status.value = ConnectionStatus.Disconnected
    }

    private fun cleanup() {
        runCatching { activeSocket?.close() }
        activeSocket = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    @SuppressLint("MissingPermission")
    private fun buildDeviceDetails(
        device: BluetoothDevice,
        socket: BluetoothSocket?,
        role: String,
        securityMode: String,
        notes: List<String>,
    ): BtDeviceDetails {
        val devName = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Unknown Device"
        val devAlias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { device.alias }.getOrNull()?.takeIf { it.isNotBlank() } ?: devName
        } else {
            devName
        }
        val devAddress = runCatching { device.address }.getOrNull() ?: "Unknown"
        val devType = when (runCatching { device.type }.getOrNull()) {
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic (BR/EDR)"
            BluetoothDevice.DEVICE_TYPE_LE -> "BLE (Low Energy)"
            BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual Mode (Classic + BLE)"
            else -> "Unknown"
        }
        val bondState = when (runCatching { device.bondState }.getOrNull()) {
            BluetoothDevice.BOND_BONDED -> "Bonded (Paired)"
            BluetoothDevice.BOND_BONDING -> "Bonding…"
            BluetoothDevice.BOND_NONE -> "Not Paired"
            else -> "Unknown"
        }
        val btClass = runCatching { device.bluetoothClass }.getOrNull()
        val majorClass = btClass?.majorDeviceClass?.let { formatMajorClass(it) } ?: "Unknown"
        val classCode = btClass?.deviceClass?.let { "0x%06X".format(it) } ?: "N/A"
        val uuids = runCatching { device.uuids }
            .getOrNull()
            ?.map { parcel -> formatUuid(parcel.uuid) }
            ?.distinct()
            ?: emptyList()

        val socketType = socket?.let { s ->
            when (s.connectionType) {
                BluetoothSocket.TYPE_RFCOMM -> "RFCOMM"
                BluetoothSocket.TYPE_SCO -> "SCO"
                BluetoothSocket.TYPE_L2CAP -> "L2CAP"
                else -> "Unknown"
            }
        } ?: "—"

        val maxRx = socket?.let { runCatching { it.maxReceivePacketSize }.getOrNull()?.takeIf { sz -> sz > 0 } }
        val maxTx = socket?.let { runCatching { it.maxTransmitPacketSize }.getOrNull()?.takeIf { sz -> sz > 0 } }

        return BtDeviceDetails(
            name = devName,
            alias = devAlias,
            address = devAddress,
            deviceType = devType,
            bondState = bondState,
            majorClass = majorClass,
            deviceClassCode = classCode,
            serviceUuids = uuids,
            connectionRole = role,
            securityMode = securityMode,
            socketType = socketType,
            maxRxPacketSize = maxRx,
            maxTxPacketSize = maxTx,
            connectedAt = if (socket != null) currentTimestamp() else "",
            isLiveConnection = socket != null,
            handshakeNotes = notes,
        )
    }

    private fun formatMajorClass(code: Int): String = when (code) {
        BluetoothClass.Device.Major.COMPUTER -> "Computer"
        BluetoothClass.Device.Major.PHONE -> "Phone"
        BluetoothClass.Device.Major.NETWORKING -> "Networking"
        BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio / Video"
        BluetoothClass.Device.Major.PERIPHERAL -> "Peripheral"
        BluetoothClass.Device.Major.IMAGING -> "Imaging / Printer"
        BluetoothClass.Device.Major.WEARABLE -> "Wearable"
        BluetoothClass.Device.Major.TOY -> "Toy"
        BluetoothClass.Device.Major.HEALTH -> "Health"
        BluetoothClass.Device.Major.UNCATEGORIZED -> "Uncategorized / Custom"
        else -> "Misc (0x%X)".format(code)
    }

    private fun formatUuid(uuid: UUID): String {
        val raw = uuid.toString().uppercase(Locale.US)
        val label = when {
            raw.startsWith("00001101-") -> "SPP Serial Port"
            raw.startsWith("00001124-") -> "HID Keyboard/Input"
            raw.startsWith("00001105-") -> "OBEX Object Push"
            raw.startsWith("0000110A-") -> "A2DP Audio Source"
            raw.startsWith("0000110B-") -> "A2DP Audio Sink"
            raw.startsWith("0000111E-") -> "Hands-Free (HFP)"
            raw.startsWith("00001200-") -> "PnP Device ID"
            raw.startsWith("00001800-") -> "Generic Access (GAP)"
            raw.startsWith("00001801-") -> "Generic Attribute (GATT)"
            raw.startsWith("0000181D-") -> "Weight Scale Service (WSS)"
            raw.startsWith("0000181B-") -> "Body Composition"
            else -> null
        }
        return if (label != null) "$raw ($label)" else raw
    }

    private fun currentTimestamp(): String = synchronized(timeFormat) {
        timeFormat.format(Date())
    }
}
