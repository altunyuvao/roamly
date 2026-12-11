package com.roamly.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = OceanTeal40,
    onPrimary = Color.White,
    primaryContainer = OceanTealContainerLight,
    onPrimaryContainer = Color(0xFF002020),
    secondary = SunsetCoral40,
    onSecondary = Color.White,
    secondaryContainer = SunsetCoralContainerLight,
    onSecondaryContainer = Color(0xFF3D0600),
    tertiary = Sand40,
    onTertiary = Color.White,
    tertiaryContainer = SandContainerLight,
    onTertiaryContainer = Color(0xFF261900),
    background = CloudBackground,
    surface = CloudBackground,
    surfaceVariant = CloudSurfaceVariant,
)

private val DarkColors = darkColorScheme(
    primary = OceanTeal80,
    onPrimary = Color(0xFF003737),
    primaryContainer = OceanTealContainerDark,
    onPrimaryContainer = OceanTealContainerLight,
    secondary = SunsetCoral80,
    onSecondary = Color(0xFF5F1503),
    secondaryContainer = SunsetCoralContainerDark,
    onSecondaryContainer = SunsetCoralContainerLight,
    tertiary = Sand80,
    onTertiary = Color(0xFF402D00),
    tertiaryContainer = SandContainerDark,
    onTertiaryContainer = SandContainerLight,
    background = NightBackground,
    surface = NightBackground,
    surfaceVariant = NightSurfaceVariant,
)

/** Brand colors are used instead of dynamic (wallpaper) color to keep Roamly's identity. */
@Composable
fun RoamlyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = RoamlyTypography,
        content = content,
    )
}
