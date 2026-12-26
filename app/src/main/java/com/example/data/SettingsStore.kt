package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.scaleDataStore by preferencesDataStore(name = "scalelink_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val ACTIVE_TRANSPORT = stringPreferencesKey("active_transport")
        val UNIT = stringPreferencesKey("unit")
        val PROTOCOL_PRESET = stringPreferencesKey("protocol_preset")
        val CUSTOM_TEMPLATE = stringPreferencesKey("custom_template")
        val SEND_MODE = stringPreferencesKey("send_mode")
        val STREAM_INTERVAL_MS = intPreferencesKey("stream_interval_ms")
        val POLL_TRIGGERS = stringPreferencesKey("poll_triggers")
        val HID_SUFFIX = stringPreferencesKey("hid_suffix")
        val HID_INCLUDE_UNIT = booleanPreferencesKey("hid_include_unit")
        val SERIAL_BAUD = intPreferencesKey("serial_baud")
        val SERIAL_DATA_BITS = intPreferencesKey("serial_data_bits")
        val SERIAL_STOP_BITS = intPreferencesKey("serial_stop_bits")
        val SERIAL_PARITY = stringPreferencesKey("serial_parity")
        val WIFI_MODE = stringPreferencesKey("wifi_mode")
        val WIFI_HOST = stringPreferencesKey("wifi_host")
        val WIFI_PORT = intPreferencesKey("wifi_port")
        val WIFI_BROADCAST = booleanPreferencesKey("wifi_broadcast")
        val BT_SPP_MODE = stringPreferencesKey("bt_spp_mode")
        val ECHO_MODE = booleanPreferencesKey("echo_mode")
        val ECHO_PREFIX = booleanPreferencesKey("echo_prefix")
        val PRESET_WEIGHTS = stringPreferencesKey("preset_weights")
    }

    val settingsFlow: Flow<AppSettings> = context.scaleDataStore.data.map { prefs ->
        val transport = prefs[Keys.ACTIVE_TRANSPORT]
            ?.let { name -> TransportType.entries.find { it.name == name } }
            ?: TransportType.WIFI
        val unit = prefs[Keys.UNIT]
            ?.let { name -> ScaleUnit.entries.find { it.name == name } }
            ?: ScaleUnit.KG
        val preset = prefs[Keys.PROTOCOL_PRESET]
            ?.let { id -> ProtocolPreset.entries.find { it.id == id } }
            ?: ProtocolPreset.CAS
        val sendMode = prefs[Keys.SEND_MODE]
            ?.let { name -> SendMode.entries.find { it.name == name } }
            ?: SendMode.MANUAL
        val hidSuffix = prefs[Keys.HID_SUFFIX]
            ?.let { name -> HidSuffix.entries.find { it.name == name } }
            ?: HidSuffix.ENTER
        val parity = prefs[Keys.SERIAL_PARITY]
            ?.let { name -> SerialParity.entries.find { it.name == name } }
            ?: SerialParity.NONE
        val wifiMode = prefs[Keys.WIFI_MODE]
            ?.let { name -> WifiMode.entries.find { it.name == name } }
            ?: WifiMode.TCP_CLIENT
        val sppMode = prefs[Keys.BT_SPP_MODE]
            ?.let { name -> BtSppMode.entries.find { it.name == name } }
            ?: BtSppMode.CLIENT
        val presets = prefs[Keys.PRESET_WEIGHTS]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("0.25", "0.50", "1.00", "2.00", "5.00", "10.0")

        AppSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            activeTransport = transport,
            unit = unit,
            protocolPreset = preset,
            customTemplate = prefs[Keys.CUSTOM_TEMPLATE] ?: "{status},{mode},{sign}{weight}{unit}{crlf}",
            sendMode = sendMode,
            streamIntervalMs = prefs[Keys.STREAM_INTERVAL_MS] ?: 500,
            pollTriggers = prefs[Keys.POLL_TRIGGERS] ?: "W,P,SI,ENQ",
            hidSuffix = hidSuffix,
            hidIncludeUnit = prefs[Keys.HID_INCLUDE_UNIT] ?: false,
            serialConfig = SerialConfig(
                baudRate = prefs[Keys.SERIAL_BAUD] ?: 9600,
                dataBits = prefs[Keys.SERIAL_DATA_BITS] ?: 8,
                stopBits = prefs[Keys.SERIAL_STOP_BITS] ?: 1,
                parity = parity,
            ),
            wifiMode = wifiMode,
            wifiHost = prefs[Keys.WIFI_HOST] ?: "192.168.1.100",
            wifiPort = prefs[Keys.WIFI_PORT] ?: 8000,
            wifiBroadcast = prefs[Keys.WIFI_BROADCAST] ?: false,
            btSppMode = sppMode,
            echoModeEnabled = prefs[Keys.ECHO_MODE] ?: false,
            echoPrefix = prefs[Keys.ECHO_PREFIX] ?: false,
            presetWeights = presets,
        )
    }

    suspend fun save(settings: AppSettings) {
        context.scaleDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = settings.darkTheme
            prefs[Keys.ACTIVE_TRANSPORT] = settings.activeTransport.name
            prefs[Keys.UNIT] = settings.unit.name
            prefs[Keys.PROTOCOL_PRESET] = settings.protocolPreset.id
            prefs[Keys.CUSTOM_TEMPLATE] = settings.customTemplate
            prefs[Keys.SEND_MODE] = settings.sendMode.name
            prefs[Keys.STREAM_INTERVAL_MS] = settings.streamIntervalMs
            prefs[Keys.POLL_TRIGGERS] = settings.pollTriggers
            prefs[Keys.HID_SUFFIX] = settings.hidSuffix.name
            prefs[Keys.HID_INCLUDE_UNIT] = settings.hidIncludeUnit
            prefs[Keys.SERIAL_BAUD] = settings.serialConfig.baudRate
            prefs[Keys.SERIAL_DATA_BITS] = settings.serialConfig.dataBits
            prefs[Keys.SERIAL_STOP_BITS] = settings.serialConfig.stopBits
            prefs[Keys.SERIAL_PARITY] = settings.serialConfig.parity.name
            prefs[Keys.WIFI_MODE] = settings.wifiMode.name
            prefs[Keys.WIFI_HOST] = settings.wifiHost
            prefs[Keys.WIFI_PORT] = settings.wifiPort
            prefs[Keys.WIFI_BROADCAST] = settings.wifiBroadcast
            prefs[Keys.BT_SPP_MODE] = settings.btSppMode.name
            prefs[Keys.ECHO_MODE] = settings.echoModeEnabled
            prefs[Keys.ECHO_PREFIX] = settings.echoPrefix
            prefs[Keys.PRESET_WEIGHTS] = settings.presetWeights.joinToString(",")
        }
    }
}
