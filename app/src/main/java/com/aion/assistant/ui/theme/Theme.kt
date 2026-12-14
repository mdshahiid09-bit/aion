package com.aion.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AionCyan = Color(0xFF00E5FF)
val AionElectricBlue = Color(0xFF2979FF)
val AionViolet = Color(0xFF7C4DFF)
val AionDarkBg = Color(0xFF0A0E17)
val AionDarkSurface = Color(0xFF131A29)

private val DarkColors = darkColorScheme(
    primary = AionCyan,
    secondary = AionElectricBlue,
    tertiary = AionViolet,
    background = AionDarkBg,
    surface = AionDarkSurface,
    onPrimary = Color.Black,
    onBackground = Color(0xFFEAF2FF),
    onSurface = Color(0xFFEAF2FF)
)

private val LightColors = lightColorScheme(
    primary = AionElectricBlue,
    secondary = AionViolet,
    tertiary = AionCyan
)

@Composable
fun AionTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
