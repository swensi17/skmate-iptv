package tv.own.owntv.features.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import tv.own.owntv.features.shell.leftOf
import tv.own.owntv.features.touch.TouchNav
import tv.own.owntv.ui.components.drawLookMark
import tv.own.owntv.ui.stage.FocusFrameLook
import tv.own.owntv.ui.stage.drawInnerRing
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * The switch's measures: the looks share the [tray] equally, whichever is chosen, so nothing beside it ever moves. The
 * bubble fills one share inside [pad]. [touch] is how high a finger finds it, with the tray in the middle.
 */
internal class LookSizes(
    val tray: DpSize,
    val pad: Dp,
    val mark: Dp,
    val trayRadius: Dp,
    val radius: Dp,
    val touch: Dp = tray.height,
)

/** The mark of the look in use in full colour, the others [quiet]. */
internal class LookInks(val chosen: Color, val quiet: Color) {
    fun of(isOn: Boolean): Color = if (isOn) chosen else quiet
}

/** The bubble [rest]s on the look in use and is [lit] under the cursor; there the marks have inks of their own. */
internal class LookPaint(
    val tray: Color,
    val rest: Color,
    val lit: Color,
    val inks: LookInks,
    val onLit: LookInks,
    val frame: FocusFrameLook,
)

/** Where the bubble stood last, on any screen: picked there, the hours open with it on its way from that place. */
internal object LookPlace {
    var last: ChannelsLook? = null
}

/** Where the bubble goes: to the cursor, and without one to the look in use. */
internal fun bubbleCell(looks: List<ChannelsLook>, cursor: ChannelsLook?, now: ChannelsLook): Int =
    looks.indexOf(cursor?.takeIf { it in looks } ?: now).coerceAtLeast(0)

/** Still for the light look, under a held key and for a viewer who wants no motion. */
internal fun bubbleMs(): Int = if (DevicePerf.lite) 0 else MotionPrefs.dur(BUBBLE_MS)

@Stable
private class LookBubble(start: Int) {
    val at = Animatable(start.toFloat())
    val light = Animatable(0f)
    var cursor by mutableStateOf<ChannelsLook?>(null)

    suspend fun goTo(cell: Int, isLit: Boolean, ms: Int) = coroutineScope {
        launch { light.goTo(if (isLit) 1f else 0f, ms) }
        at.goTo(cell.toFloat(), ms)
    }
}

private suspend fun Animatable<Float, AnimationVector1D>.goTo(value: Float, ms: Int) {
    if (ms > 0) animateTo(value, tween(ms, easing = FastOutSlowInEasing)) else snapTo(value)
}

/**
 * The switch of looks: one tray with a mark for each and one bubble under them. The bubble is read only while drawing,
 * so on its way nothing is composed or laid out again.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun LookSwitch(
    now: ChannelsLook,
    looks: List<ChannelsLook>,
    sizes: LookSizes,
    paint: LookPaint,
    onPick: (ChannelsLook) -> Unit,
    modifier: Modifier = Modifier,
    keys: LookKeys? = null,
) {
    val bubble = remember { LookBubble(bubbleCell(looks, LookPlace.last, now)) }
    val chosen by rememberUpdatedState(now)
    LaunchedEffect(looks) {
        // The first frame of a new screen is its longest: the way begins after it.
        withFrameNanos { }
        snapshotFlow {
            // A finger leaves no cursor behind: the bubble rests on the look it picked.
            val cursor = bubble.cursor.takeUnless { TouchNav.finger }
            bubbleCell(looks, cursor, chosen) to (cursor != null)
        }.collectLatest { (cell, isLit) ->
            LookPlace.last = looks.getOrNull(cell)
            bubble.goTo(cell, isLit, bubbleMs())
        }
    }
    Row(
        modifier.focusGroup().selectableGroup()
            .size(sizes.tray.width, sizes.touch)
            .drawBehind { drawLooks(looks, now, sizes, paint, bubble) }
            .onPreviewKeyEvent { keys?.take(it, looks.indexOf(bubble.cursor), looks.lastIndex) ?: false }
            .padding(horizontal = sizes.pad),
    ) {
        val entry = looks.getOrNull(bubbleCell(looks, cursor = null, now))
        for (look in looks) {
            val comesIn = keys?.entry?.takeIf { look == entry }?.let { Modifier.focusRequester(it) } ?: Modifier
            LookCell(look, isOn = look == now, bubble, comesIn.weight(1f).fillMaxHeight()) {
                // The one shown too: after Back from the hours, or with no room for the columns, another one is stored.
                onPick(look)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun LookCell(look: ChannelsLook, isOn: Boolean, bubble: LookBubble, modifier: Modifier, onClick: () -> Unit) {
    val name = stringResource(look.label)
    val self = remember { FocusRequester() }
    Box(
        modifier
            .onFocusChanged {
                if (it.isFocused) bubble.cursor = look else if (bubble.cursor == look) bubble.cursor = null
            }
            .focusRequester(self)
            // A click of a mouse brings the cursor along, as on every other button.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) runCatching { self.requestFocus() }
                    }
                }
            }
            .selectable(isOn, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = name },
    )
}

private fun DrawScope.drawLooks(
    looks: List<ChannelsLook>,
    now: ChannelsLook,
    sizes: LookSizes,
    paint: LookPaint,
    bubble: LookBubble,
) {
    val pad = sizes.pad.toPx()
    val room = size.width - 2 * pad
    val cell = room / looks.size
    val tray = sizes.tray.height.toPx()
    val over = (size.height - tray) / 2
    val top = over + pad
    val radius = sizes.radius.toPx()
    val light = bubble.light.value
    val at = bubble.at.value
    drawRoundRect(paint.tray, Offset(0f, over), Size(size.width, tray), CornerRadius(sizes.trayRadius.toPx()))
    val left = pad + layoutDirection.leftOf(at * cell, cell, room)
    val right = left + cell
    val marks = { isOnBubble: Boolean ->
        looks.forEachIndexed { i, look ->
            val away = abs(at - i)
            // Most marks lie wholly on the bubble or wholly beside it.
            val isSeen = if (isOnBubble) away < 1f else away > 0f
            if (isSeen) {
                val isOn = look == now
                val plain = paint.inks.of(isOn)
                val ink = if (isOnBubble) lerp(plain, paint.onLit.of(isOn), light) else plain
                val side = sizes.mark.toPx()
                val x = pad + layoutDirection.leftOf(i * cell, cell, room) + (cell - side) / 2
                drawLookMark(look.mark, ink, Offset(x, (size.height - side) / 2), side)
            }
        }
    }
    clipRect(left, top, right, size.height - top, ClipOp.Difference) { marks(false) }
    inset(left, top, size.width - right, top) {
        drawRoundRect(lerp(paint.rest, paint.lit, light), cornerRadius = CornerRadius(radius))
        if (light > 0f) {
            val frame = paint.frame
            drawInnerRing(frame.color.copy(alpha = frame.color.alpha * light), frame.width.toPx(), radius)
        }
    }
    clipRect(left, top, right, size.height - top) { marks(true) }
}

private const val BUBBLE_MS = 180
