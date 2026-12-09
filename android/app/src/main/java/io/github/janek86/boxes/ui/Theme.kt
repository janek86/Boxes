package io.github.janek86.boxes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF2F5D50),
    primaryContainer = Color(0xFFCFE9DF),
    onPrimaryContainer = Color(0xFF0B2A21),
    secondary = Color(0xFF8A5A14),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9FD3C0),
    onPrimary = Color(0xFF0B2A21),
    primaryContainer = Color(0xFF24483E),
    onPrimaryContainer = Color(0xFFCFE9DF),
    secondary = Color(0xFFF2C078),
)

@Composable
fun BoxesTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
