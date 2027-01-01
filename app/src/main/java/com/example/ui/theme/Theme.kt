package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val OpenHeadunitColorScheme = darkColorScheme(
    primary = SignalAmber,
    onPrimary = CoolwalkSwitchOnThumb,
    primaryContainer = SignalAmberContainer,
    onPrimaryContainer = SignalAmberOnContainer,
    secondary = CoolwalkTeal,
    onSecondary = InkPrimary,
    secondaryContainer = CarbonHigh,
    onSecondaryContainer = InkPrimary,
    tertiary = StatusEmerald,
    onTertiary = OledBlack,
    tertiaryContainer = StatusEmeraldContainer,
    onTertiaryContainer = StatusEmerald,
    background = OledBlack,
    onBackground = InkPrimary,
    surface = CarbonSurface,
    onSurface = InkPrimary,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = InkSecondary,
    outline = HairlineBorder,
    outlineVariant = CarbonHigh,
    error = StatusCrimson,
    onError = OledBlack,
    errorContainer = StatusCrimsonContainer,
    onErrorContainer = StatusCrimson,
)

private val OpenHeadunitShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),      // Signature Coolwalk rounded card corners
    extraLarge = RoundedCornerShape(28.dp), // Launcher squircle radius
)

@Composable
fun OpenHeadunitTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = OpenHeadunitColorScheme,
        typography = OpenHeadunitTypography,
        shapes = OpenHeadunitShapes,
        content = content,
    )
}
