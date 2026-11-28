package com.migal.tv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0B0D11)
val SurfaceInk = Color(0xFF14181F)
val Raised = Color(0xFF1C222C)
val Line = Color(0xFF2C3340)
val Paper = Color(0xFFE8E2D6)
val Muted = Color(0xFF8E897F)
val Amber = Color(0xFFE4A15A)
val Danger = Color(0xFFC4564A)

val LocalAccent = staticCompositionLocalOf { Amber }

fun themeAccent(name: String, shade: Int): Color {
    val base = when (name) {
        "red" -> Color(0xFFD64545)
        "blue" -> Color(0xFF3C7DDF)
        "purple" -> Color(0xFF8A5CF6)
        else -> Color(0xFFE4A15A)
    }
    val steps = shade.coerceIn(-6, 6)
    if (steps == 0) return base
    val toward = if (steps > 0) Color.White else Color.Black
    val amount = kotlin.math.abs(steps) * 0.12f
    return Color(
        red = base.red + (toward.red - base.red) * amount,
        green = base.green + (toward.green - base.green) * amount,
        blue = base.blue + (toward.blue - base.blue) * amount,
    )
}

@Composable
fun MiGalTheme(accent: Color = Amber, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Ink,
            secondary = accent,
            background = Ink,
            onBackground = Paper,
            surface = SurfaceInk,
            onSurface = Paper,
            error = Danger,
            onError = Paper,
        ),
        content = content,
    )
}
