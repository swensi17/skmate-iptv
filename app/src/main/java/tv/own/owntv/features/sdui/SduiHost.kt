package tv.own.owntv.features.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import org.json.JSONObject
import tv.own.owntv.core.i18n.mainLocale
import tv.own.owntv.ui.theme.mpx

/**
 * A screen the app still draws itself, dressed by an assistant: a layer behind it, a layer in front, and a look for each
 * of its zones. The controls and the remote are the app's own, so nothing here can take them away.
 */
private val LocalZones = compositionLocalOf<JSONObject?> { null }

@Composable
private fun clockValues(): Map<String, Any?> {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(CLOCK_MS)
        }
    }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.mainLocale
    val time = java.text.SimpleDateFormat("HH:mm", locale).format(java.util.Date(now))
    val date = java.text.SimpleDateFormat("EEE, d MMM", locale).format(java.util.Date(now))
    return mapOf("clock.time" to time, "clock.date" to date)
}

/** Wraps [content] (a host screen [id]) with the assistant's layers; with none drawn it is just [content]. */
@Composable
fun SduiHostBox(
    id: String?,
    values: Map<String, Any?> = emptyMap(),
    pageZone: String? = null,
    modifier: Modifier = Modifier,
    layers: Boolean = true,
    content: @Composable () -> Unit,
) {
    val spec = id?.let { rememberSduiScreen(it) }
    if (spec == null) {
        Box(modifier) { content() }
        return
    }
    val data = SduiData(values + clockValues())
    val zones = spec.optJSONObject("zones")
    CompositionLocalProvider(LocalZones provides zones) {
        Box(modifier.then(if (pageZone != null) Modifier.zoneLook(zones?.optJSONObject(pageZone)) else Modifier)) {
            spec.optJSONObject("behind")?.takeIf { layers }?.let { SduiView(it, data, false, Modifier.fillMaxSize()) }
            content()
            spec.optJSONObject("front")?.takeIf { layers }?.let { SduiView(it, data, false, Modifier.fillMaxSize()) }
        }
    }
}

/** The look the assistant gave [zone] of the enclosing host screen (nothing when it gave none). */
@Composable
fun Modifier.sduiZone(zone: String): Modifier = zoneLook(LocalZones.current?.optJSONObject(zone))

@Composable
internal fun Modifier.zoneLook(z: JSONObject?): Modifier = zoneMove(z).zonePaint(z)

/** Position, size and fade of a zone: set first, so everything inside moves with it. */
@Composable
internal fun Modifier.zoneMove(z: JSONObject?): Modifier {
    if (z == null) return this
    val density = LocalDensity.current
    val dx = with(density) { z.optInt("offsetX", 0).mpx.toPx() }
    val dy = with(density) { z.optInt("offsetY", 0).mpx.toPx() }
    val scale = z.optDouble("scale", 1.0).toFloat()
    val a = if (z.optBoolean("hidden", false)) 0f else z.optDouble("alpha", 1.0).toFloat()
    return this.graphicsLayer {
        translationX = dx
        translationY = dy
        scaleX = scale
        scaleY = scale
    }.alpha(a)
}

/** Fill, rounding, border and shadow of a zone. */
@Composable
internal fun Modifier.zonePaint(z: JSONObject?): Modifier {
    if (z == null) return this
    val shape = RoundedCornerShape(z.optInt("radius", 0).mpx)
    var m: Modifier = this
    z.optInt("shadow", 0).takeIf { it > 0 }?.let { m = m.shadow(it.mpx, shape) }
    if (z.optInt("radius", 0) > 0) m = m.clip(shape)
    z.opt("background")?.let { b -> brushOf(b)?.let { m = m.background(it, shape) } }
    z.optJSONObject("border")?.let { b ->
        m = m.border(b.optInt("width", 1).mpx, colorOf(b.optString("color")) ?: Color.White, shape)
    }
    return m
}

/** Like [sduiZone], split: the move applies before what it moves, the paint on top of the zone's own fill. */
@Composable
fun Modifier.sduiZoneMove(zone: String): Modifier = zoneMove(LocalZones.current?.optJSONObject(zone))

@Composable
fun Modifier.sduiZonePaint(zone: String): Modifier = zonePaint(LocalZones.current?.optJSONObject(zone))

private const val CLOCK_MS = 15_000L
