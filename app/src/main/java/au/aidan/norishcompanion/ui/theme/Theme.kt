package au.aidan.norishcompanion.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF326548),
    onPrimary = Color.White,
    background = Color(0xFFF8F3E8),
    surface = Color.White,
    onSurface = Color(0xFF181A18),
    onSurfaceVariant = Color(0xFF524F47),
    outline = Color(0xFF797970)
)

private val dark = darkColorScheme(
    primary = Color(0xFFA3DAB0),
    onPrimary = Color(0xFF123722),
    background = Color(0xFF141310),
    surface = Color(0xFF24231F),
    onSurface = Color(0xFFF8F3E8),
    onSurfaceVariant = Color(0xFFD4D0C6),
    outline = Color(0xFFA6A299)
)

@Composable
fun NorishTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}
