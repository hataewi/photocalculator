package com.hataewi.photocalculator.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// A metering app is always used in the dark, so the palette is fixed.
val Background = Color(0xFF0F1216)
val SurfaceDark = Color(0xFF181D24)
val SurfaceElevated = Color(0xFF232A33)
val Accent = Color(0xFFFFC24B)
val TextPrimary = Color(0xFFE8EAED)
val TextMuted = Color(0xFF9AA0A6)
val Outline = Color(0xFF3A4149)
val Good = Color(0xFF7BD88F)
val Bad = Color(0xFFFF8A80)

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF241A00),
    secondary = Accent,
    background = Background,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    outline = Outline,
    error = Bad,
    onError = Color(0xFF2B0B08),
)

@Composable
fun PhotoCalculatorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
