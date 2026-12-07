package tv.own.owntv.features.sdui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * What the app hands to a screen an assistant drew: single values by path (`channel.name`), lists of items, and what
 * a button does ([onAction] with the action's name and its arguments, `{{item.x}}` already filled in).
 */
class SduiData(
    val values: Map<String, Any?> = emptyMap(),
    val lists: Map<String, List<Map<String, Any?>>> = emptyMap(),
    val onAction: (String, Map<String, String>) -> Unit = { _, _ -> },
)

/** Draws [root], a screen the validator has accepted. [hostFocused]: the row/page that holds it is selected. */
@Composable
fun SduiView(root: JSONObject, data: SduiData, hostFocused: Boolean = false, modifier: Modifier = Modifier) {
    Block(root, data, null, hostFocused, modifier)
}

private fun JSONObject.weightOf(): Float? = optJSONObject("style")?.takeIf { it.has("weight") }?.optDouble("weight")?.toFloat()

@Composable
private fun Block(n: JSONObject, data: SduiData, item: Map<String, Any?>?, parentFocused: Boolean, extra: Modifier = Modifier) {
    if (!visible(n, data, item)) return
    val style = n.optJSONObject("style")
    val clickable = n.has("onClick")
    val interaction = remember(n) { MutableInteractionSource() }
    val ownFocus = interaction.collectIsFocusedAsState().value
    val focused = if (clickable) ownFocus else parentFocused
    val over = n.optJSONObject("focused")?.takeIf { focused }
    val scale by animateFloatAsState(
        (over?.optDouble("scale", Double.NaN)?.takeIf { !it.isNaN() } ?: style?.optDouble("scale", 1.0) ?: 1.0).toFloat(),
        label = "sduiScale",
    )
    var m = extra
    n.optString("id").takeIf { it.isNotEmpty() }?.let { m = m.testTag(it) }
    style?.let { s ->
        if (s.has("offsetX") || s.has("offsetY")) m = m.offset(s.optInt("offsetX").mpx, s.optInt("offsetY").mpx)
    }
    m = m.graphicsLayer { scaleX = scale; scaleY = scale }
    (over?.optDouble("alpha", Double.NaN)?.takeIf { !it.isNaN() } ?: style?.optDouble("alpha", Double.NaN)?.takeIf { !it.isNaN() })
        ?.let { m = m.alpha(it.toFloat()) }
    val radius = (over?.takeIf { it.has("radius") } ?: style)?.optInt("radius", 0) ?: 0
    val shape = RoundedCornerShape(radius.mpx)
    (over?.takeIf { it.has("shadow") } ?: style)?.optInt("shadow", 0)?.takeIf { it > 0 }?.let { m = m.shadow(it.mpx, shape) }
    m = m.then(sizeOf(style))
    if (radius > 0 || over?.has("radius") == true) m = m.clip(shape)
    val bg = over?.takeIf { it.has("background") } ?: style
    bg?.opt("background")?.let { b -> brushOf(b)?.let { m = m.background(it, shape) } }
    val border = (over?.optJSONObject("border") ?: style?.optJSONObject("border"))
    if (border != null) {
        m = m.border(border.optInt("width", 1).mpx, colorOf(border.optString("color")) ?: Color.White, shape)
    } else if (clickable && focused && over == null) {
        // A button with no look of its own for "selected" still shows where the remote is.
        m = m.border(FOCUS_RING.mpx, Color.White.copy(alpha = FOCUS_RING_ALPHA), shape)
    }
    if (clickable) m = m.clickable(interactionSource = interaction, indication = null) { act(n.optJSONObject("onClick"), data, item) }
    style?.let { m = m.then(paddingOf(it)) }
    val tintOver = over?.optString("color")?.takeIf { it.isNotEmpty() }?.let(::colorOf)
    when (n.optString("type")) {
        "column", "button" -> Column(
            m, verticalArrangement = arrangementV(style), horizontalAlignment = alignH(style?.optString("align")),
        ) { kids(n, data, item, focused) { w -> Modifier.weight(w) } }
        "row" -> Row(
            m, horizontalArrangement = arrangementH(style), verticalAlignment = alignV(style?.optString("align")),
        ) { kids(n, data, item, focused) { w -> Modifier.weight(w) } }
        "box" -> Box(m, contentAlignment = alignBox(style?.optString("align"))) { kids(n, data, item, focused) { Modifier } }
        "scroll" -> Column(
            m.verticalScroll(rememberScrollState()), verticalArrangement = arrangementV(style),
            horizontalAlignment = alignH(style?.optString("align")),
        ) { kids(n, data, item, focused) { Modifier } }
        "shape" -> Box(m)
        "spacer" -> Box(m)
        "text" -> TextBlock(n, data, item, focused, tintOver, m)
        "image" -> ImageBlock(n, data, item, m)
        "icon" -> IconBlock(n, data, item, tintOver, m)
        "progress" -> ProgressBlock(n, data, item, m)
        "lazy_row" -> {
            val list = data.lists[n.optString("items")].orEmpty()
            val node = n.optJSONObject("item") ?: return
            LazyRow(m, horizontalArrangement = Arrangement.spacedBy((style?.optInt("gap") ?: 0).mpx), contentPadding = PaddingValues(0.mpx)) {
                items(list) { entry -> Block(node, data, entry, focused) }
            }
        }
        "lazy_column" -> {
            val list = data.lists[n.optString("items")].orEmpty()
            val node = n.optJSONObject("item") ?: return
            LazyColumn(m, verticalArrangement = Arrangement.spacedBy((style?.optInt("gap") ?: 0).mpx)) {
                items(list) { entry -> Block(node, data, entry, focused) }
            }
        }
        "grid" -> {
            val list = data.lists[n.optString("items")].orEmpty()
            val node = n.optJSONObject("item") ?: return
            val gap = (style?.optInt("gap") ?: 0).mpx
            LazyVerticalGrid(
                GridCells.Fixed(n.optInt("columns", 1).coerceIn(1, MAX_COLUMNS)), m,
                horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
            ) { items(list) { entry -> Block(node, data, entry, focused) } }
        }
    }
}

/** Draws the children of [n]; [weighted] turns a `style.weight` into the parent's weight modifier. */
@Composable
private fun kids(n: JSONObject, data: SduiData, item: Map<String, Any?>?, focused: Boolean, weighted: (Float) -> Modifier) {
    val a: JSONArray = n.optJSONArray("children") ?: return
    for (i in 0 until a.length()) {
        val c = a.optJSONObject(i) ?: continue
        Block(c, data, item, focused, c.weightOf()?.let(weighted) ?: Modifier)
    }
}

@Composable
private fun TextBlock(n: JSONObject, data: SduiData, item: Map<String, Any?>?, focused: Boolean, tintOver: Color?, m: Modifier) {
    val text = fill(n.optString("text"), data, item)
    val color = tintOver ?: colorOf(n.optString("color")) ?: Color.White
    Text(
        text,
        style = stageText(n.optInt("size", DEFAULT_TEXT), n.optInt("weight", DEFAULT_WEIGHT)),
        color = color,
        maxLines = n.optInt("maxLines", Int.MAX_VALUE).coerceAtLeast(1),
        overflow = TextOverflow.Ellipsis,
        textAlign = when (n.optString("align")) {
            "center" -> TextAlign.Center
            "end" -> TextAlign.End
            else -> TextAlign.Start
        },
        modifier = m,
    )
}

@Composable
private fun ImageBlock(n: JSONObject, data: SduiData, item: Map<String, Any?>?, m: Modifier) {
    val src = fill(n.optString("src"), data, item)
    if (src.isBlank() || !(src.startsWith("https://") || src.startsWith("http://"))) return Box(m)
    val tint = colorOf(n.optString("tint"))
    coil3.compose.AsyncImage(
        model = src,
        contentDescription = null,
        modifier = m,
        contentScale = if (n.optString("fit") == "fit") ContentScale.Fit else ContentScale.Crop,
        colorFilter = tint?.let { ColorFilter.tint(it) },
    )
}

@Composable
private fun IconBlock(n: JSONObject, data: SduiData, item: Map<String, Any?>?, tintOver: Color?, m: Modifier) {
    if (n.has("src")) {
        val sized = if (m == Modifier) Modifier.size(DEFAULT_ICON.mpx) else m
        ImageBlock(JSONObject(n.toString()).put("fit", n.optString("fit", "fit")), data, item, sized)
    } else {
        val icon = OwnTVIcon.entries.firstOrNull { it.name == n.optString("icon") }
        if (icon != null) {
            val tint = tintOver ?: colorOf(n.optString("tint")) ?: Color.White
            OwnTVIcon(icon, tint, m.then(if (m == Modifier) Modifier.size(DEFAULT_ICON.mpx) else Modifier))
        }
    }
}

@Composable
private fun ProgressBlock(n: JSONObject, data: SduiData, item: Map<String, Any?>?, m: Modifier) {
    val raw = n.opt("value")
    val v = when (raw) {
        is Number -> raw.toFloat()
        is String -> (lookup(raw.removePrefix("{{").removeSuffix("}}").trim(), data, item) as? Number)?.toFloat() ?: 0f
        else -> 0f
    }.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(((n.optJSONObject("style")?.optInt("radius") ?: 0)).mpx)
    Box(
        m.then(if (n.optJSONObject("style")?.has("height") != true) Modifier.height(DEFAULT_BAR.mpx) else Modifier).fillMaxWidthIfUnset(n)
            .background(colorOf(n.optString("track")) ?: Color.White.copy(alpha = TRACK_ALPHA), shape).clip(shape),
    ) {
        Box(Modifier.fillMaxWidth(v).fillMaxHeight().background(colorOf(n.optString("color")) ?: Color.White, shape))
    }
}

private fun Modifier.fillMaxWidthIfUnset(n: JSONObject): Modifier =
    if (n.optJSONObject("style")?.has("width") == true) this else fillMaxWidth()

// ---- values and bindings ----

private fun visible(n: JSONObject, data: SduiData, item: Map<String, Any?>?): Boolean {
    if (n.has("if") && lookup(n.optString("if"), data, item) != true) return false
    if (n.has("ifNot") && lookup(n.optString("ifNot"), data, item) == true) return false
    return true
}

private fun lookup(path: String, data: SduiData, item: Map<String, Any?>?): Any? =
    if (path.startsWith("item.")) item?.get(path.removePrefix("item.")) else data.values[path]

private val BINDING = Regex("\\{\\{([^}]+)\\}\\}")

private fun fill(s: String, data: SduiData, item: Map<String, Any?>?): String =
    if (!s.contains("{{")) s else BINDING.replace(s) { m ->
        when (val v = lookup(m.groupValues[1].trim(), data, item)) {
            null -> ""
            is Boolean -> ""
            is Float -> if (v % 1f == 0f) v.toInt().toString() else v.toString()
            else -> v.toString()
        }
    }

private fun act(a: JSONObject?, data: SduiData, item: Map<String, Any?>?) {
    a ?: return
    val args = HashMap<String, String>()
    a.keys().forEach { k -> if (k != "action") args[k] = fill(a.optString(k), data, item) }
    data.onAction(a.optString("action"), args)
}

// ---- style ----

internal fun colorOf(s: String?): Color? {
    if (s.isNullOrEmpty() || s[0] != '#' || (s.length != 7 && s.length != 9)) return null
    return runCatching {
        val rgb = s.substring(1, 7).toInt(HEX)
        val a = if (s.length == 9) s.substring(7, 9).toInt(HEX) else FULL_ALPHA
        Color(red = (rgb shr RED) and BYTE, green = (rgb shr GREEN) and BYTE, blue = rgb and BYTE, alpha = a)
    }.getOrNull()
}

internal fun brushOf(b: Any): Brush? {
    if (b is String) return colorOf(b)?.let { androidx.compose.ui.graphics.SolidColor(it) }
    val g = (b as? JSONObject)?.optJSONObject("gradient") ?: return null
    val cs = g.optJSONArray("colors") ?: return null
    val colors = (0 until cs.length()).mapNotNull { colorOf(cs.optString(it)) }
    if (colors.size < 2) return null
    return when (g.optString("direction", "vertical")) {
        "horizontal" -> Brush.horizontalGradient(colors)
        "diagonal" -> Brush.linearGradient(colors)
        else -> Brush.verticalGradient(colors)
    }
}

private fun dim(v: Any?, fillMod: (Modifier) -> Modifier, set: (Modifier, Dp) -> Modifier, m: Modifier): Modifier = when {
    v == "fill" -> fillMod(m)
    v is Number -> set(m, v.toInt().mpx)
    else -> m
}

private fun sizeOf(s: JSONObject?): Modifier {
    s ?: return Modifier
    var m: Modifier = Modifier
    m = dim(s.opt("width"), { it.fillMaxWidth() }, { x, d -> x.width(d) }, m)
    m = dim(s.opt("height"), { it.fillMaxHeight() }, { x, d -> x.height(d) }, m)
    if (s.has("minWidth") || s.has("minHeight")) {
        m = m.defaultMinSize(
            minWidth = (s.opt("minWidth") as? Number)?.toInt()?.mpx ?: Dp.Unspecified,
            minHeight = (s.opt("minHeight") as? Number)?.toInt()?.mpx ?: Dp.Unspecified,
        )
    }
    return m
}

private fun paddingOf(s: JSONObject): Modifier {
    val p = s.opt("padding") ?: return Modifier
    return when (p) {
        is Number -> Modifier.padding(p.toInt().mpx)
        is JSONArray -> Modifier.padding(p.optInt(0).mpx, p.optInt(1).mpx, p.optInt(2).mpx, p.optInt(3).mpx)
        else -> Modifier
    }
}

private fun arrangementH(s: JSONObject?): Arrangement.Horizontal {
    val gap = (s?.optInt("gap") ?: 0).mpx
    return when (s?.optString("arrangement")) {
        "center" -> Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
        "end" -> Arrangement.spacedBy(gap, Alignment.End)
        "between" -> Arrangement.SpaceBetween
        "around" -> Arrangement.SpaceAround
        "evenly" -> Arrangement.SpaceEvenly
        else -> Arrangement.spacedBy(gap)
    }
}

private fun arrangementV(s: JSONObject?): Arrangement.Vertical {
    val gap = (s?.optInt("gap") ?: 0).mpx
    return when (s?.optString("arrangement")) {
        "center" -> Arrangement.spacedBy(gap, Alignment.CenterVertically)
        "end" -> Arrangement.spacedBy(gap, Alignment.Bottom)
        "between" -> Arrangement.SpaceBetween
        "around" -> Arrangement.SpaceAround
        "evenly" -> Arrangement.SpaceEvenly
        else -> Arrangement.spacedBy(gap)
    }
}

private fun alignV(a: String?): Alignment.Vertical = when (a) {
    "center" -> Alignment.CenterVertically
    "bottom", "end" -> Alignment.Bottom
    else -> Alignment.Top
}

private fun alignH(a: String?): Alignment.Horizontal = when (a) {
    "center" -> Alignment.CenterHorizontally
    "end" -> Alignment.End
    else -> Alignment.Start
}

private fun alignBox(a: String?): Alignment = when (a) {
    "center" -> Alignment.Center
    "end" -> Alignment.CenterEnd
    "top" -> Alignment.TopCenter
    "bottom" -> Alignment.BottomCenter
    "topEnd" -> Alignment.TopEnd
    "bottomStart" -> Alignment.BottomStart
    "bottomEnd" -> Alignment.BottomEnd
    else -> Alignment.TopStart
}

private const val FOCUS_RING = 3
private const val FOCUS_RING_ALPHA = 0.9f
private const val MAX_COLUMNS = 8
private const val DEFAULT_TEXT = 24
private const val DEFAULT_WEIGHT = 500
private const val DEFAULT_ICON = 28
private const val DEFAULT_BAR = 4
private const val TRACK_ALPHA = 0.2f
private const val HEX = 16
private const val RED = 16
private const val GREEN = 8
private const val BYTE = 0xFF
private const val FULL_ALPHA = 255
