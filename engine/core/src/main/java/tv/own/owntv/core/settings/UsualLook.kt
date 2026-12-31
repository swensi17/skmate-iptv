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
    val values: Map<Preferences.Key<*>, Any?> = mapOf(
        Keys.FOCUS_HIGHLIGHT to "",
        Keys.FOCUS_HIGHLIGHT_WIDTH to FOCUS_WIDTH_DP,
        Keys.THEME_MODE to ThemeMode.SYSTEM.name,
        Keys.ACCENT to AccentColor.INK.name,
        Keys.ACCENT_CUSTOM to "",
        Keys.UI_ZOOM_PCT to UiZoom.DEFAULT,
        Keys.FONT_SIZE_PCT to UiFontScale.DEFAULT,
        Keys.POPUP_FONT_SIZE_PCT to PopupFontScale.DEFAULT,
        Keys.POPUP_SIZE_PCT to PopupSizeScale.DEFAULT,
        Keys.MAIN_FONT_FAMILY to AppFontFamily.PLUS_JAKARTA_SANS.name,
        Keys.POPUP_FONT_FAMILY to AppFontFamily.PLUS_JAKARTA_SANS.name,
        // The picture's file stays, so its path among the kept values still leads to it.
        Keys.BG_IMAGE_PATH to "",
        Keys.BG_STYLE to BackgroundStyle.STAGE.name,
        Keys.BG_LOOK to null,
        Keys.BG_DIM to null,
        Keys.BG_BLUR to null,
        Keys.BG_ACCENT_LIGHT to null,
        Keys.GLASS_SCOPE to GlassConfig.ON_BITS,
        Keys.GLASS_ALPHA to SettingsRepository.GLASS_ALPHA_DEFAULT_PCT,
        Keys.AMBIENT_GLOW_ENABLED to false,
        Keys.AMBIENT_GLOW_PULSE to true,
        Keys.FESTIVE to false,
        Keys.ANIMATION_LEVEL to AnimationLevel.FULL.name,
        Keys.LIST_LOGO_SCALE to LIST_LOGO_DEFAULT,
        Keys.DESIGN to SettingsRepository.Design.SKMATE.name,
        Keys.NAV_STYLE to SettingsRepository.NavStyle.DOCKED.name,
        Keys.NAV_SIZE to SettingsRepository.NavSize.COMPACT.name,
        Keys.NAV_LENGTH to SettingsRepository.NavLength.FIT.name,
        Keys.NAV_WIDEN to null,
    )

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
