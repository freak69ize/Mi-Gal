package com.migal.tv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0B0D11)
val SurfaceInk = Color(0xFF14181F)
val Raised = Color(0xFF1C222C)
val Line = Color(0xFF2C3340)
val Paper = Color(0xFFE8E2D6)
val Muted = Color(0xFF8E897F)
val Amber = Color(0xFFE4A15A)
val Danger = Color(0xFFC4564A)

private val Scheme = darkColorScheme(
    primary = Amber,
    onPrimary = Ink,
    secondary = Amber,
    background = Ink,
    onBackground = Paper,
    surface = SurfaceInk,
    onSurface = Paper,
    error = Danger,
    onError = Paper,
)

@Composable
fun MiGalTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
