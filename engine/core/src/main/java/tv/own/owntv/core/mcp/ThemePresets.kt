package tv.own.owntv.core.mcp

import tv.own.owntv.core.settings.SettingsRepository.NavSize
import tv.own.owntv.core.settings.SettingsRepository.NavStyle
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.core.theme.AppFontFamily
import tv.own.owntv.core.theme.BackgroundStyle
import tv.own.owntv.core.theme.ThemeMode

/** Ready looks an AI client can offer by name. Each is an ordinary [ThemeSpec], nothing more. */
object ThemePresets {
    data class Preset(val id: String, val title: String, val spec: ThemeSpec)

    val all: List<Preset> = listOf(
        Preset(
            "oled", "OLED black with teal",
            ThemeSpec(
                mode = ThemeMode.OLED, accent = "#52DBC8", background = BackgroundStyle.PLAIN,
                glass = false, focusColor = "",
            ),
        ),
        Preset(
            "light", "Light and clean",
            ThemeSpec(mode = ThemeMode.LIGHT, accent = "BLUE", background = BackgroundStyle.STAGE, focusColor = ""),
        ),
        Preset(
            "midnight", "Midnight blue",
            ThemeSpec(mode = ThemeMode.DARK, accent = "#5B8DEF", background = BackgroundStyle.STAGE, focusColor = ""),
        ),
        Preset(
            "amber", "Warm amber",
            ThemeSpec(mode = ThemeMode.DARK, accent = "#FFB74D", background = BackgroundStyle.STAGE, focusColor = ""),
        ),
        Preset(
            "pixel", "Blocky green, monospace",
            ThemeSpec(
                mode = ThemeMode.DARK, accent = "#5DBB3D", focusColor = "#FFFFFF", focusWidth = 4,
                fontFamily = AppFontFamily.MONOSPACE, background = BackgroundStyle.PLAIN,
                glass = false, animations = AnimationLevel.OFF,
            ),
        ),
        Preset(
            "minimal", "Minimal and fast",
            ThemeSpec(
                mode = ThemeMode.DARK, background = BackgroundStyle.PLAIN, glass = false,
                animations = AnimationLevel.OFF, navStyle = NavStyle.FLOATING, navSize = NavSize.COMPACT,
            ),
        ),
    )

    fun find(id: String): Preset? = all.firstOrNull { it.id == id.trim().lowercase() }
}
