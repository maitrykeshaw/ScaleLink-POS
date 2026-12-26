package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.UsbOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BtDeviceDetails
import com.example.data.BtSppMode
import com.example.data.ConnectionStatus
import com.example.data.HidSuffix
import com.example.data.SerialParity
import com.example.data.TransportType
import com.example.data.WifiMode
import com.example.ui.components.InfoBanner
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.SectionLabel
import com.example.ui.components.statusColor
import com.example.ui.components.statusLabel
import com.example.ui.components.transportIcon
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalScaleColors
import com.example.viewmodel.ScaleUiState
import com.example.viewmodel.ScaleViewModel

@Composable
fun ConnectScreen(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
    modifier: Modifier = Modifier,
) {
    val active = state.settings.activeTransport
    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            results[Manifest.permission.BLUETOOTH_CONNECT] == true
        } else {
            true
        }
        viewModel.onBluetoothPermissionResult(granted)
    }

    val requestBtPermissions = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                ),
            )
        } else {
            viewModel.refreshEnvironment()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Transport selector strip
            SectionLabel(title = "Connection Transport")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportType.entries.forEach { type ->
                    val selected = active == type
                    val status = when (type) {
                        TransportType.USB -> state.usbStatus
                        TransportType.BT_SPP -> state.btSppStatus
                        TransportType.BT_HID -> state.btHidStatus
                        TransportType.WIFI -> state.wifiStatus
                    }
                    Surface(
                        onClick = { viewModel.selectTransport(type) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else LocalScaleColors.current.border,
                        ),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("transport_tab_${type.name.lowercase()}"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                imageVector = transportIcon(type, status is ConnectionStatus.Connected),
                                contentDescription = type.label,
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = type.shortLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            PulsingStatusDot(
                                color = statusColor(status),
                                isPulsing = status is ConnectionStatus.Connected ||
                                    status is ConnectionStatus.Listening,
                            )
                        }
                    }
                }
            }

            // Active status summary card
            ActiveConnectionCard(
                transport = active,
                status = state.activeStatus,
                onDisconnect = { viewModel.disconnectActive() },
            )

            // Dedicated transport configuration view
            when (active) {
                TransportType.USB -> UsbConnectSection(state, viewModel)
                TransportType.BT_SPP -> BtSppConnectSection(state, viewModel, requestBtPermissions)
                TransportType.BT_HID -> BtHidConnectSection(state, viewModel, requestBtPermissions)
                TransportType.WIFI -> WifiConnectSection(state, viewModel)
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ActiveConnectionCard(
    transport: TransportType,
    status: ConnectionStatus,
    onDisconnect: () -> Unit,
) {
    val sc = LocalScaleColors.current
    val accent = statusColor(status)
    val subtitle = when (status) {
        is ConnectionStatus.Connected ->
            listOf(status.endpoint, status.detail).filter { it.isNotBlank() }.joinToString(" · ")
        is ConnectionStatus.Listening -> "Listening on ${status.endpoint}"
        is ConnectionStatus.Connecting ->
            if (status.detail.isNotBlank()) "Connecting: ${status.detail}" else "Establishing link…"
        is ConnectionStatus.Error -> status.message
        ConnectionStatus.Disconnected -> "Ready to configure ${transport.label}"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PulsingStatusDot(
                color = accent,
                isPulsing = status is ConnectionStatus.Connected ||
                    status is ConnectionStatus.Listening ||
                    status is ConnectionStatus.Connecting,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${transport.label} · ${statusLabel(status)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status is ConnectionStatus.Error) sc.danger
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status.isActive) {
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, sc.danger.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = sc.danger),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("disconnect_button"),
                ) {
                    Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
            }
        }
    }
}

@Composable
private fun UsbConnectSection(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
) {
    val cfg = state.settings.serialConfig
    val baudRates = listOf(1200, 2400, 4800, 9600, 19200, 38400, 57600, 115200)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.usb_title), style = MaterialTheme.typography.titleMedium)
        IconButton(
            onClick = { viewModel.refreshEnvironment() },
            modifier = Modifier.testTag("usb_refresh_button"),
        ) {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.cd_refresh_devices),
            )
        }
    }

    // Serial parameters card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalScaleColors.current.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel(title = "Serial Port Parameters", trailing = cfg.summary)
            Text("Baud Rate", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                baudRates.forEach { baud ->
                    FilterChip(
                        selected = cfg.baudRate == baud,
                        onClick = { viewModel.updateSerialConfig(cfg.copy(baudRate = baud)) },
                        label = { Text(baud.toString(), fontFamily = JetBrainsMonoFamily) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Data", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7, 8).forEach { bits ->
                            FilterChip(
                                selected = cfg.dataBits == bits,
                                onClick = { viewModel.updateSerialConfig(cfg.copy(dataBits = bits)) },
                                label = { Text("$bits", fontFamily = JetBrainsMonoFamily) },
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Stop", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2).forEach { stop ->
                            FilterChip(
                                selected = cfg.stopBits == stop,
                                onClick = { viewModel.updateSerialConfig(cfg.copy(stopBits = stop)) },
                                label = { Text("$stop", fontFamily = JetBrainsMonoFamily) },
                            )
                        }
                    }
                }
            }
            Text("Parity", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SerialParity.entries.forEach { p ->
                    FilterChip(
                        selected = cfg.parity == p,
                        onClick = { viewModel.updateSerialConfig(cfg.copy(parity = p)) },
                        label = {
                            Text(
                                when (p) {
                                    SerialParity.NONE -> "None (N)"
                                    SerialParity.ODD -> "Odd (O)"
                                    SerialParity.EVEN -> "Even (E)"
                                },
                            )
                        },
                    )
                }
            }
        }
    }

    // Detected USB devices
    SectionLabel(title = "Attached USB Devices", trailing = "${state.usbDevices.size}")
    if (state.usbDevices.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalScaleColors.current.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.UsbOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(34.dp),
                )
                Text(
                    stringResource(R.string.usb_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.usb_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { viewModel.refreshEnvironment() },
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan USB Ports")
                }
            }
        }
    } else {
        state.usbDevices.forEach { dev ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalScaleColors.current.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dev.productLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${dev.chipFamily} · VID:PID ${dev.vidPidHex}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = { viewModel.connectUsb(dev.deviceId) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(if (dev.hasPermission) "Connect" else "Allow")
                    }
                }
            }
        }
    }
}

@Composable
private fun BtSppConnectSection(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
    onRequestPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val mode = state.settings.btSppMode

    Text(stringResource(R.string.bt_spp_title), style = MaterialTheme.typography.titleMedium)

    BluetoothPrerequisiteBanners(
        state = state,
        onRequestPermissions = onRequestPermissions,
        onOpenEnableBt = {
            runCatching { context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
        },
        onOpenSettings = {
            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        },
    )

    // Client / Server mode selector
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BtSppMode.entries.forEach { m ->
            FilterChip(
                selected = mode == m,
                onClick = { viewModel.updateBtSppMode(m) },
                label = {
                    Text(if (m == BtSppMode.CLIENT) "Connect to Scale (Client)" else "Wait for POS (Server)")
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.testTag("bt_spp_mode_${m.name.lowercase()}"),
            )
        }
    }

    if (mode == BtSppMode.SERVER) {
        var useInsecureServer by remember { mutableStateOf(false) }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalScaleColors.current.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "SPP RFCOMM Server (UUID 00001101)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "Start listening here, then select this phone from your Android POS weighing scale settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Compatibility mode (Insecure RFCOMM)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Enable if your POS fails to connect in standard mode.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = useInsecureServer,
                        onCheckedChange = { useInsecureServer = it },
                    )
                }
                Button(
                    onClick = { viewModel.startBtSppServer(insecure = useInsecureServer) },
                    enabled = state.btPermissionGranted && state.btEnabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("start_spp_server_button"),
                ) {
                    Icon(Icons.Rounded.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start Listening for POS")
                }
            }
        }
    } else {
        InfoBanner(
            icon = Icons.Rounded.Info,
            text = "Use Client mode to connect to a Bluetooth weighing scale. To connect to an Android POS terminal, switch to 'Wait for POS (Server)' above.",
            containerColor = LocalScaleColors.current.cyanContainer,
            contentColor = LocalScaleColors.current.cyan,
        )
        PairedBluetoothDevicesList(
            state = state,
            actionLabel = "Connect",
            onRefresh = { viewModel.refreshEnvironment() },
            onDeviceAction = { dev -> viewModel.connectBtSpp(dev.address) },
            onInspectDevice = { dev -> viewModel.inspectBtDevice(dev.address) },
            onOpenSettings = {
                runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            },
        )
    }

    // Live / last-connected BT SPP device details card
    val liveDetails = state.connectedBtDetails
    if (liveDetails != null) {
        BtDeviceDetailsCard(
            details = liveDetails,
            onCopyReport = { report ->
                viewModel.showMessage("Device details copied")
            },
            formatReport = { viewModel.formatBtDetailsReport(it) },
        )
    }

    // Optional dialog when inspecting any paired device before connecting
    val inspected = state.inspectedBtDetails
    if (inspected != null) {
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { viewModel.clearInspectedBtDetails() },
            title = { Text(inspected.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BtDetailsRows(details = inspected)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(viewModel.formatBtDetailsReport(inspected)))
                        viewModel.showMessage("Device details copied")
                        viewModel.clearInspectedBtDetails()
                    },
                ) {
                    Text("Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.clearInspectedBtDetails() }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
private fun BtDeviceDetailsCard(
    details: BtDeviceDetails,
    onCopyReport: (String) -> Unit,
    formatReport: (BtDeviceDetails) -> String,
) {
    val sc = LocalScaleColors.current
    val clipboard = LocalClipboardManager.current
    val badgeColor = if (details.isLiveConnection) sc.success else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (details.isLiveConnection) sc.success.copy(alpha = 0.5f) else sc.border,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bt_device_details_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (details.isLiveConnection) "CONNECTED DEVICE DETAILS" else "LAST CONNECTED DEVICE DETAILS",
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = details.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        val report = formatReport(details)
                        clipboard.setText(AnnotatedString(report))
                        onCopyReport(report)
                    },
                    modifier = Modifier.testTag("copy_bt_details_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy device details")
                }
            }

            HorizontalDivider(color = sc.border)
            BtDetailsRows(details = details)
        }
    }
}

@Composable
private fun BtDetailsRows(details: BtDeviceDetails) {
    val sc = LocalScaleColors.current
    DetailKvRow("Device Name", details.name)
    if (details.alias != details.name) {
        DetailKvRow("Alias", details.alias)
    }
    DetailKvRow("MAC Address", details.address, mono = true)
    DetailKvRow(
        "Pairing PIN / Password",
        "Protected by Android OS (not exposed)",
        valueColor = sc.amber,
    )
    DetailKvRow("Bluetooth Type", details.deviceType)
    DetailKvRow("Bond / Pair State", details.bondState)
    DetailKvRow("Device Class", "${details.majorClass} (${details.deviceClassCode})", mono = true)
    DetailKvRow("Role", details.connectionRole)
    DetailKvRow("Security Mode", details.securityMode)
    DetailKvRow("Socket Type", details.socketType, mono = true)
    if (details.maxRxPacketSize != null || details.maxTxPacketSize != null) {
        DetailKvRow(
            "Max Packet Size",
            "RX ${details.maxRxPacketSize ?: "—"} B  ·  TX ${details.maxTxPacketSize ?: "—"} B",
            mono = true,
        )
    }
    if (details.connectedAt.isNotBlank()) {
        DetailKvRow("Connected At", details.connectedAt, mono = true)
    }
    if (details.totalRxBytes > 0L) {
        DetailKvRow("Total RX Bytes", "${details.totalRxBytes} bytes", mono = true)
    }
    if (details.firstRxAscii != null) {
        HorizontalDivider(color = sc.border)
        DetailKvRow("First RX (ASCII)", details.firstRxAscii, mono = true, valueColor = sc.cyan)
        details.firstRxHex?.let { hex ->
            DetailKvRow("First RX (HEX)", hex, mono = true, valueColor = sc.cyan)
        }
    }

    HorizontalDivider(color = sc.border)
    Text(
        text = "ADVERTISED SERVICE UUIDs (${details.serviceUuids.size})",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (details.serviceUuids.isEmpty()) {
        Text(
            text = "No cached UUIDs reported by Android OS",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        details.serviceUuids.forEach { uuid ->
            Text(
                text = "• $uuid",
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    if (details.handshakeNotes.isNotEmpty()) {
        HorizontalDivider(color = sc.border)
        Text(
            text = "CONNECTION LOG",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        details.handshakeNotes.forEach { note ->
            Text(
                text = "› $note",
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DetailKvRow(
    label: String,
    value: String,
    mono: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            fontFamily = if (mono) JetBrainsMonoFamily else MaterialTheme.typography.bodyMedium.fontFamily,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
        )
    }
}

@Composable
private fun BtHidConnectSection(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
    onRequestPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val sc = LocalScaleColors.current

    Text(stringResource(R.string.bt_hid_title), style = MaterialTheme.typography.titleMedium)

    if (!state.btHidSupported) {
        InfoBanner(
            icon = Icons.Rounded.ErrorOutline,
            text = stringResource(R.string.bt_hid_unsupported),
            containerColor = sc.dangerContainer,
            contentColor = sc.danger,
        )
        return
    }

    BluetoothPrerequisiteBanners(
        state = state,
        onRequestPermissions = onRequestPermissions,
        onOpenEnableBt = {
            runCatching { context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
        },
        onOpenSettings = {
            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        },
    )

    InfoBanner(
        icon = Icons.Rounded.Info,
        text = "In HID mode, this phone acts as a real Bluetooth Keyboard. Focus the weight input box on your Android POS and tap Send Weight to type it directly.",
        containerColor = sc.cyanContainer,
        contentColor = sc.cyan,
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, sc.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel(title = "Keyboard Output Format")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HidSuffix.entries.forEach { suffix ->
                    FilterChip(
                        selected = state.settings.hidSuffix == suffix,
                        onClick = { viewModel.updateHidSuffix(suffix) },
                        label = { Text("Suffix: ${suffix.label}") },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Include unit (e.g. 1.000 kg)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Turn off if your POS weight box accepts numbers only.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.settings.hidIncludeUnit,
                    onCheckedChange = { viewModel.toggleHidIncludeUnit() },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.registerBtHid() },
                    enabled = state.btPermissionGranted && state.btEnabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("register_hid_button"),
                ) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Register HID", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { viewModel.sendHidTestPayload() },
                    enabled = state.btHidStatus is ConnectionStatus.Connected,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hid_test_send_button"),
                ) {
                    Text("Test 1.000", maxLines = 1)
                }
            }
        }
    }

    PairedBluetoothDevicesList(
        state = state,
        actionLabel = "Pair Host",
        onRefresh = { viewModel.refreshEnvironment() },
        onDeviceAction = { dev -> viewModel.connectBtHidHost(dev.address) },
        onOpenSettings = {
            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        },
    )
}

@Composable
private fun BluetoothPrerequisiteBanners(
    state: ScaleUiState,
    onRequestPermissions: () -> Unit,
    onOpenEnableBt: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val sc = LocalScaleColors.current
    if (!state.btSupported) {
        InfoBanner(
            icon = Icons.Rounded.BluetoothDisabled,
            text = "This device does not report a Bluetooth radio.",
            containerColor = sc.dangerContainer,
            contentColor = sc.danger,
        )
        return
    }
    if (!state.btPermissionGranted) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = sc.amberContainer,
            border = BorderStroke(1.dp, sc.amber.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = sc.amber)
                    Text(
                        stringResource(R.string.bt_permission_needed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = sc.amber,
                    )
                }
                Button(
                    onClick = onRequestPermissions,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("grant_bt_permission_button"),
                ) {
                    Text(stringResource(R.string.grant_permission))
                }
            }
        }
    } else if (!state.btEnabled) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = sc.amberContainer,
            border = BorderStroke(1.dp, sc.amber.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.bt_disabled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = sc.amber,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenEnableBt, modifier = Modifier.height(48.dp)) {
                        Text("Turn On Bluetooth")
                    }
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.height(48.dp)) {
                        Text("Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun PairedBluetoothDevicesList(
    state: ScaleUiState,
    actionLabel: String,
    onRefresh: () -> Unit,
    onDeviceAction: (com.example.data.BtDeviceInfo) -> Unit,
    onInspectDevice: ((com.example.data.BtDeviceInfo) -> Unit)? = null,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(
            title = "Paired Bluetooth Devices",
            trailing = "${state.pairedBtDevices.size}",
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRefresh) {
            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_refresh_devices))
        }
    }

    if (state.pairedBtDevices.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalScaleColors.current.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Bluetooth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    stringResource(R.string.bt_empty_paired),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenSettings, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.open_bluetooth_settings))
                }
            }
        }
    } else {
        state.pairedBtDevices.forEach { dev ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalScaleColors.current.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dev.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(dev.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (onInspectDevice != null) {
                        IconButton(
                            onClick = { onInspectDevice(dev) },
                            modifier = Modifier.testTag("inspect_bt_${dev.address}"),
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = "Device details",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Button(
                        onClick = { onDeviceAction(dev) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiConnectSection(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
) {
    val s = state.settings
    val clipboard = LocalClipboardManager.current
    var hostInput by remember(s.wifiHost) { mutableStateOf(s.wifiHost) }
    var portInput by remember(s.wifiPort) { mutableStateOf(s.wifiPort.toString()) }

    Text(stringResource(R.string.wifi_title), style = MaterialTheme.typography.titleMedium)

    // Local IP badge for TCP Server / two-device testing
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, LocalScaleColors.current.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("THIS DEVICE IP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = state.localIpAddress ?: "Not connected to Wi-Fi",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (state.localIpAddress != null) {
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(state.localIpAddress))
                        viewModel.showMessage("Copied ${state.localIpAddress}")
                    },
                    modifier = Modifier.testTag("copy_local_ip_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy_ip))
                }
            }
            IconButton(onClick = { viewModel.refreshEnvironment() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_refresh_devices))
            }
        }
    }

    // Mode chips
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WifiMode.entries.forEach { m ->
            FilterChip(
                selected = s.wifiMode == m,
                onClick = { viewModel.updateWifiConfig(mode = m) },
                label = { Text(m.label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.testTag("wifi_mode_${m.name.lowercase()}"),
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalScaleColors.current.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.wifiMode == WifiMode.TCP_CLIENT || (s.wifiMode == WifiMode.UDP && !s.wifiBroadcast)) {
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = {
                        hostInput = it
                        viewModel.updateWifiConfig(host = it)
                    },
                    label = { Text("POS / Receiver IP Address") },
                    placeholder = { Text("192.168.1.100") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFamily),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wifi_host_input"),
                )
            }

            OutlinedTextField(
                value = portInput,
                onValueChange = { value ->
                    val filtered = value.filter { it.isDigit() }.take(5)
                    portInput = filtered
                    filtered.toIntOrNull()?.let { port ->
                        viewModel.updateWifiConfig(port = port)
                    }
                },
                label = { Text(if (s.wifiMode == WifiMode.TCP_SERVER) "Listen Port" else "Target Port") },
                placeholder = { Text("8000") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFamily),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_port_input"),
            )

            if (s.wifiMode == WifiMode.UDP) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("UDP Broadcast (255.255.255.255)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Send weight packet to all listening POS apps on your LAN.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = s.wifiBroadcast,
                        onCheckedChange = { viewModel.updateWifiConfig(broadcast = it) },
                    )
                }
            }

            val connectLabel = when (s.wifiMode) {
                WifiMode.TCP_CLIENT -> "Connect TCP Client"
                WifiMode.TCP_SERVER -> "Start TCP Server"
                WifiMode.UDP -> "Start UDP Socket"
            }

            Button(
                onClick = { viewModel.connectWifi() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("wifi_connect_button"),
            ) {
                Icon(
                    if (state.wifiStatus is ConnectionStatus.Connected) Icons.Rounded.CheckCircle else Icons.Rounded.Wifi,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(connectLabel, fontWeight = FontWeight.Bold)
            }
        }
    }

    InfoBanner(
        icon = Icons.Rounded.Info,
        text = "Quick two-phone test: On POS/Receiver phone set TCP Server (port 8000) and open Test & Log. On Sender phone set TCP Client with that phone's IP and port 8000.",
        containerColor = LocalScaleColors.current.cyanContainer,
        contentColor = LocalScaleColors.current.cyan,
    )
}
