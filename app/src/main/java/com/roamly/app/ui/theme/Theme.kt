package com.roamly.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = HorizonBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF001B5C),
    secondary = SunsetOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE3D6),
    onSecondaryContainer = Color(0xFF4A1700),
    tertiary = LagoonTeal,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC9F4EA),
    onTertiaryContainer = Color(0xFF00382F),
    background = DaylightBackground,
    onBackground = Color(0xFF111827),
    surface = DaylightBackground,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE6EBF5),
    onSurfaceVariant = Color(0xFF4A5468),
    outline = Color(0xFF8A94A8),
    outlineVariant = Color(0xFFD3DAE8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEFF3FA),
    surfaceContainerHigh = Color(0xFFE8EDF7),
    surfaceContainerHighest = Color(0xFFE1E7F3),
)

private val DarkColors = darkColorScheme(
    primary = HorizonBlueLight,
    onPrimary = Color(0xFF002B7A),
    primaryContainer = Color(0xFF173C9C),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = SunsetOrangeLight,
    onSecondary = Color(0xFF5A1D00),
    secondaryContainer = Color(0xFF7A3000),
    onSecondaryContainer = Color(0xFFFFE3D6),
    tertiary = LagoonTealLight,
    onTertiary = Color(0xFF00382F),
    tertiaryContainer = Color(0xFF005144),
    onTertiaryContainer = Color(0xFFC9F4EA),
    background = NightBackground,
    onBackground = Color(0xFFE6EBF5),
    surface = NightBackground,
    onSurface = Color(0xFFE6EBF5),
    surfaceVariant = Color(0xFF273045),
    onSurfaceVariant = Color(0xFFC0C9DD),
    outline = Color(0xFF8A94A8),
    outlineVariant = Color(0xFF3A4560),
    surfaceContainerLowest = Color(0xFF080D18),
    surfaceContainerLow = Color(0xFF121A2B),
    surfaceContainer = Color(0xFF172033),
    surfaceContainerHigh = Color(0xFF1D283D),
    surfaceContainerHighest = Color(0xFF243048),
)

private val RoamlyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

/** The brand gradient used for headers and highlights. */
val RoamlyGradient: Brush = Brush.linearGradient(listOf(HorizonSky, HorizonBlue, HorizonViolet))

/** Brand colors are used instead of dynamic (wallpaper) color to keep Roamly's identity. */
@Composable
fun RoamlyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = RoamlyTypography,
        shapes = RoamlyShapes,
        content = content,
    )
}
