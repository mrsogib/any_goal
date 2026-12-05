package app.anygoal.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun overdueColor(): Color = if (isSystemInDarkTheme()) Color(0xFFFFB74D) else Color(0xFFB26A00)

@Composable
fun overdueContainer(): Color = if (isSystemInDarkTheme()) Color(0xFF3F2F12) else Color(0xFFFFEBCB)

@Composable
fun AnyGoalTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFF8FD0AE), onPrimary = Color(0xFF0B2A1B),
            primaryContainer = Color(0xFF1F3A2C), onPrimaryContainer = Color(0xFFD2EEDD),
            background = Color(0xFF0F1713), onBackground = Color(0xFFE3EDE6),
            surface = Color(0xFF0F1713), onSurface = Color(0xFFE3EDE6),
            surfaceVariant = Color(0xFF1F2D25), onSurfaceVariant = Color(0xFFB3C4B9),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF3F8F6B), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD7EEDF), onPrimaryContainer = Color(0xFF12301F),
            background = Color(0xFFF4F9F5), onBackground = Color(0xFF17201B),
            surface = Color(0xFFF4F9F5), onSurface = Color(0xFF17201B),
            surfaceVariant = Color(0xFFE1EEE5), onSurfaceVariant = Color(0xFF47594D),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
