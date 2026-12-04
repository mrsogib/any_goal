package app.anygoal.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun AnyGoalTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFF9CB8E8), onPrimary = Color(0xFF0E1B33),
            background = Color(0xFF10141B), onBackground = Color(0xFFE6E9EF),
            surface = Color(0xFF10141B), onSurface = Color(0xFFE6E9EF),
            surfaceVariant = Color(0xFF222936), onSurfaceVariant = Color(0xFFB4BCCB),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF2C3E66), onPrimary = Color(0xFFFFFFFF),
            background = Color(0xFFF7F8FA), onBackground = Color(0xFF1A1E27),
            surface = Color(0xFFF7F8FA), onSurface = Color(0xFF1A1E27),
            surfaceVariant = Color(0xFFE6EAF2), onSurfaceVariant = Color(0xFF4A5366),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
