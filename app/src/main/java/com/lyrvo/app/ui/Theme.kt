package com.lyrvo.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Pure black surfaces (AMOLED) with a soft violet accent. The app always uses this, whatever the system theme is. */
private val AmoledColors = darkColorScheme(
    primary = Color(0xFFC4B5FF),
    onPrimary = Color(0xFF241A4A),
    primaryContainer = Color(0xFF3B2F73),
    onPrimaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFFCAC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF2B2640),
    onSecondaryContainer = Color(0xFFE7DFF8),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF492532),
    background = Color.Black,
    onBackground = Color(0xFFE7E1E9),
    surface = Color.Black,
    onSurface = Color(0xFFE7E1E9),
    surfaceVariant = Color(0xFF1D1B22),
    onSurfaceVariant = Color(0xFFCAC4D3),
    surfaceTint = Color(0xFFC4B5FF),
    outline = Color(0xFF948F9E),
    outlineVariant = Color(0xFF3A3742),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0D),
    surfaceContainer = Color(0xFF111116),
    surfaceContainerHigh = Color(0xFF17171D),
    surfaceContainerHighest = Color(0xFF1E1E25),
)

@Composable
fun LyrvoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AmoledColors, content = content)
}
