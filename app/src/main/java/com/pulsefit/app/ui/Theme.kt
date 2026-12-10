package com.pulsefit.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * PulseFit "midnight glow" theme: near-black canvas, graphite cards, and saturated
 * per-metric colours that glow (inspired by watch-complication widgets).
 * The app is intentionally dark-only — the glow and glass effects need a dark canvas.
 */

object Palette {
    val Canvas = Color(0xFF07080A)
    val Card = Color(0xFF131518)
    val CardHigh = Color(0xFF1B1E22)
    val Stroke = Color(0x1FFFFFFF)
    val TextPrimary = Color(0xFFF5F6F8)
    val TextSecondary = Color(0xFF8E949E)
    val TextTertiary = Color(0xFF5B616B)
}

@Immutable
data class MetricColors(
    val steps: Color,
    val calories: Color,
    val active: Color,
    val heart: Color,
    val sleep: Color,
    val oxygen: Color,
    val distance: Color,
    val battery: Color,
)

private val Metrics = MetricColors(
    steps = Color(0xFFB7F34A),     // lime, like the steps capsule
    calories = Color(0xFFFF5D8F),  // magenta-pink
    active = Color(0xFF2EF2E0),    // cyan
    heart = Color(0xFFFF3B45),     // red glow
    sleep = Color(0xFF8C7BFF),     // violet
    oxygen = Color(0xFF3FA2FF),    // sky blue
    distance = Color(0xFFFFB13B),  // amber
    battery = Color(0xFF34E07A),   // green
)

val LocalMetricColors = staticCompositionLocalOf { Metrics }

// Light, Pixel-style scheme: dialogs, text fields and switches follow the same look as the screens.
private val Scheme = androidx.compose.material3.lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF5B5F71),
    secondaryContainer = Color(0xFFDFE2F5),
    onSecondaryContainer = Color(0xFF181B2B),
    tertiary = Color(0xFF146C2E),
    tertiaryContainer = Color(0xFFC4EED0),
    error = Color(0xFFB3261E),
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF1B1C1F),
    surface = Color(0xFFF4F6FB),
    onSurface = Color(0xFF1B1C1F),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44474F),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F8FC),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE9EBF2),
)

val PulseFitShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val Base = Typography()
val PulseFitTypography = Typography(
    displayLarge = Base.displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp),
    displayMedium = Base.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
)

@Composable
fun PulseFitTheme(dark: Boolean = androidx.compose.foundation.isSystemInDarkTheme(), content: @Composable () -> Unit) {
    Bright.dark = dark
    CompositionLocalProvider(LocalMetricColors provides Metrics) {
        MaterialTheme(
            colorScheme = if (dark) androidx.compose.material3.darkColorScheme(
                primary = Bright.BlueDeep, surface = Bright.Card, background = Bright.CanvasBottom,
                onSurface = Bright.Ink, surfaceContainerHigh = Bright.Card,
            ) else Scheme,
            shapes = PulseFitShapes,
            typography = PulseFitTypography,
        ) {
            // Default text/icon colour for everything not given an explicit colour.
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Bright.Ink, content = content)
        }
    }
}
