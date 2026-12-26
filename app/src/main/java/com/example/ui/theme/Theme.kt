package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val Iso2GodColorScheme = darkColorScheme(
    primary = PhosphorEmerald,
    onPrimary = InkOnAccent,
    primaryContainer = PhosphorEmeraldDim,
    onPrimaryContainer = PhosphorEmeraldSoft,
    secondary = CyberCyan,
    onSecondary = CarbonVoid,
    secondaryContainer = CyberCyanDim,
    onSecondaryContainer = CyberCyan,
    tertiary = SignalAmber,
    onTertiary = CarbonVoid,
    tertiaryContainer = SignalAmberDim,
    onTertiaryContainer = SignalAmber,
    background = CarbonBase,
    onBackground = InkPrimary,
    surface = CarbonPanel,
    onSurface = InkPrimary,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CarbonVoid,
    surfaceContainerLow = CarbonBase,
    surfaceContainer = CarbonPanel,
    surfaceContainerHigh = CarbonElevated,
    surfaceContainerHighest = CarbonHighest,
    outline = CarbonStroke,
    outlineVariant = CarbonStrokeBright,
    error = SignalRed,
    onError = CarbonVoid,
    errorContainer = SignalRedDim,
    onErrorContainer = SignalRed,
)

private val Iso2GodShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun Iso2GodTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Iso2GodColorScheme,
        typography = AppTypography,
        shapes = Iso2GodShapes,
        content = content,
    )
}
