package app.ymusic.m3e.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/** Как в Apple Music: в стиле Glass плеер всегда тёмный с белым текстом, в любой теме. */
@Composable
internal fun ApplePlayerTheme(light: Boolean = false, content: @Composable () -> Unit) {
    if (!StyleSettings.liquid) return content()
    // light — обложка почти вся белая: текст и кнопки чёрные, панели светлые.
    val ink = if (light) Color.Black else Color.White
    val dim = ink.copy(alpha = 0.6f)
    val fill = ink.copy(alpha = 0.12f)
    val panel = if (light) Color(0xFFF2F2F7) else Color(0xFF1C1C1E)
    val scheme = MaterialTheme.colorScheme.copy(
        primary = ink, onPrimary = if (light) Color.White else Color.Black, background = panel, onBackground = ink,
        surface = panel, onSurface = ink, onSurfaceVariant = dim,
        secondaryContainer = fill, onSecondaryContainer = ink,
        surfaceContainerLow = panel, surfaceContainer = panel,
        surfaceContainerHigh = if (light) Color(0xFFE5E5EA) else Color(0xFF2C2C2E), surfaceContainerHighest = if (light) Color(0xFFD1D1D6) else Color(0xFF3A3A3C),
        outline = dim, outlineVariant = fill,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides ink, content = content)
    }
}
