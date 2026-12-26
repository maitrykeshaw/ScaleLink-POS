package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.LogDirection
import com.example.data.LogEntry
import com.example.data.ScaleProtocol
import com.example.ui.components.DigitalLcdReadout
import com.example.ui.components.SectionLabel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalScaleColors
import com.example.viewmodel.ScaleUiState
import com.example.viewmodel.ScaleViewModel

private enum class LogFilter(val label: String) {
    ALL("ALL"),
    TX("TX"),
    RX("RX"),
    SYS("SYS"),
}

@Composable
fun TestLogScreen(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
    modifier: Modifier = Modifier,
) {
    val sc = LocalScaleColors.current
    val clipboard = LocalClipboardManager.current
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    var hexView by remember { mutableStateOf(false) }
    var rawInput by remember { mutableStateOf("W\\r\\n") }
    var rawAsHex by remember { mutableStateOf(false) }

    val filteredLogs = remember(state.logs, filter) {
        when (filter) {
            LogFilter.ALL -> state.logs
            LogFilter.TX -> state.logs.filter { it.direction == LogDirection.TX }
            LogFilter.RX -> state.logs.filter { it.direction == LogDirection.RX }
            LogFilter.SYS -> state.logs.filter { it.direction == LogDirection.SYS || it.direction == LogDirection.ERR }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Built-in Live Receiver Monitor
            val rx = state.latestReceivedWeight
            DigitalLcdReadout(
                valueText = rx?.weightValue ?: "---.---",
                unitLabel = rx?.unit ?: state.settings.unit.symbol,
                primaryBadge = "RECEIVER",
                secondaryBadge = when (rx?.isStable) {
                    true -> "STABLE"
                    false -> "UNSTABLE"
                    null -> "WAITING"
                },
                accentColor = sc.lcdCyan,
                subLeft = if (rx != null) "RAW: ${rx.rawText}" else "Connect USB, BT SPP, or Wi-Fi to inspect incoming POS/scale data",
                subRight = rx?.let { "${it.source} · ${it.timestamp.substringBefore('.')}" } ?: "RX ${state.rxCount}",
                modifier = Modifier.testTag("receiver_lcd_display"),
            )

            // Echo Test Mode Card + Quick Poll row
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (state.settings.echoModeEnabled) sc.cyanContainer.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (state.settings.echoModeEnabled) 1.5.dp else 1.dp,
                    color = if (state.settings.echoModeEnabled) sc.cyan else sc.border,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = if (state.settings.echoModeEnabled) sc.cyan
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text(
                                    stringResource(R.string.echo_mode_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Echoed: ${state.echoCount} packet(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.settings.echoModeEnabled) sc.cyan
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = state.settings.echoModeEnabled,
                            onCheckedChange = { viewModel.toggleEchoMode(it) },
                            modifier = Modifier.testTag("echo_mode_switch"),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = state.settings.echoPrefix,
                            onClick = { viewModel.toggleEchoPrefix(!state.settings.echoPrefix) },
                            label = { Text("Prefix \"ECHO:\"") },
                            enabled = state.settings.echoModeEnabled,
                        )
                        OutlinedButton(
                            onClick = { viewModel.sendRawPacket("W\\r\\n", asHex = false) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp).testTag("poll_w_button"),
                        ) {
                            Text("Poll W", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { viewModel.sendRawPacket("P\\r\\n", asHex = false) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp).testTag("poll_p_button"),
                        ) {
                            Text("Poll P", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { viewModel.sendRawPacket("05", asHex = true) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp).testTag("poll_enq_button"),
                        ) {
                            Text("ENQ", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Console filter + actions toolbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LogFilter.entries.forEach { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.label, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                    FilterChip(
                        selected = hexView,
                        onClick = { hexView = !hexView },
                        label = { Text(if (hexView) "HEX" else "ASCII", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                        modifier = Modifier.testTag("toggle_hex_view_chip"),
                    )
                }
                IconButton(
                    onClick = {
                        val exported = viewModel.buildLogsExportText()
                        if (exported.isNotBlank()) {
                            clipboard.setText(AnnotatedString(exported))
                            viewModel.showMessage("Console logs copied")
                        }
                    },
                    modifier = Modifier.testTag("copy_logs_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy_logs), modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = { viewModel.clearLogs() },
                    modifier = Modifier.testTag("clear_logs_button"),
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.cd_clear_logs), modifier = Modifier.size(22.dp))
                }
            }

            // Scrollable live console
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = sc.lcdBackground,
                border = BorderStroke(1.dp, sc.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (filteredLogs.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.console_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filteredLogs, key = { it.id }) { entry ->
                            LogRow(entry = entry, hexView = hexView)
                        }
                    }
                }
            }

            // Raw TX packet send bar
            SectionLabel(title = "Manual Raw Send", trailing = if (rawAsHex) "HEX" else "ASCII")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = rawAsHex,
                    onClick = { rawAsHex = !rawAsHex },
                    label = { Text(if (rawAsHex) "HEX" else "ASC", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                    modifier = Modifier.height(48.dp),
                )
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    placeholder = { Text(if (rawAsHex) "02 57 0D" else "W\\r\\n") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("raw_tx_input"),
                )
                Surface(
                    onClick = { viewModel.sendRawPacket(rawInput, rawAsHex) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("raw_tx_send_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.cd_send_raw),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRow(
    entry: LogEntry,
    hexView: Boolean,
) {
    val sc = LocalScaleColors.current
    val dirColor = when (entry.direction) {
        LogDirection.TX -> if (entry.isEcho) sc.lcdAmber else sc.lcdGreen
        LogDirection.RX -> sc.lcdCyan
        LogDirection.SYS -> MaterialTheme.colorScheme.onSurfaceVariant
        LogDirection.ERR -> sc.lcdRed
    }
    val payload = if (hexView) ScaleProtocol.toHexString(entry.bytes) else entry.displayText

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(dirColor.copy(alpha = 0.18f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(
                text = entry.direction.name,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = dirColor,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = entry.transport,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = dirColor.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.timestamp,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
            Text(
                text = payload,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                color = dirColor.copy(alpha = 0.96f),
                lineHeight = 16.sp,
            )
        }
    }
}
