package com.getitdone.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.getitdone.app.data.Priority

private val AppColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    background = Color(0xFFF4F6F8),
    surface = Color.White,
    surfaceVariant = Color(0xFFE9EEF4),
    error = Color(0xFFDC2626),
)

@Composable
fun GetItDoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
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
