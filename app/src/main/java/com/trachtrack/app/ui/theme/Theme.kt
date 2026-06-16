package com.trachtrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF00696D),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9CF1F4),
    onPrimaryContainer = Color(0xFF002021),
    secondary = Color(0xFF4A6364),
    secondaryContainer = Color(0xFFCCE8E8),
    tertiary = Color(0xFF8C4A60),
    tertiaryContainer = Color(0xFFFFD9E2),
    surface = Color(0xFFF4FBFA),
    surfaceVariant = Color(0xFFDAE4E4),
    background = Color(0xFFF4FBFA),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6)
)

// Dark theme matters here: a lot of trach care happens at 3 AM.
private val Dark = darkColorScheme(
    primary = Color(0xFF80D4D8),
    onPrimary = Color(0xFF003739),
    primaryContainer = Color(0xFF004F52),
    onPrimaryContainer = Color(0xFF9CF1F4),
    secondary = Color(0xFFB1CCCC),
    secondaryContainer = Color(0xFF324B4C),
    tertiary = Color(0xFFFFB1C5),
    tertiaryContainer = Color(0xFF703348),
    surface = Color(0xFF0E1514),
    surfaceVariant = Color(0xFF3F4949),
    background = Color(0xFF0E1514),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A)
)

@Composable
fun TrachTrackTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content
    )
}
