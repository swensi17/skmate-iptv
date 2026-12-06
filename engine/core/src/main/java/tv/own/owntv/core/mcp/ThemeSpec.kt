package tv.own.owntv.core.mcp

import org.json.JSONObject
import tv.own.owntv.core.settings.SettingsRepository.LiveLayout
import tv.own.owntv.core.settings.SettingsRepository.NavSize
import tv.own.owntv.core.settings.SettingsRepository.NavStyle
import tv.own.owntv.core.settings.SettingsRepository.VodLayout
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.core.theme.AppFontFamily
import tv.own.owntv.core.theme.BackgroundStyle
import tv.own.owntv.core.theme.ThemeMode

/**
 * Everything an AI client may change about the look of the app, and nothing else. Every field is optional: an absent
 * one stays as it is. The logo, the name, playlists, channels, profiles and network settings are not here, so no
 * message can reach them. [ThemeSpecs.parse] checks a whole theme at once: one wrong value refuses all of it.
 */
data class ThemeSpec(
    val mode: ThemeMode? = null,
    /** A preset name (TEAL, BLUE, ...) or a colour as `#RRGGBB`. */
    val accent: String? = null,
    /** `#RRGGBB`, or empty to follow the accent. */
    val focusColor: String? = null,
    val focusWidth: Int? = null,
    val zoomPercent: Int? = null,
    val fontSizePercent: Int? = null,
    val popupSizePercent: Int? = null,
    val fontFamily: AppFontFamily? = null,
    val animations: AnimationLevel? = null,
    val glass: Boolean? = null,
    val glassAlphaPercent: Int? = null,
    val background: BackgroundStyle? = null,
    val backgroundDimPercent: Int? = null,
    val backgroundBlurPercent: Int? = null,
    val navStyle: NavStyle? = null,
    val navSize: NavSize? = null,
    val liveLayout: LiveLayout? = null,
    val vodLayout: VodLayout? = null,
    val guideDensityPercent: Int? = null,
) {
    fun isEmpty(): Boolean = this == ThemeSpec()

    fun toJson(): JSONObject = JSONObject().apply {
        mode?.let { put(MODE, it.name) }
        accent?.let { put(ACCENT, it) }
        focusColor?.let { put(FOCUS_COLOR, it) }
        focusWidth?.let { put(FOCUS_WIDTH, it) }
        zoomPercent?.let { put(ZOOM, it) }
        fontSizePercent?.let { put(FONT_SIZE, it) }
        popupSizePercent?.let { put(POPUP_SIZE, it) }
        fontFamily?.let { put(FONT_FAMILY, it.name) }
        animations?.let { put(ANIMATIONS, it.name) }
        glass?.let { put(GLASS, it) }
        glassAlphaPercent?.let { put(GLASS_ALPHA, it) }
        background?.let { put(BACKGROUND, it.name) }
        backgroundDimPercent?.let { put(BG_DIM, it) }
        backgroundBlurPercent?.let { put(BG_BLUR, it) }
        navStyle?.let { put(NAV_STYLE, it.name) }
        navSize?.let { put(NAV_SIZE, it.name) }
        liveLayout?.let { put(LIVE_LAYOUT, it.name) }
        vodLayout?.let { put(VOD_LAYOUT, it.name) }
        guideDensityPercent?.let { put(GUIDE_DENSITY, it) }
    }

    companion object {
        const val MODE = "mode"
        const val ACCENT = "accent"
        const val FOCUS_COLOR = "focusColor"
        const val FOCUS_WIDTH = "focusWidth"
        const val ZOOM = "zoomPercent"
        const val FONT_SIZE = "fontSizePercent"
        const val POPUP_SIZE = "popupSizePercent"
        const val FONT_FAMILY = "fontFamily"
        const val ANIMATIONS = "animations"
        const val GLASS = "glass"
        const val GLASS_ALPHA = "glassAlphaPercent"
        const val BACKGROUND = "background"
        const val BG_DIM = "backgroundDimPercent"
        const val BG_BLUR = "backgroundBlurPercent"
        const val NAV_STYLE = "navStyle"
        const val NAV_SIZE = "navSize"
        const val LIVE_LAYOUT = "liveLayout"
        const val VOD_LAYOUT = "vodLayout"
        const val GUIDE_DENSITY = "guideDensityPercent"
    }
}

/** The result of reading a theme: the spec, or every reason it was refused. */
sealed interface ThemeParse {
    data class Ok(val spec: ThemeSpec, val ignored: List<String>) : ThemeParse
    data class Refused(val errors: List<String>) : ThemeParse
}

object ThemeSpecs {
    /** The zoom floor is higher than the app's own: below it a weak box can run out of memory. */
    const val ZOOM_MIN = 85
    const val ZOOM_MAX = 150
    const val FONT_MIN = 60
    const val FONT_MAX = 140
    const val POPUP_MIN = 50
    const val POPUP_MAX = 120
    const val FOCUS_WIDTH_MIN = 1
    const val FOCUS_WIDTH_MAX = 6
    const val DENSITY_MIN = 70
    const val DENSITY_MAX = 130
    const val PERCENT_MAX = 100
    const val DIM_MAX = 90
    const val MAX_TEXT = 64

    private val HEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val KNOWN = setOf(
        ThemeSpec.MODE, ThemeSpec.ACCENT, ThemeSpec.FOCUS_COLOR, ThemeSpec.FOCUS_WIDTH, ThemeSpec.ZOOM,
        ThemeSpec.FONT_SIZE, ThemeSpec.POPUP_SIZE, ThemeSpec.FONT_FAMILY, ThemeSpec.ANIMATIONS, ThemeSpec.GLASS,
        ThemeSpec.GLASS_ALPHA, ThemeSpec.BACKGROUND, ThemeSpec.BG_DIM, ThemeSpec.BG_BLUR, ThemeSpec.NAV_STYLE,
        ThemeSpec.NAV_SIZE, ThemeSpec.LIVE_LAYOUT, ThemeSpec.VOD_LAYOUT, ThemeSpec.GUIDE_DENSITY,
    )

    fun parse(json: JSONObject): ThemeParse {
        val errors = mutableListOf<String>()
        val ignored = json.keys().asSequence().filter { it !in KNOWN }.take(MAX_IGNORED).toList()
        fun <T> pick(key: String, read: (JSONObject, String) -> T): T? {
            if (!json.has(key) || json.isNull(key)) return null
            return runCatching { read(json, key) }.getOrElse { e ->
                errors += "$key: ${e.message ?: "invalid"}"
                null
            }
        }
        val spec = ThemeSpec(
            mode = pick(ThemeSpec.MODE) { j, k -> enumOf<ThemeMode>(j, k) },
            accent = pick(ThemeSpec.ACCENT, ::accent),
            focusColor = pick(ThemeSpec.FOCUS_COLOR) { j, k -> hexOrEmpty(j, k) },
            focusWidth = pick(ThemeSpec.FOCUS_WIDTH) { j, k -> int(j, k, FOCUS_WIDTH_MIN, FOCUS_WIDTH_MAX) },
            zoomPercent = pick(ThemeSpec.ZOOM) { j, k -> int(j, k, ZOOM_MIN, ZOOM_MAX) },
            fontSizePercent = pick(ThemeSpec.FONT_SIZE) { j, k -> int(j, k, FONT_MIN, FONT_MAX) },
            popupSizePercent = pick(ThemeSpec.POPUP_SIZE) { j, k -> int(j, k, POPUP_MIN, POPUP_MAX) },
            fontFamily = pick(ThemeSpec.FONT_FAMILY) { j, k -> enumOf<AppFontFamily>(j, k) },
            animations = pick(ThemeSpec.ANIMATIONS) { j, k -> enumOf<AnimationLevel>(j, k) },
            glass = pick(ThemeSpec.GLASS, ::flag),
            glassAlphaPercent = pick(ThemeSpec.GLASS_ALPHA) { j, k -> int(j, k, 0, PERCENT_MAX) },
            background = pick(ThemeSpec.BACKGROUND) { j, k -> enumOf<BackgroundStyle>(j, k) },
            backgroundDimPercent = pick(ThemeSpec.BG_DIM) { j, k -> int(j, k, 0, DIM_MAX) },
            backgroundBlurPercent = pick(ThemeSpec.BG_BLUR) { j, k -> int(j, k, 0, PERCENT_MAX) },
            navStyle = pick(ThemeSpec.NAV_STYLE) { j, k -> enumOf<NavStyle>(j, k) },
            navSize = pick(ThemeSpec.NAV_SIZE) { j, k -> enumOf<NavSize>(j, k) },
            liveLayout = pick(ThemeSpec.LIVE_LAYOUT) { j, k -> enumOf<LiveLayout>(j, k) },
            vodLayout = pick(ThemeSpec.VOD_LAYOUT) { j, k -> enumOf<VodLayout>(j, k) },
            guideDensityPercent = pick(ThemeSpec.GUIDE_DENSITY) { j, k -> int(j, k, DENSITY_MIN, DENSITY_MAX) },
        )
        return if (errors.isEmpty()) ThemeParse.Ok(spec, ignored) else ThemeParse.Refused(errors)
    }

    private const val MAX_IGNORED = 8

    private fun int(json: JSONObject, key: String, min: Int, max: Int): Int {
        val v = json.get(key)
        val n = (v as? Number)?.takeIf { it.toDouble() == it.toInt().toDouble() }?.toInt()
            ?: throw IllegalArgumentException("expected an integer")
        require(n in min..max) { "expected $min..$max" }
        return n
    }

    private fun flag(json: JSONObject, key: String): Boolean =
        json.get(key) as? Boolean ?: throw IllegalArgumentException("expected true or false")

    private inline fun <reified E : Enum<E>> enumOf(json: JSONObject, key: String): E {
        val text = (json.get(key) as? String)?.trim()?.uppercase()?.take(MAX_TEXT)
            ?: throw IllegalArgumentException("expected text")
        return enumValues<E>().firstOrNull { it.name == text }
            ?: throw IllegalArgumentException("expected one of ${enumValues<E>().joinToString { it.name }}")
    }

    private fun accent(json: JSONObject, key: String): String {
        val text = (json.get(key) as? String)?.trim() ?: throw IllegalArgumentException("expected text")
        if (HEX.matches(text)) return text.uppercase()
        val preset = text.uppercase()
        require(AccentColor.entries.any { it.name == preset }) {
            "expected #RRGGBB or one of ${AccentColor.entries.joinToString { it.name }}"
        }
        return preset
    }

    private fun hexOrEmpty(json: JSONObject, key: String): String {
        val text = (json.get(key) as? String)?.trim() ?: throw IllegalArgumentException("expected text")
        require(text.isEmpty() || HEX.matches(text)) { "expected #RRGGBB or empty" }
        return text.uppercase()
    }

    /** What a client may send: the JSON description it reads with `get_theme_schema`. */
    fun schema(): JSONObject {
        fun range(min: Int, max: Int, note: String) =
            JSONObject().put("type", "integer").put("minimum", min).put("maximum", max).put("description", note)
        fun choice(values: List<String>, note: String) =
            JSONObject().put("type", "string").put("enum", org.json.JSONArray(values)).put("description", note)
        val props = JSONObject()
            .put(ThemeSpec.MODE, choice(ThemeMode.entries.map { it.name }, "Colour mode"))
            .put(
                ThemeSpec.ACCENT,
                JSONObject().put("type", "string").put(
                    "description",
                    "Accent colour: #RRGGBB or a preset ${AccentColor.entries.joinToString { it.name }}",
                ),
            )
            .put(
                ThemeSpec.FOCUS_COLOR,
                JSONObject().put("type", "string").put("description", "Focus ring colour #RRGGBB, empty follows accent"),
            )
            .put(ThemeSpec.FOCUS_WIDTH, range(FOCUS_WIDTH_MIN, FOCUS_WIDTH_MAX, "Focus ring width in dp"))
            .put(ThemeSpec.ZOOM, range(ZOOM_MIN, ZOOM_MAX, "Whole-screen scale in percent"))
            .put(ThemeSpec.FONT_SIZE, range(FONT_MIN, FONT_MAX, "Text size in percent"))
            .put(ThemeSpec.POPUP_SIZE, range(POPUP_MIN, POPUP_MAX, "Menus and dialogs size in percent"))
            .put(ThemeSpec.FONT_FAMILY, choice(AppFontFamily.entries.map { it.name }, "Font family"))
            .put(ThemeSpec.ANIMATIONS, choice(AnimationLevel.entries.map { it.name }, "FULL moves, OFF is instant"))
            .put(ThemeSpec.GLASS, JSONObject().put("type", "boolean").put("description", "Frosted panels on or off"))
            .put(ThemeSpec.GLASS_ALPHA, range(0, PERCENT_MAX, "Frosted panel opacity in percent"))
            .put(
                ThemeSpec.BACKGROUND,
                choice(
                    BackgroundStyle.entries.map { it.name },
                    "STAGE soft colours, PLAIN flat dark; PICTURE only when the user already chose a picture on the TV",
                ),
            )
            .put(ThemeSpec.BG_DIM, range(0, DIM_MAX, "Background darkening in percent"))
            .put(ThemeSpec.BG_BLUR, range(0, PERCENT_MAX, "Background blur in percent"))
            .put(ThemeSpec.NAV_STYLE, choice(NavStyle.entries.map { it.name }, "Side menu: floating or docked"))
            .put(ThemeSpec.NAV_SIZE, choice(NavSize.entries.map { it.name }, "Side menu width"))
            .put(ThemeSpec.LIVE_LAYOUT, choice(LiveLayout.entries.map { it.name }, "Live channels layout"))
            .put(ThemeSpec.VOD_LAYOUT, choice(VodLayout.entries.map { it.name }, "Movies layout"))
            .put(ThemeSpec.GUIDE_DENSITY, range(DENSITY_MIN, DENSITY_MAX, "Guide row height in percent"))
        return JSONObject()
            .put("type", "object")
            .put("additionalProperties", false)
            .put("properties", props)
            .put(
                "description",
                "Every field is optional. The app logo and name cannot be changed. Unknown fields are ignored, " +
                    "a wrong value refuses the whole theme.",
            )
    }
}
