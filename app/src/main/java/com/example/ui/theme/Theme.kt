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
data class DashboardExtendedColors(
    val isDark: Boolean,
    val statusCaution: Color,
    val statusCautionContainer: Color,
    val switchOffTrack: Color,
    val switchOffBorder: Color,
    val switchOnTrack: Color,
    val switchOnThumb: Color,
    val hurBgEdge: Color,
    val hurBgGlow: Color,
    val exitButtonBg: Color,
    val exitButtonFg: Color,
    val inkTertiary: Color,
    val cardBorder: Color,
)

private val NightExtendedColors = DashboardExtendedColors(
    isDark = true,
    statusCaution = StatusCaution,
    statusCautionContainer = StatusCautionContainer,
    switchOffTrack = CoolwalkSwitchOffTrack,
    switchOffBorder = CoolwalkSwitchOffBorder,
    switchOnTrack = CoolwalkSwitchOnTrack,
    switchOnThumb = CoolwalkSwitchOnThumb,
    hurBgEdge = HurBgEdge,
    hurBgGlow = HurBgGlow,
    exitButtonBg = TileExitBg.copy(alpha = 0.85f),
    exitButtonFg = InkPrimary,
    inkTertiary = InkTertiary,
    cardBorder = Color.Transparent,
)

private val DayExtendedColors = DashboardExtendedColors(
    isDark = false,
    statusCaution = DayCaution,
    statusCautionContainer = DayCautionContainer,
    switchOffTrack = DaySwitchOffTrack,
    switchOffBorder = DaySwitchOffBorder,
    switchOnTrack = DaySwitchOnTrack,
    switchOnThumb = DaySwitchOnThumb,
    hurBgEdge = DayHurBgEdge,
    hurBgGlow = DayHurBgGlow,
    exitButtonBg = DayExitBg,
    exitButtonFg = Color.White,
    inkTertiary = DayInkTertiary,
    cardBorder = DayBorder,
)

val LocalDashboardColors = staticCompositionLocalOf { NightExtendedColors }

private val NightColorScheme = darkColorScheme(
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

private val DayColorScheme = lightColorScheme(
    primary = DayPrimary,
    onPrimary = DayOnPrimary,
    primaryContainer = DayPrimaryContainer,
    onPrimaryContainer = DayOnPrimaryContainer,
    secondary = DaySecondary,
    onSecondary = DayOnSecondary,
    secondaryContainer = DayHigh,
    onSecondaryContainer = DayInkPrimary,
    tertiary = DayEmerald,
    onTertiary = Color.White,
    tertiaryContainer = DayEmeraldContainer,
    onTertiaryContainer = DayEmerald,
    background = DayCanvas,
    onBackground = DayInkPrimary,
    surface = DaySurface,
    onSurface = DayInkPrimary,
    surfaceVariant = DayElevated,
    onSurfaceVariant = DayInkSecondary,
    outline = DayBorder,
    outlineVariant = DayHigh,
    error = DayCrimson,
    onError = Color.White,
    errorContainer = DayCrimsonContainer,
    onErrorContainer = DayCrimson,
)

private val OpenHeadunitShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),      // Signature Coolwalk rounded card corners
    extraLarge = RoundedCornerShape(28.dp), // Launcher squircle radius
)

@Composable
fun OpenHeadunitTheme(
    isDarkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (isDarkTheme) NightColorScheme else DayColorScheme
    val extendedColors = if (isDarkTheme) NightExtendedColors else DayExtendedColors

    CompositionLocalProvider(LocalDashboardColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OpenHeadunitTypography,
            shapes = OpenHeadunitShapes,
            content = content,
        )
    }
}
