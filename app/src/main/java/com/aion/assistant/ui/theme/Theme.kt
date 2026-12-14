package com.aion.assistant.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val AionCyan = Color(0xFF00E5FF)
val AionElectricBlue = Color(0xFF2979FF)
val AionViolet = Color(0xFF7C4DFF)
val AionDarkBg = Color(0xFF070B14)
val AionDarkSurface = Color(0xFF111827)
val AionDarkCard = Color(0xFF172033)

private val DarkColors = darkColorScheme(
    primary = AionCyan,
    secondary = AionElectricBlue,
    tertiary = AionViolet,
    background = AionDarkBg,
    surface = AionDarkSurface,
    surfaceVariant = AionDarkCard,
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

@Composable
fun AionOrb(
    size: Dp = 96.dp,
    isActive: Boolean = false,
    reducedMotion: Boolean = false
) {
    val infinite = rememberInfiniteTransition(label = "orb")
    val pulse by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = if (isActive) 1.08f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isActive) 900 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val scale = if (reducedMotion) 1f else pulse

    Canvas(modifier = Modifier.size(size)) {
        val r = (this.size.minDimension / 2f) * scale
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AionCyan.copy(alpha = 0.9f), AionElectricBlue.copy(alpha = 0.45f), AionViolet.copy(alpha = 0.05f))
            ),
            radius = r
        )
        drawCircle(
            brush = Brush.linearGradient(listOf(AionCyan, AionViolet)),
            radius = r * 0.55f
        )
    }
}
