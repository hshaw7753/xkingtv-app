package com.moviedeck.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// MovieDeck palette — the classic look matches the bundled web app's style.css
data class DeckPalette(
    val background: Color = Color(0xFF090911),
    val surface: Color = Color(0xFF12121A),
    val surfaceElevated: Color = Color(0xFF17171F),
    val accent: Color = Color(0xFFFF007F),
    val accentSecondary: Color = Color(0xFF7900FF),
    val gold: Color = Color(0xFFFFD166),
    val textPrimary: Color = Color.White,
    val textSecondary: Color = Color(0xFFA0A0A0),
    val textMuted: Color = Color(0xFF8B8B98),
    val border: Color = Color.White.copy(alpha = 0.10f),
    val liveRed: Color = Color(0xFFE50914),
    val recordRose: Color = Color(0xFFFB7185),
    val remindAmber: Color = Color(0xFFFBBF24),
    val successGreen: Color = Color(0xFF34D399)
)

val LocalDeckPalette = staticCompositionLocalOf { DeckPalette() }

/** A selectable app-wide theme (id matches AppSettings.themeId). */
data class ThemeOption(
    val id: String,
    val label: String,
    val emoji: String,
    val palette: DeckPalette
)

/** A selectable accent colour (id matches AppSettings.accentId). */
data class AccentOption(
    val id: String,
    val label: String,
    val emoji: String,
    val color: Color
)

val APP_THEMES = listOf(
    ThemeOption(
        id = "classic", label = "Classic", emoji = "🎬",
        palette = DeckPalette()
    ),
    ThemeOption(
        id = "glass", label = "Glass", emoji = "🫧",
        palette = DeckPalette(
            background = Color(0xFF0B0F16),
            surface = Color(0x141B2432).copy(alpha = 0.62f),
            surfaceElevated = Color(0x14263142).copy(alpha = 0.70f),
            accent = Color(0xFF4FC3F7),
            accentSecondary = Color(0xFF26C6DA),
            gold = Color(0xFFB3E5FC),
            textSecondary = Color(0xFFAAB6C4),
            textMuted = Color(0xFF8A97A8),
            border = Color.White.copy(alpha = 0.16f),
            recordRose = Color(0xFFF48FB1),
            successGreen = Color(0xFF66D9A5)
        )
    ),
    ThemeOption(
        id = "midnight", label = "Midnight", emoji = "🌙",
        palette = DeckPalette(
            background = Color(0xFF000000),
            surface = Color(0xFF0B0B0D),
            surfaceElevated = Color(0xFF141418),
            accent = Color(0xFFB388FF),
            accentSecondary = Color(0xFF7C4DFF),
            gold = Color(0xFFE0C097),
            textSecondary = Color(0xFF9E9EAE),
            textMuted = Color(0xFF75758A),
            border = Color.White.copy(alpha = 0.08f),
            successGreen = Color(0xFF2BD9A5)
        )
    ),
    ThemeOption(
        id = "ocean", label = "Ocean", emoji = "🌊",
        palette = DeckPalette(
            background = Color(0xFF071522),
            surface = Color(0xFF0D2033),
            surfaceElevated = Color(0xFF12293F),
            accent = Color(0xFF00B8D4),
            accentSecondary = Color(0xFF00838F),
            gold = Color(0xFF80DEEA),
            textSecondary = Color(0xFF9FB6C9),
            textMuted = Color(0xFF7E96A9),
            border = Color.White.copy(alpha = 0.10f),
            recordRose = Color(0xFFFF8A80),
            successGreen = Color(0xFF4DD0A0)
        )
    ),
    ThemeOption(
        id = "ember", label = "Ember", emoji = "🔥",
        palette = DeckPalette(
            background = Color(0xFF150B06),
            surface = Color(0xFF20120A),
            surfaceElevated = Color(0xFF2A1810),
            accent = Color(0xFFFF6D3B),
            accentSecondary = Color(0xFFFFA726),
            gold = Color(0xFFFFCC80),
            textSecondary = Color(0xFFBCA79A),
            textMuted = Color(0xFF9A8578),
            border = Color.White.copy(alpha = 0.10f),
            recordRose = Color(0xFFFF8A65),
            successGreen = Color(0xFF66BB6A)
        )
    ),
    ThemeOption(
        id = "frost", label = "Frost", emoji = "❄️",
        palette = DeckPalette(
            background = Color(0xFF0E1212),
            surface = Color(0xFF161D1D),
            surfaceElevated = Color(0xFF1E2626),
            accent = Color(0xFF80CBC4),
            accentSecondary = Color(0xFF4DB6AC),
            gold = Color(0xFFB2DFDB),
            textSecondary = Color(0xFFA8B8B6),
            textMuted = Color(0xFF84928F),
            border = Color.White.copy(alpha = 0.12f),
            recordRose = Color(0xFFEF9A9A),
            successGreen = Color(0xFF80CBC4)
        )
    ),
    ThemeOption(
        id = "nebula", label = "Nebula", emoji = "🌌",
        palette = DeckPalette(
            background = Color(0xFF0D0A1A),
            surface = Color(0xFF171226),
            surfaceElevated = Color(0xFF1F1833),
            accent = Color(0xFFE040FB),
            accentSecondary = Color(0xFF7C4DFF),
            gold = Color(0xFFCE93D8),
            textSecondary = Color(0xFFA9A1C2),
            textMuted = Color(0xFF8A82A5),
            border = Color.White.copy(alpha = 0.12f),
            recordRose = Color(0xFFF48FB1),
            successGreen = Color(0xFF66D9A5)
        )
    ),
    ThemeOption(
        id = "rose", label = "Rose", emoji = "🌹",
        palette = DeckPalette(
            background = Color(0xFF170B10),
            surface = Color(0xFF241018),
            surfaceElevated = Color(0xFF2E161F),
            accent = Color(0xFFFF5C8A),
            accentSecondary = Color(0xFFD81B60),
            gold = Color(0xFFF8BBD0),
            textSecondary = Color(0xFFC4A6AE),
            textMuted = Color(0xFFA28890),
            border = Color.White.copy(alpha = 0.11f),
            recordRose = Color(0xFFFF8A9B),
            successGreen = Color(0xFF66D9A5)
        )
    ),
    ThemeOption(
        id = "slate", label = "Slate", emoji = "🪨",
        palette = DeckPalette(
            background = Color(0xFF101214),
            surface = Color(0xFF191D21),
            surfaceElevated = Color(0xFF22272C),
            accent = Color(0xFFE6E9EE),
            accentSecondary = Color(0xFF90A4AE),
            gold = Color(0xFFCFD8DC),
            textSecondary = Color(0xFFA7B0B8),
            textMuted = Color(0xFF848E96),
            border = Color.White.copy(alpha = 0.10f),
            recordRose = Color(0xFFEF9A9A),
            successGreen = Color(0xFF66D9A5)
        )
    ),
    ThemeOption(
        id = "sunbeam", label = "Sunbeam", emoji = "🌅",
        palette = DeckPalette(
            background = Color(0xFF13100A),
            surface = Color(0xFF1E1910),
            surfaceElevated = Color(0xFF282114),
            accent = Color(0xFFFFD166),
            accentSecondary = Color(0xFFFFB74D),
            gold = Color(0xFFFFE9A8),
            textSecondary = Color(0xFFBDB3A0),
            textMuted = Color(0xFF9C9280),
            border = Color.White.copy(alpha = 0.11f),
            recordRose = Color(0xFFFFAB91),
            successGreen = Color(0xFF66D9A5)
        )
    )
)

val ACCENTS = listOf(
    AccentOption("pink", "Pink", "🌸", Color(0xFFFF007F)),
    AccentOption("violet", "Violet", "🔮", Color(0xFFB388FF)),
    AccentOption("cyan", "Cyan", "💧", Color(0xFF4FC3F7)),
    AccentOption("green", "Green", "🍀", Color(0xFF34D399)),
    AccentOption("amber", "Amber", "🐝", Color(0xFFFFB74D)),
    AccentOption("red", "Red", "🍓", Color(0xFFE50914))
)

fun paletteFor(themeId: String, accentId: String): DeckPalette {
    val base = APP_THEMES.firstOrNull { it.id == themeId } ?: APP_THEMES[0]
    val accent = ACCENTS.firstOrNull { it.id == accentId } ?: ACCENTS[0]
    return if (base.palette.accent == accent.color) base.palette
    else base.palette.copy(accent = accent.color, accentSecondary = accent.color.copy(alpha = 0.55f))
}

@Composable
fun MovieDeckTheme(
    themeId: String = "classic",
    accentId: String = "pink",
    content: @Composable () -> Unit
) {
    // Memoize so unrelated state updates never produce a new palette object
    // (a new palette would recompose the entire app on every UI-state tick).
    val palette = remember(themeId, accentId) { paletteFor(themeId, accentId) }
    CompositionLocalProvider(LocalDeckPalette provides palette) {
        content()
    }
}
