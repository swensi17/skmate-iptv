package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.core.theme.AppFontFamily
import tv.own.owntv.core.theme.BackgroundStyle
import tv.own.owntv.core.theme.GlassConfig
import tv.own.owntv.core.theme.PopupFontScale
import tv.own.owntv.core.theme.PopupSizeScale
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom

/**
 * What the first frames are drawn with, and its usual value. A choice among these that cannot be drawn closes the app
 * at every start, before the settings can be reached. Nothing of the viewer's own (playlists, profiles, codes) is here.
 */
internal object UsualLook {
    /** Null: usually not stored at all. */
    val values: Map<Preferences.Key<*>, Any?> = buildMap {
        put(Keys.FOCUS_HIGHLIGHT, "")
        put(Keys.FOCUS_HIGHLIGHT_WIDTH, FOCUS_WIDTH_DP)
        put(Keys.THEME_MODE, ThemeMode.SYSTEM.name)
        put(Keys.ACCENT, AccentColor.INK.name)
        put(Keys.ACCENT_CUSTOM, "")
        put(Keys.UI_ZOOM_PCT, UiZoom.DEFAULT)
        put(Keys.FONT_SIZE_PCT, UiFontScale.DEFAULT)
        put(Keys.POPUP_FONT_SIZE_PCT, PopupFontScale.DEFAULT)
        put(Keys.POPUP_SIZE_PCT, PopupSizeScale.DEFAULT)
        put(Keys.MAIN_FONT_FAMILY, AppFontFamily.PLUS_JAKARTA_SANS.name)
        put(Keys.POPUP_FONT_FAMILY, AppFontFamily.PLUS_JAKARTA_SANS.name)
        // The picture's file stays, so its path among the kept values still leads to it.
        put(Keys.BG_IMAGE_PATH, "")
        put(Keys.BG_STYLE, BackgroundStyle.STAGE.name)
        put(Keys.BG_LOOK, null)
        put(Keys.BG_DIM, null)
        put(Keys.BG_BLUR, null)
        put(Keys.BG_ACCENT_LIGHT, null)
        put(Keys.GLASS_SCOPE, GlassConfig.ON_BITS)
        put(Keys.GLASS_ALPHA, SettingsRepository.GLASS_ALPHA_DEFAULT_PCT)
        put(Keys.AMBIENT_GLOW_ENABLED, false)
        put(Keys.AMBIENT_GLOW_PULSE, true)
        put(Keys.FESTIVE, false)
        put(Keys.ANIMATION_LEVEL, AnimationLevel.FULL.name)
        put(Keys.LIST_LOGO_SCALE, LIST_LOGO_DEFAULT)
        put(Keys.DESIGN, SettingsRepository.Design.SKMATE.name)
        put(Keys.NAV_STYLE, SettingsRepository.NavStyle.DOCKED.name)
        put(Keys.NAV_SIZE, SettingsRepository.NavSize.COMPACT.name)
        put(Keys.NAV_LENGTH, SettingsRepository.NavLength.FIT.name)
        put(Keys.NAV_WIDEN, null)
    }

    /**
     * What is stored now and is not the usual value, by name. Read past the keys' types: a number of another type
     * under a key is one of the things that close the app.
     */
    fun chosen(prefs: Preferences): Map<String, Any> {
        val usual = values.entries.associate { (key, value) -> key.name to value }
        return prefs.asMap().entries.associate { (key, value) -> key.name to value }
            .filter { (name, value) -> name in usual && value != usual[name] }
    }

    @Suppress("UNCHECKED_CAST")
    fun putBack(prefs: MutablePreferences) {
        val chosen = chosen(prefs)
        for ((key, usual) in values) {
            if (key.name !in chosen) continue
            if (usual == null) prefs.remove(key) else prefs[key as Preferences.Key<Any>] = usual
        }
    }

    private const val FOCUS_WIDTH_DP = 2
}
