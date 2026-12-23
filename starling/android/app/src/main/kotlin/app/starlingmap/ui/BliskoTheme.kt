package app.starlingmap.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The colours of app/css/tokens.css, so native screens and the web app match.
private val Light = lightColorScheme(
    primary = Color(0xFF0B7A64),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EFE8),
    background = Color(0xFFF1F4F2),
    surface = Color.White,
    error = Color(0xFFC62B22),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF45D9B5),
    onPrimary = Color(0xFF06251D),
    primaryContainer = Color(0xFF17372F),
    background = Color(0xFF12141C),
    surface = Color(0xFF1C2030),
    error = Color(0xFFFF7A6E),
)

// theme: "auto", "light" or "dark", the app's own setting.
@Composable
fun BliskoTheme(theme: String = "auto", content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
