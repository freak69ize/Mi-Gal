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

fun baseColor(name: String): Color = when (name) {
    "red" -> Color(0xFFFF1E1E)
    "blue" -> Color(0xFF1A5CFF)
    "purple" -> Color(0xFF7A22FF)
    else -> Color(0xFFFF6A00)
}

fun themeAccent(name: String, shade: Int, hue: Int = 0): Color {
    val shifted = shiftHue(baseColor(name), hue)
    val steps = shade.coerceIn(-6, 6)
    if (steps == 0) return shifted
    val toward = if (steps > 0) Color.White else Color.Black
    val amount = kotlin.math.abs(steps) * 0.12f
    return Color(
        red = shifted.red + (toward.red - shifted.red) * amount,
        green = shifted.green + (toward.green - shifted.green) * amount,
        blue = shifted.blue + (toward.blue - shifted.blue) * amount,
    )
}

fun sidebarSurface(name: String, shade: Int, hue: Int): Color {
    if (name.isEmpty() || name == "black") {
        val lightness = (20f / 255f + shade.coerceIn(-6, 6) * 0.06f).coerceIn(0f, 1f)
        if (hue == 0) return Color(lightness, lightness, lightness)
        return hslToColor(hue.coerceIn(-24, 24) * 8f, 0.45f, lightness)
    }
    return themeAccent(name, shade, hue)
}

fun pageColor(level: Int, hue: Int): Color {
    val channel = (level.coerceIn(0, 25) * 10).coerceIn(0, 255)
    val lightness = channel / 255f
    if (hue == 0) return Color(lightness, lightness, lightness)
    val saturation = 0.55f * (lightness / 0.35f).coerceIn(0f, 1f)
    return hslToColor(hue.coerceIn(-24, 24) * 8f, saturation, lightness)
}

private fun shiftHue(color: Color, hue: Int): Color {
    val steps = hue.coerceIn(-24, 24)
    if (steps == 0) return color
    val hsl = rgbToHsl(color)
    return hslToColor(hsl[0] + steps * 8f, hsl[1], hsl[2])
}

private fun rgbToHsl(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) return floatArrayOf(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> ((g - b) / d + if (g < b) 6f else 0f)
        g -> ((b - r) / d + 2f)
        else -> ((r - g) / d + 4f)
    } * 60f
    return floatArrayOf(h, s, l)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    if (s <= 0f) return Color(l, l, l)
    val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
    val p = 2f * l - q
    fun channel(amount: Float): Float {
        var t = amount
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
    val hk = hue / 360f
    return Color(channel(hk + 1f / 3f), channel(hk), channel(hk - 1f / 3f))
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
