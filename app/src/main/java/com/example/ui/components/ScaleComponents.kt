package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ConnectionStatus
import com.example.data.TransportType
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalScaleColors

fun transportIcon(type: TransportType, connected: Boolean = false): ImageVector = when (type) {
    TransportType.USB -> Icons.Rounded.Usb
    TransportType.BT_SPP -> if (connected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth
    TransportType.BT_HID -> Icons.Rounded.Keyboard
    TransportType.WIFI -> Icons.Rounded.Wifi
}

@Composable
fun statusColor(status: ConnectionStatus): Color {
    val sc = LocalScaleColors.current
    return when (status) {
        is ConnectionStatus.Connected -> sc.success
        is ConnectionStatus.Listening -> sc.cyan
        is ConnectionStatus.Connecting -> sc.amber
        is ConnectionStatus.Error -> sc.danger
        ConnectionStatus.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
fun statusLabel(status: ConnectionStatus): String = when (status) {
    is ConnectionStatus.Connected -> "ONLINE"
    is ConnectionStatus.Listening -> "LISTEN"
    is ConnectionStatus.Connecting -> "LINKING"
    is ConnectionStatus.Error -> "ERROR"
    ConnectionStatus.Disconnected -> "OFFLINE"
}

@Composable
fun PulsingStatusDot(
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "status_pulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )
    Box(
        modifier = modifier
            .size(10.dp)
            .alpha(if (isPulsing) pulseAlpha else 1f)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun ConnectionStatusPill(
    transport: TransportType,
    status: ConnectionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = statusColor(status)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f)),
        modifier = modifier.testTag("connection_status_pill"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            PulsingStatusDot(
                color = dotColor,
                isPulsing = status is ConnectionStatus.Connected ||
                    status is ConnectionStatus.Listening ||
                    status is ConnectionStatus.Connecting,
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = transportIcon(transport, status is ConnectionStatus.Connected),
                contentDescription = transport.label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${transport.shortLabel} · ${statusLabel(status)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun DigitalLcdReadout(
    valueText: String,
    unitLabel: String,
    primaryBadge: String,
    secondaryBadge: String,
    accentColor: Color,
    subLeft: String,
    subRight: String,
    packetPreview: String? = null,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val sc = LocalScaleColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = sc.lcdBackground,
        border = BorderStroke(1.5.dp, if (isStreaming) accentColor.copy(alpha = 0.8f) else sc.lcdBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle instrument oscilloscope/LCD dot-grid drawn behind digits
            Canvas(
                modifier = Modifier.matchParentSize(),
            ) {
                val step = 20.dp.toPx()
                val gridColor = accentColor.copy(alpha = 0.05f)
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.72f, size.height * 0.45f),
                        radius = size.width * 0.75f,
                    ),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                // Top LCD flag strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LcdFlagChip(text = primaryBadge, color = accentColor, filled = true)
                        LcdFlagChip(text = secondaryBadge, color = accentColor, filled = false)
                        if (isStreaming) {
                            LcdFlagChip(text = "LIVE TX", color = sc.lcdAmber, filled = true)
                        }
                    }
                    Text(
                        text = subRight,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Main phosphor numeric display
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = valueText,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 50.sp,
                        lineHeight = 52.sp,
                        letterSpacing = (-1.5).sp,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("lcd_weight_display"),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = unitLabel,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 22.sp,
                        color = accentColor.copy(alpha = 0.85f),
                        modifier = Modifier.padding(bottom = 7.dp),
                    )
                }

                if (subLeft.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subLeft,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor.copy(alpha = 0.65f),
                        maxLines = 1,
                    )
                }

                if (packetPreview != null) {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentColor.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "TX",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = packetPreview,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                color = accentColor.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LcdFlagChip(
    text: String,
    color: Color,
    filled: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (filled) color.copy(alpha = 0.2f) else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp,
            color = color.copy(alpha = if (filled) 1f else 0.72f),
        )
    }
}

@Composable
fun SectionLabel(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.0.sp,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun InfoBanner(
    icon: ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
