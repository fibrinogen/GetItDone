package com.getitdone.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.getitdone.app.data.Priority

private val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    background = Color(0xFFF4F6F8),
    surface = Color.White,
    surfaceVariant = Color(0xFFE9EEF4),
    error = Color(0xFFDC2626),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0F172A),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF273549),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFF87171),
)

@Composable
fun GetItDoneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}

fun priorityColor(priority: Priority): Color = when (priority) {
    Priority.URGENT -> Color(0xFFB91C1C)
    Priority.HIGH -> Color(0xFFEA580C)
    Priority.MEDIUM -> Color(0xFF2563EB)
    Priority.LOW -> Color(0xFF64748B)
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF2563EB)): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrElse { fallback }
}
