package tv.own.owntv.core.mcp

import android.content.Context
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.BackgroundStyle
import tv.own.owntv.core.theme.GlassConfig

/**
 * Reads the look of the app into a [ThemeSpec] and writes a [ThemeSpec] back through the same setters the settings
 * screens use, so an AI client and the user change the same things in the same way. Before a change the old look is
 * kept (also on disk, so "back" works after a restart).
 */
class ThemeApplier(context: Context, private val settings: SettingsRepository) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun current(): ThemeSpec {
        val font = settings.fontCustomization.first()
        val custom = settings.customAccent.first()
        val glass = settings.glassConfig.first()
        val bg = settings.backgroundConfig.first()
        return ThemeSpec(
            mode = settings.themeMode.first(),
            accent = custom.ifBlank { settings.accent.first().name },
            focusColor = settings.focusHighlight.first(),
            focusWidth = settings.focusHighlightWidth.first().coerceIn(ThemeSpecs.FOCUS_WIDTH_MIN, ThemeSpecs.FOCUS_WIDTH_MAX),
            zoomPercent = settings.uiZoomPercent.first().coerceIn(ThemeSpecs.ZOOM_MIN, ThemeSpecs.ZOOM_MAX),
            fontSizePercent = font.sizePercent,
            popupSizePercent = font.popupSizePercent,
            fontFamily = font.mainFamily,
            animations = settings.animationLevel.first(),
            glass = glass.enabled,
            glassAlphaPercent = (glass.alpha * PERCENT).toInt().coerceIn(0, ThemeSpecs.PERCENT_MAX),
            background = bg.style,
            backgroundDimPercent = bg.dimPct,
            backgroundBlurPercent = bg.blurPct,
            navStyle = settings.navStyle.first(),
            navSize = settings.navSize.first(),
            liveLayout = settings.liveLayout.first(),
            vodLayout = settings.vodLayout.first(),
            guideDensityPercent = settings.guideDensityPct.first(),
        )
    }

    /** A reason the spec cannot be applied on this TV right now, or null. */
    suspend fun refusal(spec: ThemeSpec): String? =
        if (spec.background == BackgroundStyle.PICTURE && !settings.backgroundConfig.first().showsPicture &&
            settings.bgImagePath.first().isBlank()
        ) {
            "background PICTURE needs a picture the user chose on the TV first"
        } else {
            null
        }

    /** Writes the fields that are present; keeps the old look first when [remember] is set. */
    suspend fun apply(spec: ThemeSpec, remember: Boolean = true) {
        if (remember) remember(current())
        spec.mode?.let { settings.setThemeMode(it) }
        spec.accent?.let { setAccent(it) }
        spec.focusColor?.let { settings.setFocusHighlight(it) }
        spec.focusWidth?.let { settings.setFocusHighlightWidth(it) }
        spec.zoomPercent?.let { settings.setUiZoomPercent(it) }
        if (spec.fontSizePercent != null || spec.popupSizePercent != null || spec.fontFamily != null) {
            val font = settings.fontCustomization.first()
            settings.setFontCustomization(
                font.copy(
                    sizePercent = spec.fontSizePercent ?: font.sizePercent,
                    popupSizePercent = spec.popupSizePercent ?: font.popupSizePercent,
                    mainFamily = spec.fontFamily ?: font.mainFamily,
                ),
            )
        }
        spec.animations?.let { settings.setAnimationLevel(it) }
        spec.glass?.let { settings.setGlassScopeBitmask(if (it) GlassConfig.ON_BITS else 0) }
        spec.glassAlphaPercent?.let { settings.setGlassAlphaPercent(it) }
        spec.background?.let { settings.setBackgroundStyle(it) }
        spec.backgroundDimPercent?.let { settings.setBackgroundDim(it) }
        spec.backgroundBlurPercent?.let { settings.setBackgroundBlur(it) }
        spec.navStyle?.let { settings.setNavStyle(it) }
        spec.navSize?.let { settings.setNavSize(it) }
        spec.liveLayout?.let { settings.setLiveLayout(it) }
        spec.vodLayout?.let { settings.setVodLayout(it) }
        spec.guideDensityPercent?.let { settings.setGuideDensityPct(it) }
    }

    private suspend fun setAccent(value: String) {
        if (value.startsWith("#")) {
            settings.setCustomAccent(value)
        } else {
            settings.setAccent(AccentColor.valueOf(value))
        }
    }

    /** Puts back the look kept before the last change. False when nothing is kept. */
    suspend fun revert(): Boolean {
        val kept = prefs.getString(KEY_PREVIOUS, null) ?: return false
        val parsed = runCatching { ThemeSpecs.parse(JSONObject(kept)) }.getOrNull() as? ThemeParse.Ok ?: return false
        apply(parsed.spec, remember = false)
        prefs.edit().remove(KEY_PREVIOUS).apply()
        return true
    }

    fun hasPrevious(): Boolean = prefs.contains(KEY_PREVIOUS)

    private fun remember(spec: ThemeSpec) {
        prefs.edit().putString(KEY_PREVIOUS, spec.toJson().toString()).apply()
    }

    private companion object {
        const val PREFS = "mcp_theme"
        const val KEY_PREVIOUS = "previous"
        const val PERCENT = 100f
    }
}
