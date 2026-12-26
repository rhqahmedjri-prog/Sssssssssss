package com.ahmed.majra.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF00695C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB2DFDB),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A635F),
    secondaryContainer = Color(0xFFCCE8E3),
    tertiary = Color(0xFF456179),
    error = Color(0xFFBA1A1A),
    background = Color(0xFFF7FAF9),
    surface = Color(0xFFF7FAF9)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF4DB6AC),
    onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF004D43),
    onPrimaryContainer = Color(0xFFB2DFDB),
    secondary = Color(0xFFB1CCC6),
    secondaryContainer = Color(0xFF334B47),
    tertiary = Color(0xFFADCAE6),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF0E1514),
    surface = Color(0xFF0E1514)
)

@Composable
fun MajraTheme(content: @Composable () -> Unit) {
    // AppCompat applies the user's light/dark choice to the activity configuration, so this follows it.
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
