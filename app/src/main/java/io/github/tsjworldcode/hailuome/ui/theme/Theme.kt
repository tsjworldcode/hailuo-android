package io.github.tsjworldcode.hailuome.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF3B5BDB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE4FF),
    onPrimaryContainer = Color(0xFF0B1B4D),
    background = Color(0xFFF5F6FA),
    onBackground = Color(0xFF111318),
    surface = Color.White,
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFEDEFF5),
    onSurfaceVariant = Color(0xFF4B4F5A),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB2FF),
    onPrimary = Color(0xFF10235A),
    primaryContainer = Color(0xFF2A3F8F),
    onPrimaryContainer = Color(0xFFDDE4FF),
    background = Color(0xFF101216),
    onBackground = Color(0xFFE3E6EE),
    surface = Color(0xFF171A21),
    onSurface = Color(0xFFE3E6EE),
    surfaceVariant = Color(0xFF242933),
    onSurfaceVariant = Color(0xFFB8BECB),
    error = Color(0xFFFFB4AB),
)

@Composable
fun HailuoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
