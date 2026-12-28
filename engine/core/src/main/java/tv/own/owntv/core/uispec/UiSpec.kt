package tv.own.owntv.core.uispec

import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.player.ControlCluster
import tv.own.owntv.core.player.PlayerControl

/** How one control of the player's bar looks. Every field is optional: absent means the app's own look. */
data class ControlLook(
    val hidden: Boolean? = null,
    /** The caption under the glyph (up to [UiLimits.LABEL_MAX] characters). */
    val label: String? = null,
    /** An icon name from the schema, `TEXT` (the caption alone, large) or an http(s) link to a picture. */
    val glyph: String? = null,
    val tint: String? = null,
    /** Size of this control's tile in percent of the standard one. */
    val scalePercent: Int? = null,
)

/** The look shared by all tiles of the player's bar. */
data class BarLook(
    val shape: String? = null,
    val radius: Int? = null,
    val tileWidth: Int? = null,
    val captions: Boolean? = null,
    val captionSizePercent: Int? = null,
    val iconSizePercent: Int? = null,
    val tileFill: String? = null,
    val tileFillAlpha: Int? = null,
    val ink: String? = null,
    val accent: String? = null,
)

/**
 * The film bar of the player (movies, series and channels without the TV-box tiles): which controls sit in which
 * half, in which order, and how each and all of them look.
 */
data class FilmBarSpec(
    val media: List<String>? = null,
    val tools: List<String>? = null,
    val controls: Map<String, ControlLook> = emptyMap(),
    val look: BarLook = BarLook(),
) {
    /** The controls of [cluster] as they are drawn: the standard order, then the user's wishes applied. */
    fun arrange(cluster: ControlCluster, standard: List<PlayerControl>): List<PlayerControl> {
        val all = PlayerControl.orderFor(tv = true)
        val named = mapOf(ControlCluster.MEDIA to media, ControlCluster.TOOLS to tools)
        val placed = named.mapValues { (_, list) -> list?.mapNotNull { n -> all.firstOrNull { it.name == n } } }
        val explicit = placed[cluster]
        val movedAway = placed.filterKeys { it != cluster }.values.filterNotNull().flatten().toSet()
        val rest = standard.filter { it !in movedAway && (explicit == null || it !in explicit) }
        val ordered = if (explicit == null) standard.filter { it !in movedAway } else explicit + rest
        return ordered.filter { controls[it.name]?.hidden != true }
    }

    fun lookOf(control: PlayerControl): ControlLook = controls[control.name] ?: ControlLook()
}

/** The tile row of a live channel (the TV-box player): order, which tiles show, and how they look. */
data class LiveTilesSpec(
    val order: List<String>? = null,
    val tiles: Map<String, ControlLook> = emptyMap(),
    val look: BarLook = BarLook(),
) {
    /** [ids] in the viewer's own order, reshuffled and thinned by the spec. */
    fun arrange(ids: List<String>): List<String> {
        val first = order.orEmpty().filter { it in ids }
        return (first + ids.filter { it !in first }).filter { tiles[it]?.hidden != true }
    }

    fun lookOf(id: String): ControlLook = tiles[id] ?: ControlLook()
}

data class PlayerSpec(val film: FilmBarSpec = FilmBarSpec(), val live: LiveTilesSpec = LiveTilesSpec())

/** Everything an AI client may change about the app's screens. For now: the player. */
data class UiSpec(val player: PlayerSpec = PlayerSpec(), val screens: Map<String, JSONObject> = emptyMap()) {
    fun isEmpty(): Boolean = player == PlayerSpec() && screens.isEmpty()
}

object UiLimits {
    const val LABEL_MAX = 14
    const val URL_MAX = 500
    val REQUIRED = setOf(PlayerControl.VOLUME, PlayerControl.AUDIO, PlayerControl.SUBTITLES)

    /** The live tile row keeps the way into Settings, so a layout can always be undone from the player. */
    val LIVE_TILE_IDS: List<String>
        get() = (tv.own.owntv.core.settings.PlayerTile.entries - tv.own.owntv.core.settings.PlayerTile.RECENTS).map { it.name }
    const val LIVE_REQUIRED = "SETTINGS"
    val SHAPES = listOf("ROUNDED", "CIRCLE", "SQUARE")
    const val MIN_CONTRAST = 3.0
}

sealed interface UiParse {
    data class Ok(val spec: UiSpec, val json: JSONObject) : UiParse
    data class Refused(val errors: List<String>) : UiParse
}

/**
 * Reads and checks a UI spec. A spec is a JSON object; the whole thing is refused when any value is wrong, so a half
 * applied screen cannot happen. [merge] applies a patch to what is stored (a JSON null resets a field).
 */
object UiSpecs {
    /** Icon names the app can draw; the app fills it in at start (core does not know the icon set). */
    @Volatile
    var knownIcons: Set<String> = emptySet()

    fun merge(base: JSONObject, patch: JSONObject): JSONObject {
        val out = JSONObject(base.toString())
        patch.keys().forEach { key ->
            val value = patch.get(key)
            when {
                // A screen is one drawing: a new one replaces the old whole (null removes it), it is not mixed in.
                key == SCREENS && value is JSONObject -> {
                    val all = out.optJSONObject(SCREENS) ?: JSONObject()
                    value.keys().forEach { id -> if (value.isNull(id)) all.remove(id) else all.put(id, value.get(id)) }
                    if (all.length() == 0) out.remove(SCREENS) else out.put(SCREENS, all)
                }
                value == JSONObject.NULL -> out.remove(key)
                value is JSONObject && out.optJSONObject(key) != null -> out.put(key, merge(out.getJSONObject(key), value))
                else -> out.put(key, value)
            }
        }
        return out
    }

    fun parse(json: JSONObject, lightTheme: Boolean): UiParse {
        val errors = ArrayList<String>()
        val unknown = json.keys().asSequence().filter { it != PLAYER && it != SCREENS }.toList()
        if (unknown.isNotEmpty()) errors.add("unknown zone: ${unknown.joinToString(",")}; zones are \"player\" and \"screens\", see get_ui_schema")
        val player = json.optJSONObject(PLAYER)?.let { PlayerParser(lightTheme, errors).parse(it) } ?: PlayerSpec()
        val screens = LinkedHashMap<String, JSONObject>()
        json.optJSONObject(SCREENS)?.let { all ->
            val checker = SduiValidator(lightTheme, errors)
            all.keys().forEach { id ->
                val root = all.optJSONObject(id)
                if (root == null) errors.add("screens.$id must be a block object") else {
                    checker.check(id, root)
                    screens[id] = root
                }
            }
        }
        return if (errors.isEmpty()) UiParse.Ok(UiSpec(player, screens), json) else UiParse.Refused(errors.take(MAX_ERRORS))
    }

    /** A stored spec read back without the strict contrast rule (it passed it when it was applied). */
    fun parseStored(raw: String?): UiSpec = runCatching {
        (parse(JSONObject(raw ?: "{}").also(::renameSections), lightTheme = false) as? UiParse.Ok)?.spec
    }.getOrNull() ?: UiSpec()

    /** A layout drawn for an older version keeps its buttons: a section that has a new name opens under it. */
    internal fun renameSections(node: Any?) {
        when (node) {
            is JSONObject -> {
                RENAMED_SECTIONS[node.optString("section")]?.let { node.put("section", it) }
                node.keys().asSequence().toList().forEach { renameSections(node.opt(it)) }
            }
            is JSONArray -> for (i in 0 until node.length()) renameSections(node.opt(i))
        }
    }

    private val RENAMED_SECTIONS = mapOf("DOWNLOADS" to "RECORDINGS")

    private const val PLAYER = "player"
    private const val SCREENS = "screens"
    private const val MAX_ERRORS = 12
}

private class PlayerParser(private val light: Boolean, private val errors: MutableList<String>) {
    fun parse(o: JSONObject): PlayerSpec {
        only(o, "player", setOf("film", "live"))
        val film = o.optJSONObject("film")?.let { film(it) } ?: FilmBarSpec()
        val live = o.optJSONObject("live")?.let { live(it) } ?: LiveTilesSpec()
        return PlayerSpec(film, live)
    }

    private fun film(o: JSONObject): FilmBarSpec {
        only(o, "player.film", setOf("media", "tools", "controls", "look"))
        val media = idList(o, "player.film", "media") { id -> PlayerControl.entries.any { it.name == id && it.onTv } }
        val tools = idList(o, "player.film", "tools") { id -> PlayerControl.entries.any { it.name == id && it.onTv } }
        val seen = media.orEmpty() + tools.orEmpty()
        if (seen.size != seen.toSet().size) errors.add("player.film: a control is listed twice in media and tools")
        val look = o.optJSONObject("look")?.let { barLook(it, "player.film.look") } ?: BarLook()
        val controls = controlMap(o, "player.film", "controls", look, { id -> PlayerControl.entries.any { it.name == id && it.onTv } }) {
            it in UiLimits.REQUIRED.map { c -> c.name }
        }
        return FilmBarSpec(media, tools, controls, look)
    }

    private fun live(o: JSONObject): LiveTilesSpec {
        only(o, "player.live", setOf("order", "tiles", "look"))
        val valid = { id: String -> id in UiLimits.LIVE_TILE_IDS }
        val order = idList(o, "player.live", "order", valid)
        val look = o.optJSONObject("look")?.let { barLook(it, "player.live.look") } ?: BarLook()
        val tiles = controlMap(o, "player.live", "tiles", look, valid) { it == UiLimits.LIVE_REQUIRED }
        return LiveTilesSpec(order, tiles, look)
    }

    private fun controlMap(o: JSONObject, where: String, key: String, look: BarLook, valid: (String) -> Boolean, required: (String) -> Boolean): Map<String, ControlLook> {
        val out = HashMap<String, ControlLook>()
        val c = o.optJSONObject(key) ?: return out
        c.keys().forEach { name ->
            val item = c.optJSONObject(name)
            when {
                !valid(name) -> errors.add("$where.$key: unknown id $name")
                item == null -> errors.add("$where.$key.$name must be an object")
                else -> out[name] = controlLook("$where.$key.$name", item, look, required(name))
            }
        }
        return out
    }

    private fun idList(o: JSONObject, where: String, key: String, valid: (String) -> Boolean): List<String>? {
        if (!o.has(key)) return null
        val a = o.optJSONArray(key) ?: return errors.add("$where.$key must be an array of ids").let { null }
        val out = ArrayList<String>()
        for (i in 0 until a.length()) {
            val n = a.optString(i)
            if (!valid(n)) errors.add("$where.$key: unknown id $n") else out.add(n)
        }
        return out
    }

    private fun controlLook(where: String, o: JSONObject, bar: BarLook, required: Boolean): ControlLook {
        only(o, where, setOf("hidden", "label", "glyph", "tint", "scalePercent"))
        val hidden = bool(o, "hidden", where)
        if (hidden == true && required) errors.add("$where cannot be hidden: the viewer needs it to control playback")
        val label = text(o, "label", UiLimits.LABEL_MAX)
        val glyph = o.optString("glyph").takeIf { o.has("glyph") }
        if (glyph != null && glyph != "TEXT" && glyph !in UiSpecs.knownIcons && !url(glyph)) {
            errors.add("$where.glyph must be an icon name, TEXT or an http(s) link")
        }
        val tint = color(o, "tint", surface(bar))
        return ControlLook(hidden, label, glyph, tint, int(o, "scalePercent", MIN_SCALE, MAX_SCALE))
    }

    private fun barLook(o: JSONObject, where: String): BarLook {
        only(o, where, setOf("shape", "radius", "tileWidth", "captions", "captionSizePercent", "iconSizePercent", "tileFill", "tileFillAlpha", "ink", "accent"))
        val shape = o.optString("shape").takeIf { o.has("shape") }
        if (shape != null && shape !in UiLimits.SHAPES) errors.add("$where.shape must be one of ${UiLimits.SHAPES.joinToString()}")
        val fill = color(o, "tileFill", null, allowDark = true)
        val surface = fill ?: if (light) "#F4F7F5" else "#000000"
        return BarLook(
            shape, int(o, "radius", 0, MAX_RADIUS), int(o, "tileWidth", MIN_TILE, MAX_TILE), bool(o, "captions", where),
            int(o, "captionSizePercent", MIN_TEXT, MAX_TEXT), int(o, "iconSizePercent", MIN_ICON, MAX_ICON), fill,
            int(o, "tileFillAlpha", 0, PERCENT), color(o, "ink", surface), color(o, "accent", surface),
        )
    }

    private fun surface(bar: BarLook): String = bar.tileFill ?: if (light) "#F4F7F5" else "#000000"

    private fun only(o: JSONObject, where: String, allowed: Set<String>) {
        o.keys().asSequence().filter { it !in allowed }.forEach { errors.add("$where: unknown field $it (allowed: ${allowed.joinToString()})") }
    }

    private fun int(o: JSONObject, key: String, min: Int, max: Int): Int? {
        if (!o.has(key)) return null
        val v = o.opt(key)
        val n = (v as? Number)?.takeIf { it.toDouble() == it.toInt().toDouble() }?.toInt()
        if (n == null || n !in min..max) errors.add("$key must be a whole number from $min to $max")
        return n?.takeIf { it in min..max }
    }

    private fun bool(o: JSONObject, key: String, where: String): Boolean? {
        if (!o.has(key)) return null
        val v = o.opt(key) as? Boolean
        if (v == null) errors.add("$where.$key must be true or false")
        return v
    }

    private fun text(o: JSONObject, key: String, max: Int): String? {
        if (!o.has(key)) return null
        val v = o.opt(key) as? String
        if (v == null || v.isBlank() || v.length > max) errors.add("$key must be 1..$max characters")
        return v?.takeIf { it.isNotBlank() && it.length <= max }
    }

    private fun url(s: String) = (s.startsWith("https://") || s.startsWith("http://")) && s.length <= UiLimits.URL_MAX && s.none { it.isWhitespace() }

    /** A colour `#RRGGBB`; it must stay readable (contrast at least 3:1) on [onSurface] when that is given. */
    private fun color(o: JSONObject, key: String, onSurface: String?, allowDark: Boolean = false): String? {
        if (!o.has(key)) return null
        val v = o.opt(key) as? String
        val rgb = v?.let { Colors.parse(it) }
        if (v == null || rgb == null) {
            errors.add("$key must be a colour like #RRGGBB")
            return null
        }
        val base = onSurface?.let { Colors.parse(it) }
        if (!allowDark && base != null && Colors.contrast(rgb, base) < UiLimits.MIN_CONTRAST) {
            errors.add("$key $v is too close to the background $onSurface: contrast must be at least ${UiLimits.MIN_CONTRAST.toInt()}:1")
            return null
        }
        return v.uppercase()
    }

    private companion object {
        const val MIN_SCALE = 70
        const val MAX_SCALE = 160
        const val MAX_RADIUS = 60
        const val MIN_TILE = 72
        const val MAX_TILE = 200
        const val MIN_TEXT = 70
        const val MAX_TEXT = 160
        const val MIN_ICON = 60
        const val MAX_ICON = 180
        const val PERCENT = 100
    }
}

/** Colour maths for the contrast rule (WCAG relative luminance). */
object Colors {
    private val HEX = Regex("^#[0-9a-fA-F]{6}$")
    private val HEX_ALPHA = Regex("^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")

    /** `#RRGGBB` or `#RRGGBBAA`: the colour part (the alpha is the renderer's business). */
    fun parseAlpha(s: String): Int? = if (HEX_ALPHA.matches(s)) s.substring(1, 1 + RGB_DIGITS).toInt(HEX_RADIX) else null

    fun parse(s: String): Int? = if (HEX.matches(s)) s.substring(1).toInt(HEX_RADIX) else null

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + OFFSET) / (minOf(la, lb) + OFFSET)
    }

    private fun luminance(rgb: Int): Double {
        fun ch(v: Int): Double {
            val c = v / MAX_CHANNEL
            return if (c <= LINEAR_CUT) c / LINEAR_DIV else Math.pow((c + GAMMA_OFF) / GAMMA_DIV, GAMMA)
        }
        return R_W * ch(rgb shr RED_SHIFT and BYTE) + G_W * ch(rgb shr GREEN_SHIFT and BYTE) + B_W * ch(rgb and BYTE)
    }

    private const val HEX_RADIX = 16
    private const val RGB_DIGITS = 6
    private const val OFFSET = 0.05
    private const val MAX_CHANNEL = 255.0
    private const val LINEAR_CUT = 0.03928
    private const val LINEAR_DIV = 12.92
    private const val GAMMA_OFF = 0.055
    private const val GAMMA_DIV = 1.055
    private const val GAMMA = 2.4
    private const val R_W = 0.2126
    private const val G_W = 0.7152
    private const val B_W = 0.0722
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val BYTE = 0xFF
}
