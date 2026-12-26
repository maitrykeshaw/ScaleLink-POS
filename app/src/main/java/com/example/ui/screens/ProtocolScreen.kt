package com.example.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ProtocolPreset
import com.example.data.ScaleProtocol
import com.example.data.SendMode
import com.example.ui.components.SectionLabel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalScaleColors
import com.example.viewmodel.ScaleUiState
import com.example.viewmodel.ScaleViewModel

@Composable
fun ProtocolScreen(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
    modifier: Modifier = Modifier,
) {
    val s = state.settings
    val sc = LocalScaleColors.current
    var showPresetsDialog by remember { mutableStateOf(false) }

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
            // Send Mode Card
            SectionLabel(title = "Transmission Mode")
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SendMode.entries.forEach { mode ->
                            FilterChip(
                                selected = s.sendMode == mode,
                                onClick = { viewModel.selectSendMode(mode) },
                                label = { Text(mode.label, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("send_mode_${mode.name.lowercase()}"),
                            )
                        }
                    }

                    Text(
                        text = s.sendMode.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (s.sendMode == SendMode.CONTINUOUS) {
                        SectionLabel(title = "Stream Interval")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(100, 170, 200, 500, 1000, 2000).forEach { ms ->
                                FilterChip(
                                    selected = s.streamIntervalMs == ms,
                                    onClick = { viewModel.updateStreamInterval(ms) },
                                    label = { Text("${ms}ms", fontFamily = JetBrainsMonoFamily) },
                                )
                            }
                        }
                    }

                    if (s.sendMode == SendMode.POLL_AUTO_REPLY) {
                        var triggerText by remember(s.pollTriggers) { mutableStateOf(s.pollTriggers) }
                        OutlinedTextField(
                            value = triggerText,
                            onValueChange = {
                                triggerText = it
                                viewModel.updatePollTriggers(it)
                            },
                            label = { Text("Poll Trigger Tokens (comma-separated)") },
                            supportingText = {
                                Text("Replies automatically when POS sends any matching token (ENQ = 0x05).")
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFamily),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("poll_triggers_input"),
                        )
                    }
                }
            }

            // Live frame preview card
            SectionLabel(title = "Live Output Preview")
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = sc.lcdBackground,
                border = BorderStroke(1.dp, sc.lcdBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "ASCII",
                        style = MaterialTheme.typography.labelSmall,
                        color = sc.lcdGreen.copy(alpha = 0.7f),
                    )
                    Text(
                        text = state.previewAscii,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = sc.lcdGreen,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "HEX (${state.formattedFrameBytes.size} bytes)",
                        style = MaterialTheme.typography.labelSmall,
                        color = sc.lcdCyan.copy(alpha = 0.7f),
                    )
                    Text(
                        text = state.previewHex,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp,
                        color = sc.lcdCyan,
                    )
                }
            }

            // Protocol Preset Cards
            SectionLabel(title = "Scale Protocol Presets")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProtocolPreset.entries.forEach { preset ->
                    val selected = s.protocolPreset == preset
                    val sample = ScaleProtocol.toVisibleAscii(
                        ScaleProtocol.formatFrame(
                            weight = state.displayedWeight,
                            unit = s.unit,
                            isStable = state.isStable,
                            weightMode = state.weightMode,
                            preset = preset,
                            customTemplate = s.customTemplate,
                        ),
                    )
                    Surface(
                        onClick = { viewModel.selectProtocolPreset(preset) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else sc.border,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("protocol_preset_${preset.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { viewModel.selectProtocolPreset(preset) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        preset.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    sample,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    preset.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Custom Template Editor
            SectionLabel(title = "Custom Frame Builder")
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sc.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                var templateDraft by remember(s.customTemplate) { mutableStateOf(s.customTemplate) }
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = templateDraft,
                        onValueChange = {
                            templateDraft = it
                            viewModel.updateCustomTemplate(it)
                        },
                        label = { Text("Template (supports \\r, \\n, \\x02)") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_template_input"),
                    )
                    Text(
                        "Tap a token to append:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScaleProtocol.templateTokens.forEach { (token, desc) ->
                            Surface(
                                onClick = {
                                    val next = templateDraft + token
                                    templateDraft = next
                                    viewModel.updateCustomTemplate(next)
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, sc.border),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                ) {
                                    Text(
                                        token,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        desc,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Presets Editor trigger
            OutlinedButton(
                onClick = { showPresetsDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("edit_presets_button"),
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Customize Quick Weight Presets (${s.presetWeights.joinToString(", ")})")
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showPresetsDialog) {
        var presetDraft by remember { mutableStateOf(s.presetWeights.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { showPresetsDialog = false },
            title = { Text("Quick Weight Presets") },
            text = {
                OutlinedTextField(
                    value = presetDraft,
                    onValueChange = { presetDraft = it },
                    label = { Text("Comma-separated values (up to 6)") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updatePresetWeights(presetDraft.split(','))
                        showPresetsDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPresetsDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
