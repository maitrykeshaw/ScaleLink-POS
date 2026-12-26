package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ScaleProtocol
import com.example.data.ScaleUnit
import com.example.data.SendMode
import com.example.data.TransportType
import com.example.data.WeightMode
import com.example.ui.components.DigitalLcdReadout
import com.example.ui.components.SectionLabel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalScaleColors
import com.example.viewmodel.ScaleUiState
import com.example.viewmodel.ScaleViewModel

@Composable
fun ScaleScreen(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val isWide = maxWidth >= 680.dp
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DisplayAndControlsColumn(state, viewModel)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KeypadAndSendColumn(state, viewModel)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .align(Alignment.TopCenter)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DisplayAndControlsColumn(state, viewModel)
                KeypadAndSendColumn(state, viewModel)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun DisplayAndControlsColumn(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
) {
    val sc = LocalScaleColors.current
    val settings = state.settings
    val displayNumber = ScaleProtocol.formatWeightNumber(
        value = state.displayedWeight,
        decimals = settings.unit.defaultDecimals,
    )
    val signedText = if (state.displayedWeight < -0.00001) "-$displayNumber" else displayNumber

    val lcdAccent = when {
        state.isHold || !state.isStable -> sc.lcdAmber
        else -> sc.lcdGreen
    }
    val subLeft = buildString {
        if (state.weightMode == WeightMode.NET) {
            val tareStr = ScaleProtocol.formatWeightNumber(state.tareOffset, settings.unit.defaultDecimals)
            append("TARE -$tareStr ${settings.unit.symbol}  ·  GROSS ${ScaleProtocol.formatWeightNumber(state.grossWeight, settings.unit.defaultDecimals)}")
        } else {
            append(
                if (settings.activeTransport == TransportType.BT_HID) {
                    "HID KEYBOARD · SUFFIX ${settings.hidSuffix.label.uppercase()}"
                } else {
                    "FORMAT: ${settings.protocolPreset.displayName.uppercase()}"
                },
            )
        }
    }
    val subRight = when (settings.sendMode) {
        SendMode.MANUAL -> "MANUAL"
        SendMode.CONTINUOUS -> "STREAM ${settings.streamIntervalMs}ms"
        SendMode.POLL_AUTO_REPLY -> "AUTO-REPLY"
    }

    DigitalLcdReadout(
        valueText = signedText,
        unitLabel = settings.unit.symbol,
        primaryBadge = if (state.isHold) "HOLD" else if (state.isStable) "STABLE" else "UNSTABLE",
        secondaryBadge = state.weightMode.label,
        accentColor = lcdAccent,
        subLeft = subLeft,
        subRight = subRight,
        packetPreview = state.previewAscii,
        isStreaming = state.isStreaming,
    )

    // Function strip: ZERO / TARE / STABLE / GROSS-NET
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScaleActionKey(
            label = stringResource(R.string.zero),
            active = false,
            onClick = { viewModel.zeroScale() },
            modifier = Modifier.weight(1f).testTag("zero_button"),
        )
        ScaleActionKey(
            label = stringResource(R.string.tare),
            active = state.weightMode == WeightMode.NET,
            onClick = { viewModel.tareScale() },
            modifier = Modifier.weight(1f).testTag("tare_button"),
        )
        ScaleActionKey(
            label = if (state.isStable) "STABLE" else "UNSTB",
            active = !state.isStable,
            isWarning = !state.isStable,
            onClick = { viewModel.toggleStable() },
            modifier = Modifier.weight(1f).testTag("stable_toggle_button"),
        )
        ScaleActionKey(
            label = state.weightMode.label,
            active = state.weightMode == WeightMode.NET,
            onClick = { viewModel.toggleWeightMode() },
            modifier = Modifier.weight(1f).testTag("gross_net_button"),
        )
    }

    // Units + fine step adjustment
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ScaleUnit.entries.forEach { unit ->
                val selected = settings.unit == unit
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectUnit(unit) },
                    label = {
                        Text(
                            text = unit.symbol,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.testTag("unit_chip_${unit.symbol}"),
                )
            }
        }
        val step = if (settings.unit == ScaleUnit.G) 10.0 else 0.1
        OutlinedButton(
            onClick = { viewModel.adjustWeight(-step) },
            shape = RoundedCornerShape(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(48.dp).testTag("step_minus_button"),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "Decrease weight", modifier = Modifier.size(18.dp))
        }
        OutlinedButton(
            onClick = { viewModel.adjustWeight(step) },
            shape = RoundedCornerShape(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(48.dp).testTag("step_plus_button"),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Increase weight", modifier = Modifier.size(18.dp))
        }
    }

    // Quick preset weight chips
    SectionLabel(title = "Quick Presets", trailing = settings.unit.symbol)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        settings.presetWeights.forEach { preset ->
            Surface(
                onClick = { viewModel.setPresetWeight(preset) },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, LocalScaleColors.current.border),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("preset_chip_$preset"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Text(
                        text = "$preset ${settings.unit.symbol}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadAndSendColumn(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
) {
    val haptic = LocalHapticFeedback.current
    val rows = listOf(
        listOf("7", "8", "9"),
        listOf("4", "5", "6"),
        listOf("1", "2", "3"),
        listOf(".", "0", "BACK"),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { key ->
                    if (key == "BACK") {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onKeypadBackspace()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, LocalScaleColors.current.border),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("keypad_backspace"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = stringResource(R.string.cd_backspace),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onKeypadDigit(key)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, LocalScaleColors.current.border),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("keypad_$key"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Text(
                                    text = key,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 22.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Primary Send / Stream Button
    val sc = LocalScaleColors.current
    val sendMode = state.settings.sendMode
    val isStop = sendMode == SendMode.CONTINUOUS && state.isStreaming
    val buttonContainer = if (isStop) sc.danger else MaterialTheme.colorScheme.primary
    val buttonContent = if (isStop) sc.lcdBackground else MaterialTheme.colorScheme.onPrimary
    val buttonText = when {
        isStop -> stringResource(R.string.stop_stream)
        sendMode == SendMode.CONTINUOUS -> stringResource(R.string.start_stream)
        else -> stringResource(R.string.send_weight)
    }
    val buttonIcon = when {
        isStop -> Icons.Rounded.Stop
        sendMode == SendMode.CONTINUOUS -> Icons.Rounded.PlayArrow
        else -> Icons.AutoMirrored.Rounded.Send
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.triggerPrimarySendAction()
            },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = buttonContainer,
                contentColor = buttonContent,
            ),
            modifier = Modifier
                .weight(1f)
                .height(58.dp)
                .testTag("primary_send_button"),
        ) {
            Icon(buttonIcon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = buttonText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Quick Hold button
        OutlinedButton(
            onClick = { viewModel.toggleHold() },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
                1.dp,
                if (state.isHold) sc.amber else LocalScaleColors.current.border,
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (state.isHold) sc.amberContainer else MaterialTheme.colorScheme.surface,
                contentColor = if (state.isHold) sc.amber else MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier
                .height(58.dp)
                .testTag("hold_button"),
        ) {
            Icon(Icons.Rounded.Pause, contentDescription = "Hold weight", modifier = Modifier.size(20.dp))
        }
    }

    // Compact counters strip
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "TX ${state.txCount}  ·  RX ${state.rxCount}  ·  ECHO ${state.echoCount}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = if (state.settings.echoModeEnabled) "ECHO ON" else sendMode.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (state.settings.echoModeEnabled) sc.cyan else MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ScaleActionKey(
    label: String,
    active: Boolean,
    isWarning: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sc = LocalScaleColors.current
    val bg = when {
        active && isWarning -> sc.amberContainer
        active -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        active && isWarning -> sc.amber
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val border = when {
        active && isWarning -> sc.amber.copy(alpha = 0.6f)
        active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        else -> sc.border
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier.height(48.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
