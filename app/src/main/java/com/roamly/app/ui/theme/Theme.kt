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
    primary = SunsetCoral,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0D8),
    onPrimaryContainer = Color(0xFF5A1300),
    secondary = PlumDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEBDDFB),
    onSecondaryContainer = Color(0xFF2A1040),
    tertiary = LagoonTeal,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF5EF),
    onTertiaryContainer = Color(0xFF00352F),
    background = CreamBackground,
    onBackground = Color(0xFF2A1F2D),
    surface = CreamBackground,
    onSurface = Color(0xFF2A1F2D),
    surfaceVariant = Color(0xFFF3E7E0),
    onSurfaceVariant = Color(0xFF6B5A5F),
    outline = Color(0xFFA08F93),
    outlineVariant = Color(0xFFE8D9D2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFBF8),
    surfaceContainer = Color(0xFFFCEFE7),
    surfaceContainerHigh = Color(0xFFF9E8DE),
    surfaceContainerHighest = Color(0xFFF5E0D4),
)

private val DarkColors = darkColorScheme(
    primary = SunsetCoralLight,
    onPrimary = Color(0xFF5A1300),
    primaryContainer = Color(0xFF8A2A12),
    onPrimaryContainer = Color(0xFFFFE0D8),
    secondary = PlumLight,
    onSecondary = Color(0xFF2A1040),
    secondaryContainer = Color(0xFF51307A),
    onSecondaryContainer = Color(0xFFEBDDFB),
    tertiary = LagoonTealLight,
    onTertiary = Color(0xFF00352F),
    tertiaryContainer = Color(0xFF00524A),
    onTertiaryContainer = Color(0xFFCDF5EF),
    background = NightBackground,
    onBackground = Color(0xFFF1E6EE),
    surface = NightBackground,
    onSurface = Color(0xFFF1E6EE),
    surfaceVariant = Color(0xFF3A2D44),
    onSurfaceVariant = Color(0xFFCFC0D2),
    outline = Color(0xFF998B9E),
    outlineVariant = Color(0xFF4A3B55),
    surfaceContainerLowest = Color(0xFF110B18),
    surfaceContainerLow = Color(0xFF1F1729),
    surfaceContainer = Color(0xFF251C30),
    surfaceContainerHigh = Color(0xFF2E233B),
    surfaceContainerHighest = Color(0xFF382C46),
)

private val RoamlyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

/** The brand gradient used for headers and highlights. */
val RoamlyGradient: Brush = Brush.linearGradient(listOf(SunsetGold, SunsetCoral, SunsetPink))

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

/** A deeper gradient for hero areas and photo scrims. */
val RoamlyDeepGradient: Brush = Brush.linearGradient(listOf(SunsetCoral, SunsetPink, PlumDeep))
