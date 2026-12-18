package ai.zenova.assistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

data class Accent(val id: String, val label: String, val primary: Color, val secondary: Color, val glow: Color)

val ACCENTS = listOf(
    Accent("sunset", "Sunset Coral", Color(0xFFFF5C8A), Color(0xFFFFB86B), Color(0xFF8B5CF6)),
    Accent("violet", "Electric Violet", Color(0xFF8B5CF6), Color(0xFF22D3EE), Color(0xFFFF5C8A)),
    Accent("mint", "Neon Mint", Color(0xFF2DD4BF), Color(0xFFA3E635), Color(0xFF0EA5E9)),
    Accent("ocean", "Ocean Blue", Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFF472B6)),
    Accent("rose", "Rose Gold", Color(0xFFFB7185), Color(0xFFFBBF24), Color(0xFFC084FC)),
)

fun accentFor(id: String): Accent = ACCENTS.firstOrNull { it.id == id } ?: ACCENTS[0]

private fun darkScheme(accent: Accent) = darkColorScheme(
    primary = accent.primary,
    onPrimary = Color(0xFF160A12),
    primaryContainer = Color(0xFF3A1830),
    onPrimaryContainer = Color(0xFFFFDCE8),
    secondary = accent.secondary,
    onSecondary = Color(0xFF1A1206),
    secondaryContainer = Color(0xFF3A2A12),
    onSecondaryContainer = Color(0xFFFFE8C2),
    tertiary = accent.glow,
    onTertiary = Color.White,
    background = Color(0xFF0B0B16),
    onBackground = Color(0xFFF3EEF7),
    surface = Color(0xFF141426),
    onSurface = Color(0xFFF3EEF7),
    surfaceVariant = Color(0xFF1E1E36),
    onSurfaceVariant = Color(0xFFC4BEDA),
    outline = Color(0xFF3B3A5A),
    error = Color(0xFFFF6B81),
    errorContainer = Color(0xFF5A1F2B),
    onErrorContainer = Color(0xFFFFDADB),
)

private fun lightScheme(accent: Accent) = lightColorScheme(
    primary = Color(0xFFB4235A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E4),
    onPrimaryContainer = Color(0xFF3E0018),
    secondary = Color(0xFF9A5B00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2B8),
    onSecondaryContainer = Color(0xFF2E1A00),
    tertiary = Color(0xFF6D4AC4),
    onTertiary = Color.White,
    background = Color(0xFFFFF7FA),
    onBackground = Color(0xFF1F1824),
    surface = Color.White,
    onSurface = Color(0xFF1F1824),
    surfaceVariant = Color(0xFFF5EAF0),
    onSurfaceVariant = Color(0xFF514558),
    outline = Color(0xFFD6C7D2),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

@Composable
fun ZenovaTheme(theme: String, accentId: String, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val accent = accentFor(accentId)
    MaterialTheme(colorScheme = if (dark) darkScheme(accent) else lightScheme(accent), content = content)
}
