package com.example.transport

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.ConnectionStatus
import com.example.data.SerialConfig
import com.example.data.SerialParity
import com.example.data.UsbDeviceInfo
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

/**
 * Pure-Kotlin Android USB Host API serial transport supporting CH340/CH341,
 * CP210x, FTDI, PL2303, CDC-ACM, and generic vendor bulk serial adapters.
 */
class UsbSerialTransport(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    companion object {
        private const val ACTION_USB_PERMISSION = "com.aistudio.scalelink.USB_PERMISSION"
        private const val USB_TIMEOUT_MS = 300
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _devices = MutableStateFlow<List<UsbDeviceInfo>>(emptyList())
    val devices: StateFlow<List<UsbDeviceInfo>> = _devices.asStateFlow()

    private val _incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    val incoming: SharedFlow<ByteArray> = _incoming.asSharedFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var connection: UsbDeviceConnection? = null
    private var activeInterface: UsbInterface? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private var readJob: Job? = null
    private var pendingConfig: SerialConfig = SerialConfig()
    private var receiverRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    refreshDevices()
                    if (granted && device != null) {
                        openDevice(device, pendingConfig)
                    } else {
                        _status.value = ConnectionStatus.Error("USB permission denied by user")
                        scope.launch { _events.emit("USB permission denied") }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    refreshDevices()
                    disconnect()
                    scope.launch { _events.emit("USB device detached") }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    refreshDevices()
                    scope.launch { _events.emit("USB device attached") }
                }
            }
        }
    }

    init {
        registerReceiver()
        refreshDevices()
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            context,
            usbReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    fun refreshDevices(): List<UsbDeviceInfo> {
        val manager = usbManager ?: run {
            _devices.value = emptyList()
            return emptyList()
        }
        val list = manager.deviceList.values.map { dev ->
            UsbDeviceInfo(
                deviceId = dev.deviceId,
                deviceName = dev.deviceName,
                vendorId = dev.vendorId,
                productId = dev.productId,
                productLabel = dev.productName ?: dev.manufacturerName ?: "USB Serial Device",
                chipFamily = detectChipFamily(dev),
                hasPermission = manager.hasPermission(dev),
            )
        }
        _devices.value = list
        return list
    }

    fun connect(deviceId: Int, config: SerialConfig) {
        val manager = usbManager ?: run {
            _status.value = ConnectionStatus.Error("USB Host API not available")
            return
        }
        val device = manager.deviceList.values.find { it.deviceId == deviceId } ?: run {
            _status.value = ConnectionStatus.Error("USB device no longer attached")
            refreshDevices()
            return
        }

        pendingConfig = config
        if (!manager.hasPermission(device)) {
            _status.value = ConnectionStatus.Connecting("Requesting USB permission")
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
                flags,
            )
            manager.requestPermission(device, pi)
            return
        }

        openDevice(device, config)
    }

    private fun openDevice(device: UsbDevice, config: SerialConfig) {
        disconnect()
        val manager = usbManager ?: return
        val chip = detectChipFamily(device)
        _status.value = ConnectionStatus.Connecting("$chip (${config.baudRate})")

        try {
            val conn = manager.openDevice(device)
                ?: throw IOException("Failed to open USB device")

            val (iface, inEp, outEp) = findBulkEndpoints(device)
                ?: run {
                    conn.close()
                    throw IOException("No bulk serial endpoints found on device")
                }

            if (!conn.claimInterface(iface, true)) {
                conn.close()
                throw IOException("Could not claim USB interface")
            }

            // Also claim CDC comm interface if present
            if (iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA) {
                for (i in 0 until device.interfaceCount) {
                    val comm = device.getInterface(i)
                    if (comm.interfaceClass == UsbConstants.USB_CLASS_COMM) {
                        conn.claimInterface(comm, true)
                    }
                }
            }

            configureSerialChip(conn, chip, config, iface.id)

            connection = conn
            activeInterface = iface
            epIn = inEp
            epOut = outEp

            val label = device.productName ?: chip
            _status.value = ConnectionStatus.Connected(
                endpoint = label,
                detail = "$chip · ${config.summary}",
            )
            scope.launch {
                _events.emit("USB connected: $label ($chip, ${config.summary})")
            }

            startReadLoop(conn, inEp, chip)
        } catch (e: Exception) {
            val msg = e.message ?: "USB serial open failed"
            _status.value = ConnectionStatus.Error(msg)
            scope.launch { _events.emit("USB error: $msg") }
            disconnectCleanup()
        }
    }

    private fun startReadLoop(conn: UsbDeviceConnection, inEp: UsbEndpoint, chip: String) {
        readJob = scope.launch(Dispatchers.IO) {
            val packetSize = maxOf(inEp.maxPacketSize, 64)
            val buffer = ByteArray(packetSize)
            val isFtdi = chip == "FTDI"
            val lineBuf = java.io.ByteArrayOutputStream()
            try {
                while (isActive && connection === conn) {
                    val read = conn.bulkTransfer(inEp, buffer, buffer.size, USB_TIMEOUT_MS)
                    if (read > 0) {
                        val payload = if (isFtdi) {
                            stripFtdiHeaders(buffer, read, packetSize)
                        } else {
                            buffer.copyOf(read)
                        }
                        if (payload.isEmpty()) continue
                        for (b in payload) {
                            lineBuf.write(b.toInt())
                            if (b == '\n'.code.toByte() || lineBuf.size() >= 128) {
                                _incoming.emit(lineBuf.toByteArray())
                                lineBuf.reset()
                            }
                        }
                    } else if (lineBuf.size() > 0) {
                        // Flush partial frame on idle timeout (e.g., CR-only or non-terminated scales)
                        _incoming.emit(lineBuf.toByteArray())
                        lineBuf.reset()
                    }
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                _events.emit("USB read ended: ${e.message}")
            }
        }
    }

    /**
     * FTDI chips prepend 2 modem/line status bytes to every USB bulk IN packet.
     */
    private fun stripFtdiHeaders(raw: ByteArray, length: Int, packetSize: Int): ByteArray {
        if (length <= 2) return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        var offset = 0
        while (offset < length) {
            val end = minOf(offset + packetSize, length)
            if (end - offset > 2) {
                out.write(raw, offset + 2, end - offset - 2)
            }
            offset = end
        }
        return out.toByteArray()
    }

    suspend fun send(bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val conn = connection ?: return@withContext Result.failure(IOException("USB not connected"))
        val out = epOut ?: return@withContext Result.failure(IOException("USB OUT endpoint missing"))
        try {
            var offset = 0
            while (offset < bytes.size) {
                val chunkLen = minOf(bytes.size - offset, out.maxPacketSize.coerceAtLeast(64))
                val chunk = bytes.copyOfRange(offset, offset + chunkLen)
                val transferred = conn.bulkTransfer(out, chunk, chunk.size, 1000)
                if (transferred < 0) {
                    return@withContext Result.failure(IOException("USB bulk write failed ($transferred)"))
                }
                offset += chunkLen
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnect() {
        readJob?.cancel()
        readJob = null
        disconnectCleanup()
        _status.value = ConnectionStatus.Disconnected
    }

    private fun disconnectCleanup() {
        runCatching {
            activeInterface?.let { connection?.releaseInterface(it) }
            connection?.close()
        }
        activeInterface = null
        epIn = null
        epOut = null
        connection = null
    }

    fun release() {
        disconnect()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
    }

    private fun detectChipFamily(device: UsbDevice): String {
        return when (device.vendorId) {
            0x1A86 -> "CH340/CH341"
            0x10C4 -> "CP210x"
            0x0403 -> "FTDI"
            0x067B -> "PL2303"
            else -> {
                val hasCdc = (0 until device.interfaceCount).any {
                    device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_COMM ||
                        device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_CDC_DATA
                }
                if (hasCdc) "CDC-ACM" else "USB-Serial"
            }
        }
    }

    private fun findBulkEndpoints(device: UsbDevice): Triple<UsbInterface, UsbEndpoint, UsbEndpoint>? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (j in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(j)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep
                    if (ep.direction == UsbConstants.USB_DIR_OUT) outEp = ep
                }
            }
            if (inEp != null && outEp != null) {
                return Triple(iface, inEp, outEp)
            }
        }
        return null
    }

    private fun configureSerialChip(
        conn: UsbDeviceConnection,
        chip: String,
        cfg: SerialConfig,
        ifaceId: Int,
    ) {
        when (chip) {
            "CDC-ACM" -> configureCdcAcm(conn, cfg, ifaceId)
            "CP210x" -> configureCp210x(conn, cfg)
            "FTDI" -> configureFtdi(conn, cfg)
            "CH340/CH341" -> configureCh340(conn, cfg)
            "PL2303" -> configureCdcAcm(conn, cfg, ifaceId)
            else -> configureCdcAcm(conn, cfg, ifaceId)
        }
    }

    private fun configureCdcAcm(conn: UsbDeviceConnection, cfg: SerialConfig, ifaceId: Int) {
        val stopBitsByte = if (cfg.stopBits == 2) 2.toByte() else 0.toByte()
        val lineCoding = byteArrayOf(
            (cfg.baudRate and 0xFF).toByte(),
            ((cfg.baudRate shr 8) and 0xFF).toByte(),
            ((cfg.baudRate shr 16) and 0xFF).toByte(),
            ((cfg.baudRate shr 24) and 0xFF).toByte(),
            stopBitsByte,
            cfg.parity.code.toByte(),
            cfg.dataBits.toByte(),
        )
        conn.controlTransfer(0x21, 0x20, 0, ifaceId, lineCoding, lineCoding.size, 1000)
        // Enable DTR + RTS
        conn.controlTransfer(0x21, 0x22, 0x03, ifaceId, null, 0, 1000)
    }

    private fun configureCp210x(conn: UsbDeviceConnection, cfg: SerialConfig) {
        // Enable UART
        conn.controlTransfer(0x41, 0x00, 0x0001, 0, null, 0, 1000)
        // Set baud rate (4-byte LE)
        val baudBytes = byteArrayOf(
            (cfg.baudRate and 0xFF).toByte(),
            ((cfg.baudRate shr 8) and 0xFF).toByte(),
            ((cfg.baudRate shr 16) and 0xFF).toByte(),
            ((cfg.baudRate shr 24) and 0xFF).toByte(),
        )
        conn.controlTransfer(0x41, 0x1E, 0, 0, baudBytes, 4, 1000)
        // Line control: dataBits << 8 | parity << 4 | stopBits
        val stopVal = if (cfg.stopBits == 2) 2 else 0
        val lineCtl = (cfg.dataBits shl 8) or (cfg.parity.code shl 4) or stopVal
        conn.controlTransfer(0x41, 0x03, lineCtl, 0, null, 0, 1000)
        // DTR/RTS on
        conn.controlTransfer(0x41, 0x07, 0x0303, 0, null, 0, 1000)
    }

    private fun configureFtdi(conn: UsbDeviceConnection, cfg: SerialConfig) {
        // Reset
        conn.controlTransfer(0x40, 0x00, 0, 0, null, 0, 1000)
        // Baud rate divisor from 3,000,000 base clock
        val divisor = (3000000 / cfg.baudRate.coerceAtLeast(300)).coerceIn(1, 0x3FFF)
        conn.controlTransfer(0x40, 0x03, divisor, 0, null, 0, 1000)
        // Data characteristics
        val parityBits = when (cfg.parity) {
            SerialParity.NONE -> 0
            SerialParity.ODD -> 1
            SerialParity.EVEN -> 2
        }
        val stopBitsVal = if (cfg.stopBits == 2) 2 else 0
        val dataVal = cfg.dataBits or (parityBits shl 8) or (stopBitsVal shl 11)
        conn.controlTransfer(0x40, 0x04, dataVal, 0, null, 0, 1000)
        // Assert DTR + RTS
        conn.controlTransfer(0x40, 0x01, 0x0303, 0, null, 0, 1000)
    }

    private fun configureCh340(conn: UsbDeviceConnection, cfg: SerialConfig) {
        conn.controlTransfer(0x40, 0xA1, 0, 0, null, 0, 1000)
        val (a, b) = when (cfg.baudRate) {
            1200 -> 0xB201 to 0x0000
            2400 -> 0xD901 to 0x0000
            4800 -> 0x6402 to 0x0000
            9600 -> 0xB202 to 0x0000
            19200 -> 0xD902 to 0x0000
            38400 -> 0x6403 to 0x0000
            57600 -> 0x9803 to 0x0000
            115200 -> 0xCC03 to 0x0000
            else -> 0xB202 to 0x0000
        }
        conn.controlTransfer(0x40, 0x9A, 0x1312, a, null, 0, 1000)
        conn.controlTransfer(0x40, 0x9A, 0x0F2C, b, null, 0, 1000)
        // Line control (8N1 default 0xC3)
        val lcr = when (cfg.dataBits) {
            7 -> 0xC2
            else -> 0xC3
        } or when (cfg.parity) {
            SerialParity.ODD -> 0x08
            SerialParity.EVEN -> 0x18
            SerialParity.NONE -> 0x00
        } or if (cfg.stopBits == 2) 0x04 else 0x00
        conn.controlTransfer(0x40, 0x9A, 0x2518, lcr, null, 0, 1000)
        conn.controlTransfer(0x40, 0xA4, 0x9F, 0, null, 0, 1000)
    }
}
