package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class ScaleColors(
    val lcdBackground: Color,
    val lcdBorder: Color,
    val lcdGreen: Color,
    val lcdAmber: Color,
    val lcdCyan: Color,
    val lcdRed: Color,
    val amber: Color,
    val amberContainer: Color,
    val cyan: Color,
    val cyanContainer: Color,
    val success: Color,
    val successContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val border: Color,
)

val LocalScaleColors = staticCompositionLocalOf {
    DarkScaleColors
}

private val DarkScaleColors = ScaleColors(
    lcdBackground = LcdScreenDark,
    lcdBorder = LcdScreenBorderDark,
    lcdGreen = PhosphorEmerald,
    lcdAmber = SignalAmber,
    lcdCyan = SignalCyan,
    lcdRed = SignalRed,
    amber = SignalAmber,
    amberContainer = SignalAmberContainer,
    cyan = SignalCyan,
    cyanContainer = SignalCyanContainer,
    success = PhosphorEmerald,
    successContainer = PhosphorEmeraldContainer,
    danger = SignalRed,
    dangerContainer = SignalRedContainer,
    border = HairlineBorder,
)

private val LightScaleColors = ScaleColors(
    lcdBackground = LcdScreenLight,
    lcdBorder = Color(0xFF1F382B),
    lcdGreen = PhosphorEmerald,
    lcdAmber = SignalAmber,
    lcdCyan = SignalCyan,
    lcdRed = SignalRed,
    amber = LabAmber,
    amberContainer = LabAmberContainer,
    cyan = LabCyan,
    cyanContainer = LabCyanContainer,
    success = LabEmerald,
    successContainer = LabEmeraldContainer,
    danger = LabRed,
    dangerContainer = LabRedContainer,
    border = LabBorder,
)

private val ScaleDarkColorScheme = darkColorScheme(
    primary = PhosphorEmerald,
    onPrimary = Color(0xFF041A0E),
    primaryContainer = PhosphorEmeraldContainer,
    onPrimaryContainer = PhosphorEmerald,
    secondary = SignalCyan,
    onSecondary = Color(0xFF041923),
    secondaryContainer = SignalCyanContainer,
    onSecondaryContainer = SignalCyan,
    tertiary = SignalAmber,
    onTertiary = Color(0xFF231700),
    tertiaryContainer = SignalAmberContainer,
    onTertiaryContainer = SignalAmber,
    background = GraphiteBg,
    onBackground = InkDark,
    surface = GunmetalSurface,
    onSurface = InkDark,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = GraphiteBg,
    surfaceContainerLow = Color(0xFF12171E),
    surfaceContainer = GunmetalSurface,
    surfaceContainerHigh = SlateSurfaceVariant,
    surfaceContainerHighest = SteelSurfaceHigh,
    outline = HairlineBorder,
    outlineVariant = Color(0xFF232B36),
    error = SignalRed,
    onError = Color(0xFF2A0406),
    errorContainer = SignalRedContainer,
    onErrorContainer = SignalRed,
)

private val ScaleLightColorScheme = lightColorScheme(
    primary = LabEmerald,
    onPrimary = Color.White,
    primaryContainer = LabEmeraldContainer,
    onPrimaryContainer = Color(0xFF004D27),
    secondary = LabCyan,
    onSecondary = Color.White,
    secondaryContainer = LabCyanContainer,
    onSecondaryContainer = Color(0xFF034E77),
    tertiary = LabAmber,
    onTertiary = Color.White,
    tertiaryContainer = LabAmberContainer,
    onTertiaryContainer = Color(0xFF6B3100),
    background = LabBg,
    onBackground = InkLight,
    surface = LabSurface,
    onSurface = InkLight,
    surfaceVariant = LabSurfaceVariant,
    onSurfaceVariant = InkLightMuted,
    surfaceContainerLowest = LabSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = LabSurfaceVariant,
    surfaceContainerHigh = LabSurfaceHigh,
    surfaceContainerHighest = Color(0xFFD0DBE6),
    outline = LabBorder,
    outlineVariant = Color(0xFFDDE5EE),
    error = LabRed,
    onError = Color.White,
    errorContainer = LabRedContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val ScaleShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun ScaleLinkTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) ScaleDarkColorScheme else ScaleLightColorScheme
    val extendedColors = if (darkTheme) DarkScaleColors else LightScaleColors

    CompositionLocalProvider(LocalScaleColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ScaleTypography,
            shapes = ScaleShapes,
            content = content,
        )
    }
}
