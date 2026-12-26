package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.example.data.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Real Android Bluetooth HID Device (Virtual Keyboard) transport.
 * Requires Android 9 (API 28+).
 */
class BluetoothHidTransport(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _isRegistered = MutableStateFlow(false)
    val isRegistered: StateFlow<Boolean> = _isRegistered.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedHost: BluetoothDevice? = null
    private val hidExecutor = Executors.newSingleThreadExecutor()

    fun isSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && adapter != null

    fun hasPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    @SuppressLint("MissingPermission")
    fun registerKeyboard(targetHostAddress: String? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            _status.value = ConnectionStatus.Error("Bluetooth HID requires Android 9 (API 28)+")
            return
        }
        if (!hasPermissions()) {
            _status.value = ConnectionStatus.Error("Bluetooth permission not granted")
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _status.value = ConnectionStatus.Error("Bluetooth is disabled")
            return
        }

        _status.value = ConnectionStatus.Connecting("Registering HID Keyboard")
        if (hidDevice != null && _isRegistered.value) {
            if (!targetHostAddress.isNullOrBlank()) {
                connectHost(targetHostAddress)
            } else {
                _status.value = ConnectionStatus.Listening("Ready for POS pairing")
            }
            return
        }

        btAdapter.getProfileProxy(
            context,
            object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (profile == BluetoothProfile.HID_DEVICE) {
                        val device = proxy as BluetoothHidDevice
                        hidDevice = device
                        registerAppSdp(device, targetHostAddress)
                    }
                }

                override fun onServiceDisconnected(profile: Int) {
                    if (profile == BluetoothProfile.HID_DEVICE) {
                        hidDevice = null
                        connectedHost = null
                        _isRegistered.value = false
                        _status.value = ConnectionStatus.Disconnected
                    }
                }
            },
            BluetoothProfile.HID_DEVICE,
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun registerAppSdp(device: BluetoothHidDevice, targetHostAddress: String?) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "ScaleLink Keyboard",
            "Virtual Scale Weight Input",
            "ScaleLink",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            KEYBOARD_DESCRIPTOR,
        )

        val callback = object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                _isRegistered.value = registered
                scope.launch {
                    if (registered) {
                        _events.emit("BT HID Keyboard registered")
                        if (!targetHostAddress.isNullOrBlank()) {
                            connectHost(targetHostAddress)
                        } else {
                            _status.value = ConnectionStatus.Listening("Select paired POS host")
                        }
                    } else {
                        _events.emit("BT HID Keyboard unregistered")
                        connectedHost = null
                        _status.value = ConnectionStatus.Disconnected
                    }
                }
            }

            override fun onConnectionStateChanged(dev: BluetoothDevice?, state: Int) {
                scope.launch {
                    val name = runCatching { dev?.name }.getOrNull() ?: dev?.address ?: "POS Host"
                    when (state) {
                        BluetoothProfile.STATE_CONNECTED -> {
                            connectedHost = dev
                            _status.value = ConnectionStatus.Connected(name, "HID Keyboard")
                            _events.emit("BT HID connected to $name")
                        }
                        BluetoothProfile.STATE_CONNECTING -> {
                            _status.value = ConnectionStatus.Connecting(name)
                        }
                        BluetoothProfile.STATE_DISCONNECTED -> {
                            if (connectedHost?.address == dev?.address) {
                                connectedHost = null
                                _status.value = if (_isRegistered.value) {
                                    ConnectionStatus.Listening("Host disconnected")
                                } else {
                                    ConnectionStatus.Disconnected
                                }
                                _events.emit("BT HID disconnected from $name")
                            }
                        }
                    }
                }
            }
        }

        val ok = try {
            device.registerApp(sdp, null, null, hidExecutor, callback)
        } catch (e: Exception) {
            _status.value = ConnectionStatus.Error("HID register failed: ${e.message}")
            false
        }
        if (!ok) {
            _status.value = ConnectionStatus.Error("Could not register HID profile on this device")
        }
    }

    @SuppressLint("MissingPermission")
    fun connectHost(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val device = hidDevice
        if (device == null || !_isRegistered.value) {
            registerKeyboard(address)
            return
        }
        if (!hasPermissions()) {
            _status.value = ConnectionStatus.Error("Bluetooth permission not granted")
            return
        }
        try {
            val host = adapter?.getRemoteDevice(address) ?: return
            _status.value = ConnectionStatus.Connecting(host.name ?: address)
            val initiated = device.connect(host)
            if (!initiated) {
                _status.value = ConnectionStatus.Error("HID connect rejected by $address")
            }
        } catch (e: Exception) {
            _status.value = ConnectionStatus.Error("HID connect error: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendText(text: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return@withContext Result.failure(IOException("HID requires Android 9+"))
        }
        val device = hidDevice
            ?: return@withContext Result.failure(IOException("HID Keyboard not registered"))
        val host = connectedHost
            ?: return@withContext Result.failure(IOException("No HID host connected"))
        if (!hasPermissions()) {
            return@withContext Result.failure(IOException("Bluetooth permission denied"))
        }

        try {
            val emptyReport = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0)
            for (ch in text) {
                val (modifier, keyCode) = charToHidUsage(ch) ?: continue
                val report = byteArrayOf(modifier, 0, keyCode, 0, 0, 0, 0, 0)
                device.sendReport(host, REPORT_ID_KEYBOARD, report)
                delay(18)
                device.sendReport(host, REPORT_ID_KEYBOARD, emptyReport)
                delay(18)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                connectedHost?.let { host -> hidDevice?.disconnect(host) }
                hidDevice?.unregisterApp()
                hidDevice?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
            }
        }
        connectedHost = null
        hidDevice = null
        _isRegistered.value = false
        _status.value = ConnectionStatus.Disconnected
    }

    companion object {
        private const val REPORT_ID_KEYBOARD = 1
        private const val MOD_SHIFT: Byte = 0x02

        /**
         * Standard USB HID Boot Keyboard report descriptor (Report ID 1).
         */
        val KEYBOARD_DESCRIPTOR: ByteArray = byteArrayOf(
            0x05, 0x01,       // Usage Page (Generic Desktop)
            0x09, 0x06,       // Usage (Keyboard)
            0xA1.toByte(), 0x01, // Collection (Application)
            0x85.toByte(), REPORT_ID_KEYBOARD.toByte(), // Report ID (1)
            0x05, 0x07,       //   Usage Page (Key Codes)
            0x19, 0xE0.toByte(), //   Usage Minimum (224)
            0x29, 0xE7.toByte(), //   Usage Maximum (231)
            0x15, 0x00,       //   Logical Minimum (0)
            0x25, 0x01,       //   Logical Maximum (1)
            0x75, 0x01,       //   Report Size (1)
            0x95.toByte(), 0x08, //   Report Count (8)
            0x81.toByte(), 0x02, //   Input (Data, Variable, Absolute) - Modifier byte
            0x95.toByte(), 0x01, //   Report Count (1)
            0x75, 0x08,       //   Report Size (8)
            0x81.toByte(), 0x01, //   Input (Constant) - Reserved byte
            0x95.toByte(), 0x06, //   Report Count (6)
            0x75, 0x08,       //   Report Size (8)
            0x15, 0x00,       //   Logical Minimum (0)
            0x25, 0x65,       //   Logical Maximum (101)
            0x05, 0x07,       //   Usage Page (Key Codes)
            0x19, 0x00,       //   Usage Minimum (0)
            0x29, 0x65,       //   Usage Maximum (101)
            0x81.toByte(), 0x00, //   Input (Data, Array) - Key arrays
            0xC0.toByte(),    // End Collection
        )

        private fun charToHidUsage(ch: Char): Pair<Byte, Byte>? = when (ch) {
            in 'a'..'z' -> 0.toByte() to (0x04 + (ch - 'a')).toByte()
            in 'A'..'Z' -> MOD_SHIFT to (0x04 + (ch - 'A')).toByte()
            '1' -> 0.toByte() to 0x1E
            '2' -> 0.toByte() to 0x1F
            '3' -> 0.toByte() to 0x20
            '4' -> 0.toByte() to 0x21
            '5' -> 0.toByte() to 0x22
            '6' -> 0.toByte() to 0x23
            '7' -> 0.toByte() to 0x24
            '8' -> 0.toByte() to 0x25
            '9' -> 0.toByte() to 0x26
            '0' -> 0.toByte() to 0x27
            '\n', '\r' -> 0.toByte() to 0x28
            '\t' -> 0.toByte() to 0x2B
            ' ' -> 0.toByte() to 0x2C
            '-' -> 0.toByte() to 0x2D
            '=' -> 0.toByte() to 0x2E
            '+' -> MOD_SHIFT to 0x2E
            ',' -> 0.toByte() to 0x36
            '.' -> 0.toByte() to 0x37
            '/' -> 0.toByte() to 0x38
            ':' -> MOD_SHIFT to 0x33
            ';' -> 0.toByte() to 0x33
            else -> null
        }
    }
}
