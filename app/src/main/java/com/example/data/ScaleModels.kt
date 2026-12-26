package com.example.data

enum class TransportType(val label: String, val shortLabel: String) {
    USB("USB Serial (OTG)", "USB"),
    BT_SPP("Bluetooth SPP", "BT SPP"),
    BT_HID("Bluetooth HID", "BT HID"),
    WIFI("Wi-Fi TCP/UDP", "Wi-Fi"),
}

sealed interface ConnectionStatus {
    data object Disconnected : ConnectionStatus
    data class Connecting(val detail: String = "") : ConnectionStatus
    data class Listening(val endpoint: String) : ConnectionStatus
    data class Connected(val endpoint: String, val detail: String = "") : ConnectionStatus
    data class Error(val message: String) : ConnectionStatus

    val isReadyToSend: Boolean
        get() = this is Connected || this is Listening

    val isActive: Boolean
        get() = this is Connected || this is Listening || this is Connecting
}

enum class ScaleUnit(val symbol: String, val defaultDecimals: Int, val toKgFactor: Double) {
    KG("kg", 3, 1.0),
    G("g", 1, 0.001),
    LB("lb", 3, 0.45359237),
    OZ("oz", 2, 0.028349523125),
}

enum class WeightMode(val code: String, val label: String) {
    GROSS("GS", "GROSS"),
    NET("NT", "NET"),
}

enum class SendMode(val label: String, val description: String) {
    MANUAL("Manual", "Send weight once each time you tap Send."),
    CONTINUOUS("Stream", "Broadcast continuously at your chosen interval."),
    POLL_AUTO_REPLY("Auto-Reply", "Listen for POS poll commands (W, P, SI, ENQ) and reply automatically."),
}

enum class HidSuffix(val label: String, val textSuffix: String) {
    ENTER("Enter", "\n"),
    TAB("Tab", "\t"),
    SPACE("Space", " "),
    NONE("None", ""),
}

enum class WifiMode(val label: String) {
    TCP_CLIENT("TCP Client"),
    TCP_SERVER("TCP Server"),
    UDP("UDP"),
}

enum class BtSppMode(val label: String) {
    CLIENT("Client"),
    SERVER("Server"),
}

enum class SerialParity(val label: String, val code: Int) {
    NONE("N", 0),
    ODD("O", 1),
    EVEN("E", 2),
}

data class SerialConfig(
    val baudRate: Int = 9600,
    val dataBits: Int = 8,
    val stopBits: Int = 1,
    val parity: SerialParity = SerialParity.NONE,
) {
    val summary: String get() = "$baudRate ${dataBits}${parity.label}${stopBits}"
}

enum class ProtocolPreset(
    val id: String,
    val displayName: String,
    val template: String,
    val description: String,
) {
    GENERIC(
        id = "generic",
        displayName = "Generic Plain",
        template = "{weight}{crlf}",
        description = "Simple numeric line (e.g. 1.000\\r\\n)",
    ),
    CAS(
        id = "cas",
        displayName = "CAS / Standard",
        template = "{status},{mode},{sign} {weight_padded}{unit}{crlf}",
        description = "ST,GS,+ 001.000kg\\r\\n",
    ),
    TOLEDO(
        id = "toledo",
        displayName = "Toledo / Mettler",
        template = "{stx}{status_short} {weight_padded} {unit}{cr}",
        description = "STX-framed retail/industrial readout",
    ),
    NCI(
        id = "nci",
        displayName = "NCI / Weightronics",
        template = "{stx}{sign}{weight_padded} {unit}{crlf}{etx}",
        description = "Framed weight response used on checkout POS",
    ),
    DIBAL(
        id = "dibal",
        displayName = "Dibal / Retail",
        template = "{sign}{weight_padded}{crlf}",
        description = "Fixed-width signed numeric stream",
    ),
    SIGNED_KG(
        id = "signed_kg",
        displayName = "Signed + Unit (Kg)",
        template = "{sign}{weight_padded} {Unit}{crlf}",
        description = "+020.135 Kg\\r\\n (captured BT SPP format)",
    ),
    HID_TEXT(
        id = "hid_text",
        displayName = "Keyboard Plain",
        template = "{weight}",
        description = "Clean text for Bluetooth HID keyboard entry",
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom Template",
        template = "{status},{mode},{sign}{weight}{unit}{crlf}",
        description = "Define your exact POS frame format & control bytes",
    ),
}

enum class LogDirection {
    TX,
    RX,
    SYS,
    ERR,
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val direction: LogDirection,
    val transport: String,
    val bytes: ByteArray,
    val displayText: String,
    val isEcho: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LogEntry) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

data class ParsedWeight(
    val rawText: String,
    val weightValue: String,
    val unit: String?,
    val isStable: Boolean?,
    val timestamp: String,
    val source: String,
)

data class UsbDeviceInfo(
    val deviceId: Int,
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val productLabel: String,
    val chipFamily: String,
    val hasPermission: Boolean,
) {
    val vidPidHex: String
        get() = "%04X:%04X".format(vendorId, productId)
}

data class BtDeviceInfo(
    val name: String,
    val address: String,
)

data class BtDeviceDetails(
    val name: String,
    val alias: String,
    val address: String,
    val deviceType: String,
    val bondState: String,
    val majorClass: String,
    val deviceClassCode: String,
    val serviceUuids: List<String>,
    val connectionRole: String,
    val securityMode: String,
    val socketType: String,
    val maxRxPacketSize: Int? = null,
    val maxTxPacketSize: Int? = null,
    val connectedAt: String = "",
    val isLiveConnection: Boolean = false,
    val handshakeNotes: List<String> = emptyList(),
    val firstRxAscii: String? = null,
    val firstRxHex: String? = null,
    val totalRxBytes: Long = 0L,
)

data class AppSettings(
    val darkTheme: Boolean = true,
    val activeTransport: TransportType = TransportType.WIFI,
    val unit: ScaleUnit = ScaleUnit.KG,
    val protocolPreset: ProtocolPreset = ProtocolPreset.CAS,
    val customTemplate: String = "{status},{mode},{sign}{weight}{unit}{crlf}",
    val sendMode: SendMode = SendMode.MANUAL,
    val streamIntervalMs: Int = 500,
    val pollTriggers: String = "W,P,SI,ENQ",
    val hidSuffix: HidSuffix = HidSuffix.ENTER,
    val hidIncludeUnit: Boolean = false,
    val serialConfig: SerialConfig = SerialConfig(),
    val wifiMode: WifiMode = WifiMode.TCP_CLIENT,
    val wifiHost: String = "192.168.1.100",
    val wifiPort: Int = 8000,
    val wifiBroadcast: Boolean = false,
    val btSppMode: BtSppMode = BtSppMode.CLIENT,
    val echoModeEnabled: Boolean = false,
    val echoPrefix: Boolean = false,
    val presetWeights: List<String> = listOf("0.25", "0.50", "1.00", "2.00", "5.00", "10.0"),
)

enum class AppDestination(val label: String) {
    SCALE("Scale"),
    CONNECT("Connect"),
    PROTOCOL("Protocol"),
    TEST_LOG("Test & Log"),
}
