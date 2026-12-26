package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDestination
import com.example.data.AppSettings
import com.example.data.BtDeviceDetails
import com.example.data.BtDeviceInfo
import com.example.data.BtSppMode
import com.example.data.ConnectionStatus
import com.example.data.HidSuffix
import com.example.data.LogDirection
import com.example.data.LogEntry
import com.example.data.ParsedWeight
import com.example.data.ProtocolPreset
import com.example.data.ScaleProtocol
import com.example.data.ScaleUnit
import com.example.data.SendMode
import com.example.data.SerialConfig
import com.example.data.SettingsStore
import com.example.data.TransportType
import com.example.data.UsbDeviceInfo
import com.example.data.WeightMode
import com.example.data.WifiMode
import com.example.transport.BluetoothHidTransport
import com.example.transport.BluetoothSppTransport
import com.example.transport.UsbSerialTransport
import com.example.transport.WifiTransport
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class ScaleUiState(
    val currentDestination: AppDestination = AppDestination.SCALE,
    val settings: AppSettings = AppSettings(),
    val inputBuffer: String = "1.000",
    val tareOffset: Double = 0.0,
    val isStable: Boolean = true,
    val isHold: Boolean = false,
    val weightMode: WeightMode = WeightMode.GROSS,
    val isStreaming: Boolean = false,
    val txCount: Int = 0,
    val rxCount: Int = 0,
    val echoCount: Int = 0,
    val activeStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val usbStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val btSppStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val btHidStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val wifiStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val usbDevices: List<UsbDeviceInfo> = emptyList(),
    val pairedBtDevices: List<BtDeviceInfo> = emptyList(),
    val connectedBtDetails: BtDeviceDetails? = null,
    val inspectedBtDetails: BtDeviceDetails? = null,
    val localIpAddress: String? = null,
    val btPermissionGranted: Boolean = false,
    val btEnabled: Boolean = false,
    val btSupported: Boolean = false,
    val btHidSupported: Boolean = false,
    val logs: List<LogEntry> = emptyList(),
    val latestReceivedWeight: ParsedWeight? = null,
    val snackbarMessage: String? = null,
) {
    val grossWeight: Double
        get() = inputBuffer.toDoubleOrNull() ?: 0.0

    val displayedWeight: Double
        get() = if (weightMode == WeightMode.NET) grossWeight - tareOffset else grossWeight

    val formattedFrameBytes: ByteArray
        get() = if (settings.activeTransport == TransportType.BT_HID) {
            ScaleProtocol.formatHidPayload(
                weight = displayedWeight,
                unit = settings.unit,
                includeUnit = settings.hidIncludeUnit,
                suffix = settings.hidSuffix,
            ).toByteArray(Charsets.ISO_8859_1)
        } else {
            ScaleProtocol.formatFrame(
                weight = displayedWeight,
                unit = settings.unit,
                isStable = isStable,
                weightMode = weightMode,
                preset = settings.protocolPreset,
                customTemplate = settings.customTemplate,
            )
        }

    val previewAscii: String
        get() = ScaleProtocol.toVisibleAscii(formattedFrameBytes)

    val previewHex: String
        get() = ScaleProtocol.toHexString(formattedFrameBytes)
}

class ScaleViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val wifiTransport = WifiTransport(viewModelScope)
    private val btSppTransport = BluetoothSppTransport(application, viewModelScope)
    private val btHidTransport = BluetoothHidTransport(application, viewModelScope)
    private val usbTransport = UsbSerialTransport(application, viewModelScope)

    private val logIdGen = AtomicLong(1)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _state = MutableStateFlow(ScaleUiState())
    val uiState: StateFlow<ScaleUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var settingsLoaded = false

    private val transportStatuses = combine(
        usbTransport.status,
        btSppTransport.status,
        btHidTransport.status,
        wifiTransport.status,
    ) { usb, spp, hid, wifi ->
        QuadStatus(usb, spp, hid, wifi)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        QuadStatus(
            ConnectionStatus.Disconnected,
            ConnectionStatus.Disconnected,
            ConnectionStatus.Disconnected,
            ConnectionStatus.Disconnected,
        ),
    )

    private data class QuadStatus(
        val usb: ConnectionStatus,
        val spp: ConnectionStatus,
        val hid: ConnectionStatus,
        val wifi: ConnectionStatus,
    )

    init {
        refreshEnvironment()

        viewModelScope.launch {
            settingsStore.settingsFlow.collect { loaded ->
                _state.update { current ->
                    val active = statusFor(loaded.activeTransport, transportStatuses.value)
                    current.copy(settings = loaded, activeStatus = active)
                }
                settingsLoaded = true
            }
        }

        viewModelScope.launch {
            transportStatuses.collect { quad ->
                _state.update { current ->
                    current.copy(
                        usbStatus = quad.usb,
                        btSppStatus = quad.spp,
                        btHidStatus = quad.hid,
                        wifiStatus = quad.wifi,
                        activeStatus = statusFor(current.settings.activeTransport, quad),
                    )
                }
                if (!statusFor(_state.value.settings.activeTransport, quad).isReadyToSend && _state.value.isStreaming) {
                    stopStreaming()
                }
            }
        }

        viewModelScope.launch {
            usbTransport.devices.collect { devs ->
                _state.update { it.copy(usbDevices = devs) }
            }
        }

        viewModelScope.launch {
            btSppTransport.deviceDetails.collect { details ->
                _state.update { it.copy(connectedBtDetails = details) }
            }
        }

        // Observe incoming packets across all duplex transports
        viewModelScope.launch {
            wifiTransport.incoming.collect { bytes -> handleIncoming("Wi-Fi", bytes) }
        }
        viewModelScope.launch {
            btSppTransport.incoming.collect { bytes -> handleIncoming("BT SPP", bytes) }
        }
        viewModelScope.launch {
            usbTransport.incoming.collect { bytes -> handleIncoming("USB", bytes) }
        }

        // Observe system events
        viewModelScope.launch {
            wifiTransport.events.collect { appendLog(LogDirection.SYS, "Wi-Fi", it.toByteArray(), it) }
        }
        viewModelScope.launch {
            btSppTransport.events.collect { appendLog(LogDirection.SYS, "BT SPP", it.toByteArray(), it) }
        }
        viewModelScope.launch {
            btHidTransport.events.collect { appendLog(LogDirection.SYS, "BT HID", it.toByteArray(), it) }
        }
        viewModelScope.launch {
            usbTransport.events.collect { appendLog(LogDirection.SYS, "USB", it.toByteArray(), it) }
        }
    }

    private fun statusFor(type: TransportType, quad: QuadStatus): ConnectionStatus = when (type) {
        TransportType.USB -> quad.usb
        TransportType.BT_SPP -> quad.spp
        TransportType.BT_HID -> quad.hid
        TransportType.WIFI -> quad.wifi
    }

    fun navigateTo(destination: AppDestination) {
        _state.update { it.copy(currentDestination = destination) }
        if (destination == AppDestination.CONNECT) {
            refreshEnvironment()
        }
    }

    fun refreshEnvironment() {
        usbTransport.refreshDevices()
        val hasPerm = btSppTransport.hasConnectPermission()
        val btSupported = btSppTransport.isSupported()
        val btEnabled = btSppTransport.isEnabled()
        val paired = if (hasPerm && btEnabled) btSppTransport.getPairedDevices() else emptyList()
        val ip = WifiTransport.getLocalIpv4Address()

        _state.update {
            it.copy(
                btSupported = btSupported,
                btEnabled = btEnabled,
                btPermissionGranted = hasPerm,
                btHidSupported = btHidTransport.isSupported(),
                pairedBtDevices = paired,
                localIpAddress = ip,
            )
        }
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        refreshEnvironment()
        if (granted) {
            showMessage("Bluetooth permission granted")
        } else {
            showMessage("Bluetooth permission is needed for SPP & HID")
        }
    }

    fun clearSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _state.update { it.copy(snackbarMessage = msg) }
    }

    // --- Settings mutations ---
    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value.settings)
        _state.update { current ->
            current.copy(
                settings = next,
                activeStatus = statusFor(next.activeTransport, transportStatuses.value),
            )
        }
        viewModelScope.launch {
            if (settingsLoaded || true) {
                settingsStore.save(next)
            }
        }
    }

    fun toggleTheme() = updateSettings { it.copy(darkTheme = !it.darkTheme) }

    fun selectTransport(type: TransportType) {
        stopStreaming()
        updateSettings { it.copy(activeTransport = type) }
    }

    fun selectUnit(unit: ScaleUnit) = updateSettings { it.copy(unit = unit) }

    fun selectProtocolPreset(preset: ProtocolPreset) = updateSettings { it.copy(protocolPreset = preset) }

    fun updateCustomTemplate(template: String) = updateSettings {
        it.copy(protocolPreset = ProtocolPreset.CUSTOM, customTemplate = template)
    }

    fun selectSendMode(mode: SendMode) {
        if (mode != SendMode.CONTINUOUS) stopStreaming()
        updateSettings { it.copy(sendMode = mode) }
    }

    fun updateStreamInterval(intervalMs: Int) {
        updateSettings { it.copy(streamIntervalMs = intervalMs.coerceIn(100, 5000)) }
        if (_state.value.isStreaming) {
            stopStreaming()
            startStreaming()
        }
    }

    fun updatePollTriggers(triggers: String) = updateSettings { it.copy(pollTriggers = triggers) }

    fun updateHidSuffix(suffix: HidSuffix) = updateSettings { it.copy(hidSuffix = suffix) }

    fun toggleHidIncludeUnit() = updateSettings { it.copy(hidIncludeUnit = !it.hidIncludeUnit) }

    fun updateSerialConfig(config: SerialConfig) = updateSettings { it.copy(serialConfig = config) }

    fun updateWifiConfig(mode: WifiMode? = null, host: String? = null, port: Int? = null, broadcast: Boolean? = null) {
        updateSettings { s ->
            s.copy(
                wifiMode = mode ?: s.wifiMode,
                wifiHost = host ?: s.wifiHost,
                wifiPort = port ?: s.wifiPort,
                wifiBroadcast = broadcast ?: s.wifiBroadcast,
            )
        }
    }

    fun updateBtSppMode(mode: BtSppMode) = updateSettings { it.copy(btSppMode = mode) }

    fun toggleEchoMode(enabled: Boolean) {
        updateSettings { it.copy(echoModeEnabled = enabled) }
        val text = if (enabled) "Echo Test Mode enabled" else "Echo Test Mode disabled"
        appendLog(LogDirection.SYS, "SYS", text.toByteArray(), text)
    }

    fun toggleEchoPrefix(enabled: Boolean) = updateSettings { it.copy(echoPrefix = enabled) }

    fun updatePresetWeights(presets: List<String>) {
        val cleaned = presets.map { it.trim() }.filter { it.toDoubleOrNull() != null }.take(6)
        if (cleaned.isNotEmpty()) {
            updateSettings { it.copy(presetWeights = cleaned) }
            showMessage("Quick presets updated")
        }
    }

    // --- Scale keypad actions ---
    fun onKeypadDigit(digit: String) {
        _state.update { s ->
            val current = s.inputBuffer
            val next = when {
                digit == "." && current.contains(".") -> current
                digit == "." && current.isEmpty() -> "0."
                current == "0" && digit != "." -> digit
                current.length >= 9 -> current
                else -> current + digit
            }
            s.copy(inputBuffer = next)
        }
    }

    fun onKeypadBackspace() {
        _state.update { s ->
            val next = if (s.inputBuffer.length <= 1) "0" else s.inputBuffer.dropLast(1)
            s.copy(inputBuffer = next)
        }
    }

    fun setPresetWeight(value: String) {
        val numeric = value.toDoubleOrNull() ?: return
        val formatted = ScaleProtocol.formatWeightNumber(numeric, _state.value.settings.unit.defaultDecimals)
        _state.update { it.copy(inputBuffer = formatted) }
    }

    fun adjustWeight(delta: Double) {
        val current = _state.value.grossWeight
        val next = (current + delta).coerceAtLeast(0.0)
        val formatted = ScaleProtocol.formatWeightNumber(next, _state.value.settings.unit.defaultDecimals)
        _state.update { it.copy(inputBuffer = formatted) }
    }

    fun zeroScale() {
        _state.update {
            it.copy(
                inputBuffer = ScaleProtocol.formatWeightNumber(0.0, it.settings.unit.defaultDecimals),
                tareOffset = 0.0,
                weightMode = WeightMode.GROSS,
                isHold = false,
            )
        }
    }

    fun tareScale() {
        _state.update { s ->
            if (s.weightMode == WeightMode.NET && s.tareOffset != 0.0) {
                s.copy(tareOffset = 0.0, weightMode = WeightMode.GROSS)
            } else {
                s.copy(tareOffset = s.grossWeight, weightMode = WeightMode.NET)
            }
        }
    }

    fun toggleStable() = _state.update { it.copy(isStable = !it.isStable) }

    fun toggleHold() = _state.update { it.copy(isHold = !it.isHold) }

    fun toggleWeightMode() = _state.update {
        it.copy(weightMode = if (it.weightMode == WeightMode.GROSS) WeightMode.NET else WeightMode.GROSS)
    }

    // --- Connection controls ---
    fun connectUsb(deviceId: Int) {
        usbTransport.connect(deviceId, _state.value.settings.serialConfig)
    }

    fun disconnectUsb() = usbTransport.disconnect()

    fun connectBtSpp(address: String) {
        btSppTransport.connectClient(address)
    }

    fun startBtSppServer(insecure: Boolean = false) {
        btSppTransport.startServer(insecure)
    }

    fun disconnectBtSpp() = btSppTransport.disconnect()

    fun inspectBtDevice(address: String) {
        val details = btSppTransport.inspectDevice(address)
        if (details != null) {
            _state.update { it.copy(inspectedBtDetails = details) }
        } else {
            showMessage("Could not read details for $address")
        }
    }

    fun clearInspectedBtDetails() {
        _state.update { it.copy(inspectedBtDetails = null) }
    }

    fun formatBtDetailsReport(details: BtDeviceDetails): String = buildString {
        appendLine("ScaleLink POS — BT SPP Device Details")
        appendLine("Name: ${details.name}")
        if (details.alias != details.name) appendLine("Alias: ${details.alias}")
        appendLine("MAC Address: ${details.address}")
        appendLine("Pairing PIN / Password: Protected by Android OS (not exposed)")
        appendLine("Device Type: ${details.deviceType}")
        appendLine("Bond State: ${details.bondState}")
        appendLine("BT Class: ${details.majorClass} (${details.deviceClassCode})")
        appendLine("Role: ${details.connectionRole}")
        appendLine("Security: ${details.securityMode}")
        appendLine("Socket Type: ${details.socketType}")
        if (details.maxRxPacketSize != null || details.maxTxPacketSize != null) {
            appendLine("Packet Size: RX ${details.maxRxPacketSize ?: "—"} B / TX ${details.maxTxPacketSize ?: "—"} B")
        }
        if (details.connectedAt.isNotBlank()) appendLine("Connected At: ${details.connectedAt}")
        if (details.totalRxBytes > 0L) appendLine("Total RX Bytes: ${details.totalRxBytes}")
        if (details.firstRxAscii != null) appendLine("First RX (ASCII): ${details.firstRxAscii}")
        if (details.firstRxHex != null) appendLine("First RX (HEX): ${details.firstRxHex}")
        if (details.serviceUuids.isNotEmpty()) {
            appendLine("Advertised UUIDs:")
            details.serviceUuids.forEach { appendLine("  - $it") }
        }
        if (details.handshakeNotes.isNotEmpty()) {
            appendLine("Connection Events:")
            details.handshakeNotes.forEach { appendLine("  • $it") }
        }
    }.trimEnd()

    fun registerBtHid(hostAddress: String? = null) {
        btHidTransport.registerKeyboard(hostAddress)
    }

    fun connectBtHidHost(address: String) {
        btHidTransport.connectHost(address)
    }

    fun disconnectBtHid() = btHidTransport.disconnect()

    fun connectWifi() {
        val s = _state.value.settings
        wifiTransport.connect(
            mode = s.wifiMode,
            host = s.wifiHost,
            port = s.wifiPort,
            broadcast = s.wifiBroadcast,
        )
    }

    fun disconnectWifi() = wifiTransport.disconnect()

    fun disconnectActive() {
        stopStreaming()
        when (_state.value.settings.activeTransport) {
            TransportType.USB -> usbTransport.disconnect()
            TransportType.BT_SPP -> btSppTransport.disconnect()
            TransportType.BT_HID -> btHidTransport.disconnect()
            TransportType.WIFI -> wifiTransport.disconnect()
        }
    }

    // --- Sending ---
    fun triggerPrimarySendAction() {
        val s = _state.value
        when (s.settings.sendMode) {
            SendMode.MANUAL -> sendCurrentWeight()
            SendMode.CONTINUOUS -> if (s.isStreaming) stopStreaming() else startStreaming()
            SendMode.POLL_AUTO_REPLY -> sendCurrentWeight()
        }
    }

    fun sendCurrentWeight(sourceLabel: String? = null) {
        val s = _state.value
        val transport = s.settings.activeTransport
        val bytes = s.formattedFrameBytes
        viewModelScope.launch {
            if (!s.activeStatus.isReadyToSend) {
                showMessage("Connect ${transport.shortLabel} first in the Connect tab")
                return@launch
            }
            val result = sendBytesOver(transport, bytes)
            result.onSuccess {
                _state.update { it.copy(txCount = it.txCount + 1) }
                val label = sourceLabel ?: transport.shortLabel
                appendLog(
                    direction = LogDirection.TX,
                    transport = label,
                    bytes = bytes,
                    displayText = ScaleProtocol.toVisibleAscii(bytes),
                )
            }.onFailure { err ->
                val msg = err.message ?: "Send failed"
                appendLog(LogDirection.ERR, transport.shortLabel, msg.toByteArray(), msg)
                showMessage(msg)
                if (s.isStreaming) stopStreaming()
            }
        }
    }

    fun sendHidTestPayload() {
        val s = _state.value
        val text = ScaleProtocol.formatHidPayload(
            weight = 1.0,
            unit = s.settings.unit,
            includeUnit = s.settings.hidIncludeUnit,
            suffix = s.settings.hidSuffix,
        )
        viewModelScope.launch {
            val result = btHidTransport.sendText(text)
            result.onSuccess {
                val bytes = text.toByteArray(Charsets.ISO_8859_1)
                _state.update { it.copy(txCount = it.txCount + 1) }
                appendLog(LogDirection.TX, "BT HID", bytes, ScaleProtocol.toVisibleAscii(bytes))
                showMessage("Sent test weight via BT HID")
            }.onFailure { err ->
                showMessage(err.message ?: "HID host not connected")
            }
        }
    }

    fun sendRawPacket(input: String, asHex: Boolean) {
        val transport = _state.value.settings.activeTransport
        val bytes = if (asHex) {
            ScaleProtocol.parseHexStringToBytes(input) ?: run {
                showMessage("Invalid hex bytes (example: 02 57 0D)")
                return
            }
        } else {
            ScaleProtocol.parseEscapedStringToBytes(input)
        }
        if (bytes.isEmpty()) return

        viewModelScope.launch {
            val result = sendBytesOver(transport, bytes)
            result.onSuccess {
                _state.update { it.copy(txCount = it.txCount + 1) }
                appendLog(
                    direction = LogDirection.TX,
                    transport = transport.shortLabel,
                    bytes = bytes,
                    displayText = ScaleProtocol.toVisibleAscii(bytes),
                )
            }.onFailure { err ->
                val msg = err.message ?: "Raw send failed"
                appendLog(LogDirection.ERR, transport.shortLabel, msg.toByteArray(), msg)
                showMessage(msg)
            }
        }
    }

    private suspend fun sendBytesOver(transport: TransportType, bytes: ByteArray): Result<Unit> {
        return when (transport) {
            TransportType.USB -> usbTransport.send(bytes)
            TransportType.BT_SPP -> btSppTransport.send(bytes)
            TransportType.BT_HID -> btHidTransport.sendText(String(bytes, Charsets.ISO_8859_1))
            TransportType.WIFI -> wifiTransport.send(bytes)
        }
    }

    fun startStreaming() {
        if (!_state.value.activeStatus.isReadyToSend) {
            showMessage("Connect ${_state.value.settings.activeTransport.shortLabel} first to start streaming")
            return
        }
        stopStreaming()
        _state.update { it.copy(isStreaming = true) }
        streamJob = viewModelScope.launch {
            while (isActive) {
                sendCurrentWeight()
                delay(_state.value.settings.streamIntervalMs.toLong().coerceAtLeast(100L))
            }
        }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        streamJob = null
        _state.update { it.copy(isStreaming = false) }
    }

    private suspend fun handleIncoming(source: String, bytes: ByteArray) {
        val now = currentTimestamp()
        val visible = ScaleProtocol.toVisibleAscii(bytes)
        appendLog(LogDirection.RX, source, bytes, visible)

        val parsed = ScaleProtocol.parseIncomingWeight(bytes, now, source)
        _state.update { s ->
            s.copy(
                rxCount = s.rxCount + 1,
                latestReceivedWeight = parsed ?: s.latestReceivedWeight,
            )
        }

        val current = _state.value
        val targetTransport = when (source) {
            "USB" -> TransportType.USB
            "BT SPP" -> TransportType.BT_SPP
            else -> TransportType.WIFI
        }

        // Echo Test Mode takes priority so end-to-end tests always mirror cleanly
        if (current.settings.echoModeEnabled) {
            val echoPayload = if (current.settings.echoPrefix) {
                "ECHO:".toByteArray(Charsets.ISO_8859_1) + bytes
            } else {
                bytes
            }
            sendBytesOver(targetTransport, echoPayload).onSuccess {
                _state.update { it.copy(echoCount = it.echoCount + 1, txCount = it.txCount + 1) }
                appendLog(
                    direction = LogDirection.TX,
                    transport = "$source ECHO",
                    bytes = echoPayload,
                    displayText = ScaleProtocol.toVisibleAscii(echoPayload),
                    isEcho = true,
                )
            }
            return
        }

        // Auto-Reply on POS poll command (W, P, SI, ENQ, etc.)
        if (current.settings.sendMode == SendMode.POLL_AUTO_REPLY &&
            ScaleProtocol.matchesPollTrigger(bytes, current.settings.pollTriggers)
        ) {
            val reply = ScaleProtocol.formatFrame(
                weight = current.displayedWeight,
                unit = current.settings.unit,
                isStable = current.isStable,
                weightMode = current.weightMode,
                preset = current.settings.protocolPreset,
                customTemplate = current.settings.customTemplate,
            )
            sendBytesOver(targetTransport, reply).onSuccess {
                _state.update { it.copy(txCount = it.txCount + 1) }
                appendLog(
                    direction = LogDirection.TX,
                    transport = "$source REPLY",
                    bytes = reply,
                    displayText = ScaleProtocol.toVisibleAscii(reply),
                )
            }
        }
    }

    fun clearLogs() {
        _state.update {
            it.copy(
                logs = emptyList(),
                txCount = 0,
                rxCount = 0,
                echoCount = 0,
                latestReceivedWeight = null,
            )
        }
    }

    fun buildLogsExportText(): String {
        return _state.value.logs.joinToString("\n") { entry ->
            "[${entry.timestamp}] ${entry.direction.name} (${entry.transport}): ${entry.displayText}"
        }
    }

    private fun appendLog(
        direction: LogDirection,
        transport: String,
        bytes: ByteArray,
        displayText: String,
        isEcho: Boolean = false,
    ) {
        val entry = LogEntry(
            id = logIdGen.getAndIncrement(),
            timestamp = currentTimestamp(),
            direction = direction,
            transport = transport,
            bytes = bytes,
            displayText = displayText,
            isEcho = isEcho,
        )
        _state.update { s ->
            val updated = (listOf(entry) + s.logs).take(300)
            s.copy(logs = updated)
        }
    }

    private fun currentTimestamp(): String = synchronized(timeFormat) {
        timeFormat.format(Date())
    }

    override fun onCleared() {
        super.onCleared()
        stopStreaming()
        usbTransport.release()
        btSppTransport.disconnect()
        btHidTransport.disconnect()
        wifiTransport.disconnect()
    }
}
