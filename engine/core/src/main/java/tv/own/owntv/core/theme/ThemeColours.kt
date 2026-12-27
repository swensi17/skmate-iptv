package tv.own.owntv.core.theme

/**
 * A dark theme with a ground of its own colour, as ARGB longs (see [OwnTVPalette]). The four are those of the Lite
 * version, colour for colour and under the same names in every language. [accent] is the theme's own: it is used while
 * the viewer keeps the default one ([AccentColor.INK]).
 */
data class ThemeColours(val title: String, val ground: Long, val ink: Long, val accent: Long, val sub: Long)

/** The colours of a coloured theme; null for the neutral ones. */
val ThemeMode.colours: ThemeColours?
    get() = when (this) {
        ThemeMode.MIDNIGHT -> ThemeColours("Midnight", 0xFF0C1426L, 0xFFEEF2FAL, 0xFF6FB0FFL, 0xFFA3AFC6L)
        ThemeMode.VIOLET -> ThemeColours("Violet", 0xFF1A1428L, 0xFFF3EFFBL, 0xFFCBBEFFL, 0xFFB1A7C6L)
        ThemeMode.FOREST -> ThemeColours("Forest", 0xFF0F1D17L, 0xFFEEF5F0L, 0xFF6FDB94L, 0xFFA0B3A7L)
        ThemeMode.COFFEE -> ThemeColours("Coffee", 0xFF201813L, 0xFFF7F1EAL, 0xFFFFB95CL, 0xFFBDAEA0L)
        else -> null
    }
