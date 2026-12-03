package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TacticalDarkColorScheme = darkColorScheme(
    primary = SignalOrange,
    onPrimary = ChassisDeep,
    primaryContainer = SignalOrangeDim,
    onPrimaryContainer = SignalOrangeGlow,
    secondary = SignalEmerald,
    onSecondary = ChassisDeep,
    secondaryContainer = SignalEmeraldDim,
    onSecondaryContainer = SignalEmerald,
    tertiary = SignalAmber,
    onTertiary = ChassisDeep,
    error = SignalRed,
    onError = TextPrimary,
    errorContainer = SignalRedDim,
    onErrorContainer = SignalRed,
    background = ChassisDeep,
    onBackground = TextPrimary,
    surface = PanelSurface,
    onSurface = TextPrimary,
    surfaceVariant = PanelElevated,
    onSurfaceVariant = TextSecondary,
    outline = PanelBorder,
    outlineVariant = ChassisDark
)

val WalkieShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun WalkieNetTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TacticalDarkColorScheme,
        typography = AppTypography,
        shapes = WalkieShapes,
        content = content
    )
}
