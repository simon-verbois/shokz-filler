package ovh.verbois.shokzfiller.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val accent = Color(0xFF32D4CF)
private val onAccent = Color(0xFF071B25)
private val background = Color(0xFF0B1119)
private val surface = Color(0xFF1B222C)
private val text = Color(0xFFEEF3F8)
private val muted = Color(0xFFA4B0C0)

/** The desktop colours. */
@Composable
fun ShokzTheme(content: @Composable () -> Unit) =
    MaterialTheme(
        colorScheme =
            darkColorScheme(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = accent,
                onPrimaryContainer = onAccent,
                secondary = accent,
                onSecondary = onAccent,
                secondaryContainer = Color(0xFF1D4A52),
                onSecondaryContainer = text,
                background = background,
                onBackground = text,
                surface = background,
                onSurface = text,
                surfaceVariant = surface,
                onSurfaceVariant = muted,
                surfaceContainerLowest = background,
                surfaceContainerLow = surface,
                surfaceContainer = Color(0xFF131A24),
                surfaceContainerHigh = surface,
                surfaceContainerHighest = Color(0xFF252E3B),
                outline = Color(0xFF3A4555),
                outlineVariant = Color(0xFF263040),
            ),
        content = content,
    )
