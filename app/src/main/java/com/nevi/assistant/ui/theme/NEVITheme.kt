package com.nevi.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NeviColors = darkColorScheme(
    primary = Color(0xFF80DEEA),
    secondary = Color(0xFFB39DDB),
    background = Color(0xFF080B14),
    surface = Color(0xFF111827),
    onPrimary = Color(0xFF061018),
    onBackground = Color(0xFFEAF2FF),
    onSurface = Color(0xFFEAF2FF)
)

@Composable
fun NEVITheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NeviColors,
        content = content
    )
}
