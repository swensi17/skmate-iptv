package tv.own.owntv.core.uispec

import org.json.JSONArray
import org.json.JSONObject

/**
 * Checks the screens an assistant described. Everything is refused with a sentence that says where and why, so the
 * assistant can fix it itself. The rules keep the app usable, whatever is drawn: a page has something the remote can
 * reach, a row template cannot take the row's click away, nothing is too small or too faint to read, and the size of
 * the description is capped.
 */
internal class SduiValidator(private val light: Boolean, private val errors: MutableList<String>) {
    private var nodes = 0
    private lateinit var screen: SduiScreen
    private var focusables = 0
    private var vertical = 0

    fun check(id: String, root: JSONObject) {
        val def = SduiCatalog.screens[id]
        if (def == null) {
            errors.add("screens.$id: unknown screen; screens are ${SduiCatalog.screens.keys.joinToString()}")
            return
        }
        screen = def
        if (def.host) {
            host(id, def, root)
            return
        }
        nodes = 0
        focusables = 0
        vertical = 0
        if (root.toString().length > MAX_CHARS) errors.add("screens.$id is longer than $MAX_CHARS characters: make it smaller")
        node(root, id, 0, Scope(null, emptyMap()), if (light) LIGHT_BG else DARK_BG)
        if (nodes > MAX_NODES) errors.add("screens.$id has $nodes blocks; at most $MAX_NODES")
        if (def.page && focusables == 0) {
            errors.add("screens.$id has nothing the remote can select: add a button (or a block with onClick) so the viewer can move and press OK")
        }
    }

    private var front = false

    /** A host screen: layers behind and in front of what the app draws, and a look for each zone. */
    private fun host(id: String, def: SduiScreen, root: JSONObject) {
        val at = "screens.$id"
        only(root, at, setOf("behind", "front", "zones"))
        if (root.toString().length > MAX_CHARS) errors.add("$at is longer than $MAX_CHARS characters: make it smaller")
        nodes = 0
        focusables = 0
        vertical = 0
        for (key in listOf("behind", "front")) {
            if (!root.has(key)) continue
            val layer = root.optJSONObject(key)
            if (layer == null) {
                errors.add("$at.$key must be a block object")
                continue
            }
            front = key == "front"
            node(layer, "$at.$key", 0, Scope(null, emptyMap()), if (light) LIGHT_BG else DARK_BG)
            front = false
        }
        if (nodes > MAX_NODES) errors.add("$at has $nodes blocks; at most $MAX_NODES")
        if (!root.has("zones")) return
        val zones = root.optJSONObject("zones")
        if (zones == null) {
            errors.add("$at.zones must be an object {\"<zone>\": {look}}")
            return
        }
        zones.keys().asSequence().toList().forEach { zid ->
            val zone = def.zones[zid]
            val zp = "$at.zones.$zid"
            val look = zones.optJSONObject(zid)
            when {
                zone == null -> errors.add("$zp: unknown zone; zones of $id are ${def.zones.keys.joinToString()}")
                look == null -> errors.add("$zp must be an object")
                else -> zoneLook(look, zp, zone)
            }
        }
    }

    private fun zoneLook(z: JSONObject, path: String, zone: SduiZone) {
        only(z, path, setOf("hidden", "alpha", "scale", "offsetX", "offsetY", "background", "radius", "border", "shadow"))
        if (z.has("hidden") && z.opt("hidden") !is Boolean) errors.add("$path.hidden must be true or false")
        if (z.optBoolean("hidden", false) && !zone.hideable) errors.add("$path.hidden is not allowed: ${zone.role}")
        decimal(z, "alpha", if (zone.hideable) 0.0 else MIN_ZONE_ALPHA, 1.0, path)
        decimal(z, "scale", if (zone.hideable) MIN_SCALE_F else MIN_ZONE_SCALE, if (zone.hideable) MAX_SCALE_F else MAX_ZONE_SCALE, path)
        val off = if (zone.hideable) MAX_OFFSET else MAX_ZONE_OFFSET
        number(z, "offsetX", -off, off, path)
        number(z, "offsetY", -off, off, path)
        number(z, "radius", 0, MAX_RADIUS, path)
        number(z, "shadow", 0, MAX_SHADOW, path)
        border(z, path)
        background(z, path)
    }

    /** The list item in scope: its list name and fields, so `item.x` is known inside a list's `item`. */
    private class Scope(val list: String?, val fields: Map<String, String>)

    private fun node(n: JSONObject, path: String, depth: Int, scope: Scope, bg: Int) {
        nodes++
        if (nodes > MAX_NODES + 1) return
        if (depth > MAX_DEPTH) {
            errors.add("$path is nested deeper than $MAX_DEPTH levels")
            return
        }
        val type = n.optString("type")
        if (type !in SduiCatalog.nodeTypes) {
            errors.add("$path.type \"$type\" is unknown; use one of ${SduiCatalog.nodeTypes.keys.joinToString()}")
            return
        }
        only(n, path, COMMON + (EXTRA[type] ?: emptySet()))
        val style = n.optJSONObject("style")
        if (n.has("style") && style == null) errors.add("$path.style must be an object")
        var ownBg = bg
        if (style != null) ownBg = style(style, "$path.style", bg)
        n.optJSONObject("focused")?.let { focusedStyle(it, "$path.focused") }
        condition(n, "if", path, scope)
        condition(n, "ifNot", path, scope)
        click(n, path, scope)
        if (n.has("id") && !ID.matches(n.optString("id"))) errors.add("$path.id must be 1..40 letters, digits, _ or -: the assistant reads it back in get_screen_state")
        if (front && (style?.has("background") == true || type == "image" || type == "shape" || n.has("src")) &&
            (style?.optDouble("alpha", 1.0) ?: 1.0) > MAX_FRONT_ALPHA
        ) {
            errors.add("$path covers the app: blocks with a fill or a picture in front must have style.alpha of at most $MAX_FRONT_ALPHA (use behind for solid art)")
        }
        when (type) {
            "text" -> text(n, path, scope, ownBg)
            "image" -> image(n, path, scope)
            "icon" -> when {
                n.has("src") -> image(n, path, scope)
                n.optString("icon") !in UiSpecs.knownIcons ->
                    errors.add("$path.icon \"${n.optString("icon")}\" is not an icon name; use one from get_ui_schema icons, or give src: an https link to your own png / svg / webp")
            }
            "progress" -> progress(n, path, scope)
        }
        if ((type == "lazy_column" || type == "grid") && vertical > 0) {
            errors.add("$path is a vertical list inside a scrolling block: use lazy_row, or a plain column, or take the outer scroll away")
        }
        val scrolls = if (type == "scroll" || type == "lazy_column" || type == "grid") 1 else 0
        vertical += scrolls
        if (type in CONTAINERS) children(n, path, depth, scope, ownBg)
        if (type in LISTS) items(n, path, depth, scope, ownBg)
        vertical -= scrolls
    }

    private fun children(n: JSONObject, path: String, depth: Int, scope: Scope, bg: Int) {
        if (!n.has("children")) return
        val a = n.optJSONArray("children")
        if (a == null) {
            errors.add("$path.children must be an array of blocks")
            return
        }
        if (a.length() > MAX_CHILDREN) errors.add("$path.children has ${a.length()} blocks; at most $MAX_CHILDREN in one container")
        for (i in 0 until minOf(a.length(), MAX_CHILDREN)) {
            val c = a.optJSONObject(i)
            if (c == null) errors.add("$path.children[$i] must be an object") else node(c, "$path.children[$i]", depth + 1, scope, bg)
        }
    }

    private fun items(n: JSONObject, path: String, depth: Int, scope: Scope, bg: Int) {
        val name = n.optString("items")
        val fields = screen.lists[name]
        if (fields == null) {
            val have = screen.lists.keys.joinToString().ifEmpty { "none on this screen" }
            errors.add("$path.items \"$name\" is not a list here; lists: $have")
            return
        }
        val item = n.optJSONObject("item")
        if (item == null) {
            errors.add("$path.item is needed: the block drawn once for every entry of $name")
            return
        }
        if (n.optString("type") == "grid") {
            val c = n.optInt("columns", 0)
            if (c !in 1..MAX_COLUMNS) errors.add("$path.columns must be 1..$MAX_COLUMNS")
        }
        node(item, "$path.item", depth + 1, Scope(name, fields), bg)
    }

    private fun condition(n: JSONObject, key: String, path: String, scope: Scope) {
        if (!n.has(key)) return
        val p = n.optString(key)
        val kind = lookup(p, scope)
        when {
            kind == null -> errors.add("$path.$key \"$p\" is not a value here; ${known(scope)}")
            kind != SduiCatalog.BOOL -> errors.add("$path.$key \"$p\" is $kind, not true/false: use a bool value")
        }
    }

    private fun click(n: JSONObject, path: String, scope: Scope) {
        if (!n.has("onClick")) {
            if (n.optString("type") == "button") errors.add("$path is a button without onClick: say what OK does")
            return
        }
        if (screen.host) {
            errors.add("$path.onClick is not allowed in a layer: layers are only looked at, the remote works on the app's own controls")
            return
        }
        if (!screen.page) {
            errors.add("$path.onClick is not allowed in a row template: the row itself is the button (its click opens the channel)")
            return
        }
        val a = n.optJSONObject("onClick")
        if (a == null) {
            errors.add("$path.onClick must be an object {\"action\":...}")
            return
        }
        val name = a.optString("action")
        if (name !in screen.actions) {
            errors.add("$path.onClick.action \"$name\" is unknown here; actions: ${screen.actions.keys.joinToString()}")
            return
        }
        only(a, "$path.onClick", setOf("action", "id", "key", "section"))
        val needs = when (name) {
            "open_channel", "open_movie", "open_series" -> "id"
            "resume" -> "key"
            else -> "section"
        }
        if (!a.has(needs)) errors.add("$path.onClick needs \"$needs\": ${screen.actions[name]}")
        if (name == "open_section" && a.optString("section") !in SduiCatalog.SECTIONS) {
            errors.add("$path.onClick.section must be one of ${SduiCatalog.SECTIONS.joinToString()}")
        }
        // Only what the app listed on this screen can be opened: never a number picked by hand (a hidden or locked channel).
        if (a.has(needs) && name != "open_section" && (scope.list == null || a.optString(needs).trim() != "{{item.$needs}}")) {
            errors.add("$path.onClick.$needs must be exactly {{item.$needs}} inside a list's item: only entries the app shows can be opened")
        }
        focusables++
    }

    private fun text(n: JSONObject, path: String, scope: Scope, bg: Int) {
        if (!n.has("text")) errors.add("$path.text is needed")
        bindings(n.optString("text"), "$path.text", scope)
        number(n, "size", MIN_TEXT, MAX_TEXT, path)
        number(n, "weight", MIN_WEIGHT, MAX_WEIGHT, path)
        number(n, "maxLines", 1, MAX_LINES, path)
        enum(n, "align", setOf("start", "center", "end"), path)
        val c = color(n, "color", path)
        if (c != null && Colors.contrast(c, bg) < UiLimits.MIN_CONTRAST) {
            errors.add("$path.color is too close to the background behind it: contrast must be at least ${UiLimits.MIN_CONTRAST.toInt()}:1 (text on #${"%06X".format(bg)})")
        }
    }

    private fun image(n: JSONObject, path: String, scope: Scope) {
        val src = n.optString("src")
        if (src.isBlank()) errors.add("$path.src is needed: an https link or a {{binding}} to a picture")
        val whole = WHOLE_BINDING.matchEntire(src.trim())
        when {
            whole != null -> if (lookup(whole.groupValues[1].trim(), scope) != SduiCatalog.IMAGE) {
                errors.add("$path.src {{${whole.groupValues[1].trim()}}} is not a picture value; ${known(scope)}")
            }
            src.contains("{{") -> errors.add("$path.src may be a whole {{binding}} or a plain https link, not a mix: values are never put into an address")
            src.isNotBlank() && !src.startsWith("https://") -> errors.add("$path.src must be an https link or a whole {{binding}} to a picture")
        }
        if (src.length > UiLimits.URL_MAX) errors.add("$path.src is too long")
        enum(n, "fit", setOf("crop", "fit"), path)
        color(n, "tint", path, allowDark = true)
    }

    private fun progress(n: JSONObject, path: String, scope: Scope) {
        val v = n.opt("value")
        if (v is String) {
            val p = v.removePrefix("{{").removeSuffix("}}").trim()
            val kind = lookup(p, scope)
            if (kind != SduiCatalog.NUMBER) errors.add("$path.value must be a number between 0 and 1 or a {{binding}} to a number; ${known(scope)}")
        } else if (v !is Number || v.toDouble() !in 0.0..1.0) {
            errors.add("$path.value must be 0..1 or a {{binding}}")
        }
        color(n, "color", path, allowDark = true)
        color(n, "track", path, allowDark = true)
    }

    /** Every `{{path}}` in [s] must be a value this screen provides. */
    private fun bindings(s: String, path: String, scope: Scope) {
        BINDING.findAll(s).forEach { m ->
            val p = m.groupValues[1].trim()
            if (lookup(p, scope) == null) errors.add("$path uses {{$p}} which this screen does not have; ${known(scope)}")
        }
        if (s.length > MAX_TEXT_CHARS) errors.add("$path is longer than $MAX_TEXT_CHARS characters")
    }

    private fun lookup(p: String, scope: Scope): String? =
        if (p.startsWith("item.")) scope.fields[p.removePrefix("item.")] else screen.values[p]

    private fun known(scope: Scope): String {
        val v = screen.values.keys.joinToString().take(KNOWN_CHARS)
        val i = if (scope.list != null) "; inside this list also item.${scope.fields.keys.joinToString(", item.")}" else ""
        return "available: $v$i"
    }

    // ---- style ----

    /** Checks a style and returns the background colour text on top of it will sit on. */
    private fun style(s: JSONObject, path: String, bg: Int): Int {
        only(s, path, STYLE_KEYS)
        for (k in listOf("width", "height", "minWidth", "minHeight")) size(s, k, path)
        if (s.has("weight") && (s.optDouble("weight", -1.0) !in 0.1..MAX_WEIGHT_F)) errors.add("$path.weight must be 0.1..${MAX_WEIGHT_F.toInt()}")
        padding(s, path)
        number(s, "gap", 0, MAX_GAP, path)
        number(s, "radius", 0, MAX_RADIUS, path)
        number(s, "shadow", 0, MAX_SHADOW, path)
        number(s, "offsetX", -MAX_OFFSET, MAX_OFFSET, path)
        number(s, "offsetY", -MAX_OFFSET, MAX_OFFSET, path)
        decimal(s, "alpha", 0.0, 1.0, path)
        decimal(s, "scale", MIN_SCALE_F, MAX_SCALE_F, path)
        enum(s, "align", ALIGNS, path)
        enum(s, "arrangement", setOf("start", "center", "end", "between", "around", "evenly"), path)
        border(s, path)
        return background(s, path) ?: bg
    }

    private fun focusedStyle(s: JSONObject, path: String) {
        only(s, path, setOf("background", "alpha", "scale", "border", "shadow", "radius", "color"))
        decimal(s, "alpha", 0.0, 1.0, path)
        decimal(s, "scale", MIN_SCALE_F, MAX_SCALE_F, path)
        number(s, "shadow", 0, MAX_SHADOW, path)
        number(s, "radius", 0, MAX_RADIUS, path)
        border(s, path)
        color(s, "color", path, allowDark = true)
        background(s, path)
    }

    private fun size(s: JSONObject, key: String, path: String) {
        if (!s.has(key)) return
        val v = s.opt(key)
        val ok = (v is Number && v.toInt() in 0..MAX_SIZE) || v == "fill"
        if (!ok) errors.add("$path.$key must be a number 0..$MAX_SIZE or \"fill\"")
        if (v is Number && key.startsWith("min").not() && v.toInt() in 1 until MIN_BLOCK) {
            errors.add("$path.$key ${v.toInt()} is too small to see: use 0 (none) or at least $MIN_BLOCK")
        }
    }

    private fun padding(s: JSONObject, path: String) {
        if (!s.has("padding")) return
        val v = s.opt("padding")
        val ok = when (v) {
            is Number -> v.toInt() in 0..MAX_PAD
            is JSONArray -> v.length() == 4 && (0 until 4).all { (v.opt(it) as? Number)?.toInt() in 0..MAX_PAD }
            else -> false
        }
        if (!ok) errors.add("$path.padding must be a number or [left, top, right, bottom], each 0..$MAX_PAD")
    }

    private fun border(s: JSONObject, path: String) {
        if (!s.has("border")) return
        val b = s.optJSONObject("border")
        if (b == null) {
            errors.add("$path.border must be {\"width\":2,\"color\":\"#FFFFFF\"}")
            return
        }
        only(b, "$path.border", setOf("width", "color"))
        number(b, "width", 1, MAX_BORDER, "$path.border")
        color(b, "color", "$path.border", allowDark = true)
    }

    /** Colour or gradient; returns the colour a reader sees (the first stop for a gradient), or null. */
    private fun background(s: JSONObject, path: String): Int? {
        if (!s.has("background")) return null
        val v = s.opt("background")
        if (v is String) return color(s, "background", path, allowDark = true)
        val g = (v as? JSONObject)?.optJSONObject("gradient")
        if (g == null) {
            errors.add("$path.background must be a colour like #1B2A41 or {\"gradient\":{\"colors\":[\"#000000\",\"#1B2A41\"],\"direction\":\"vertical\"}}")
            return null
        }
        only(g, "$path.background.gradient", setOf("colors", "direction"))
        enum(g, "direction", setOf("vertical", "horizontal", "diagonal"), "$path.background.gradient")
        val colors = g.optJSONArray("colors")
        if (colors == null || colors.length() !in 2..MAX_STOPS) {
            errors.add("$path.background.gradient.colors needs 2..$MAX_STOPS colours")
            return null
        }
        var first: Int? = null
        for (i in 0 until colors.length()) {
            val rgb = (colors.opt(i) as? String)?.let { Colors.parseAlpha(it) }
            if (rgb == null) errors.add("$path.background.gradient.colors[$i] must be #RRGGBB or #RRGGBBAA") else if (first == null) first = rgb
        }
        return first
    }

    // ---- small checks ----

    private fun only(o: JSONObject, where: String, allowed: Set<String>) {
        o.keys().asSequence().filter { it !in allowed }.forEach { errors.add("$where: unknown field \"$it\" (allowed: ${allowed.sorted().joinToString()})") }
    }

    private fun number(o: JSONObject, key: String, min: Int, max: Int, path: String) {
        if (!o.has(key)) return
        val v = o.opt(key) as? Number
        if (v == null || v.toDouble() != v.toInt().toDouble() || v.toInt() !in min..max) errors.add("$path.$key must be a whole number $min..$max")
    }

    private fun decimal(o: JSONObject, key: String, min: Double, max: Double, path: String) {
        if (!o.has(key)) return
        val v = (o.opt(key) as? Number)?.toDouble()
        if (v == null || v !in min..max) errors.add("$path.$key must be a number $min..$max")
    }

    private fun enum(o: JSONObject, key: String, allowed: Set<String>, path: String) {
        if (o.has(key) && o.optString(key) !in allowed) errors.add("$path.$key must be one of ${allowed.joinToString()}")
    }

    private fun color(o: JSONObject, key: String, path: String, allowDark: Boolean = false): Int? {
        if (!o.has(key)) return null
        val rgb = (o.opt(key) as? String)?.let { Colors.parseAlpha(it) }
        if (rgb == null) errors.add("$path.$key must be a colour like #RRGGBB (or #RRGGBBAA)")
        return rgb.takeIf { allowDark || it != null }
    }

    private companion object {
        const val MAX_NODES = 300
        const val MAX_DEPTH = 12
        const val MAX_CHILDREN = 60
        const val MAX_CHARS = 40_000
        const val MAX_TEXT_CHARS = 300
        const val MAX_COLUMNS = 8
        const val MAX_STOPS = 5
        const val MIN_TEXT = 12
        const val MAX_TEXT = 120
        const val MIN_WEIGHT = 100
        const val MAX_WEIGHT = 900
        const val MAX_LINES = 6
        const val MAX_SIZE = 1920
        const val MIN_BLOCK = 4
        const val MAX_PAD = 200
        const val MAX_GAP = 200
        const val MAX_RADIUS = 100
        const val MAX_SHADOW = 40
        const val MAX_OFFSET = 400
        const val MAX_BORDER = 12
        const val MAX_WEIGHT_F = 10.0
        const val MIN_SCALE_F = 0.5
        const val MAX_SCALE_F = 1.5
        const val KNOWN_CHARS = 400
        const val MIN_ZONE_ALPHA = 0.4
        const val MIN_ZONE_SCALE = 0.7
        const val MAX_ZONE_SCALE = 1.3
        const val MAX_ZONE_OFFSET = 300
        const val MAX_FRONT_ALPHA = 0.5
        const val DARK_BG = 0x000000
        const val LIGHT_BG = 0xF4F7F5

        val ID = Regex("^[A-Za-z0-9_-]{1,40}$")
        val BINDING = Regex("\\{\\{([^}]+)\\}\\}")
        val WHOLE_BINDING = Regex("^\\{\\{([^}]+)\\}\\}$")
        val CONTAINERS = setOf("column", "row", "box", "scroll", "button")
        val LISTS = setOf("grid", "lazy_row", "lazy_column")
        val ALIGNS = setOf("start", "center", "end", "top", "bottom", "topStart", "topEnd", "bottomStart", "bottomEnd")
        val COMMON = setOf("type", "style", "focused", "if", "ifNot", "onClick", "id")
        val STYLE_KEYS = setOf(
            "width", "height", "minWidth", "minHeight", "weight", "padding", "gap", "background", "alpha", "radius", "border",
            "shadow", "align", "arrangement", "scale", "offsetX", "offsetY",
        )
        val EXTRA = mapOf(
            "column" to setOf("children"), "row" to setOf("children"), "box" to setOf("children"),
            "scroll" to setOf("children"), "button" to setOf("children"),
            "grid" to setOf("items", "item", "columns"), "lazy_row" to setOf("items", "item"), "lazy_column" to setOf("items", "item"),
            "text" to setOf("text", "size", "weight", "color", "maxLines", "align"),
            "image" to setOf("src", "fit", "tint"), "icon" to setOf("icon", "tint", "src", "fit"),
            "progress" to setOf("value", "color", "track"),
        )
    }
}
