package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import tv.own.owntv.MainActivity
import tv.own.owntv.core.player.MiniPlayerPosition
import tv.own.owntv.core.player.MiniPlayerSize
import tv.own.owntv.features.shell.components.TvBoxPanels

/** The screen the docked picture is put on, in px: the gap it keeps, and what the open panels take on either side. */
internal class MiniPlayerRoom(
    val width: Int,
    val height: Int,
    val gap: Int,
    val panelLeft: Int = 0,
    val panelRight: Int = 0,
)

/** Where the docked picture is, in px. */
internal data class MiniPlayerWindow(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val shown: Boolean = true,
)

/**
 * The docked picture in the corner the viewer chose, moved (and narrowed when it must be) just enough to leave the
 * open panels alone. It is drawn over the whole app, so without this it covered the first lines of Settings. With no
 * room near that corner it goes past the screen's edge: the sound plays on, and the picture is back once they close.
 */
internal fun miniPlayerWindow(room: MiniPlayerRoom, percent: Int, position: MiniPlayerPosition): MiniPlayerWindow {
    val across = room.width - 2 * room.gap
    val down = room.height - 2 * room.gap
    val wanted = minOf(across * MiniPlayerSize.fraction(percent), down * WIDE).roundToInt()
    val from = room.gap + room.panelLeft
    val to = room.width - room.gap - room.panelRight
    val wide = to - from >= minOf(wanted, room.width / LEAST_PART)
    val width = (if (wide) minOf(wanted, to - from) else wanted).coerceAtLeast(1)
    val height = (width / WIDE).roundToInt().coerceAtLeast(1)
    val left = when (position) {
        MiniPlayerPosition.TOP_LEFT, MiniPlayerPosition.BOTTOM_LEFT -> room.gap
        MiniPlayerPosition.TOP_CENTER, MiniPlayerPosition.BOTTOM_CENTER -> (room.width - width) / 2
        MiniPlayerPosition.TOP_RIGHT, MiniPlayerPosition.BOTTOM_RIGHT -> room.width - room.gap - width
    }
    val top = when (position) {
        MiniPlayerPosition.TOP_LEFT, MiniPlayerPosition.TOP_CENTER, MiniPlayerPosition.TOP_RIGHT -> room.gap
        else -> room.height - room.gap - height
    }
    // Beside the narrow menu it steps a little aside; across the screen it does not go, the place is the viewer's own.
    val near = if (wide) left.coerceIn(from, to - width) else room.width
    val shown = wide && abs(near - left) <= room.width / FAR_PART
    return MiniPlayerWindow(if (shown) near else room.width, top, width, height, shown)
}

/** Lays the docked picture out in its [miniPlayerWindow]; [sheet]: Settings are open over the screen. */
internal fun Modifier.miniPlayerWindow(percent: Int, position: MiniPlayerPosition, sheet: Boolean): Modifier =
    layout { measurable, constraints ->
        // The side menu and the lists beside it open from the start of the line, Settings from its end.
        val start = (TvBoxPanels.menuWidth + StartPanels.width).coerceAtMost(constraints.maxWidth.toDp()).roundToPx()
        val end = if (sheet) TvBoxPanels.sheetWidth.roundToPx() else 0
        val ltr = layoutDirection == LayoutDirection.Ltr
        val at = miniPlayerWindow(
            MiniPlayerRoom(
                constraints.maxWidth, constraints.maxHeight, MINI_GAP.dp.roundToPx(),
                panelLeft = if (ltr) start else end,
                panelRight = if (ltr) end else start,
            ),
            percent, position,
        )
        MiniPlayerPlace.outOfSight = !at.shown
        val picture = measurable.measure(Constraints.fixed(at.width, at.height))
        layout(constraints.maxWidth, constraints.maxHeight) { picture.place(at.left, at.top) }
    }

/** Whether the open panels left the docked picture any room. */
internal object MiniPlayerPlace {
    var outOfSight by mutableStateOf(false)
}

/** Under a page or a scrim over the whole screen: the docked picture is out of sight while this is on it. */
internal fun Modifier.overMiniPlayer(): Modifier = this then OverMiniPlayerElement

private data object OverMiniPlayerElement : ModifierNodeElement<OverMiniPlayerNode>() {
    override fun create() = OverMiniPlayerNode()

    override fun update(node: OverMiniPlayerNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "overMiniPlayer"
    }
}

private class OverMiniPlayerNode : Modifier.Node() {
    override fun onAttach() {
        StartPanels.open[this] = Dp.Infinity
    }

    override fun onDetach() {
        StartPanels.open.remove(this)
    }
}

/** The panels a screen has open at the start of the line (categories, a poster over everything), by their owner. */
private object StartPanels {
    val open = mutableStateMapOf<Any, Dp>()
    val width: Dp get() = open.values.maxOrNull() ?: 0.dp
}

/** While [open], the docked picture keeps clear of the panel [width] wide this is called for. */
@Suppress("FunctionNaming")
@Composable
internal fun MiniPlayerKeepsClear(open: Boolean, width: Dp) {
    val owner = remember { Any() }
    DisposableEffect(open, width) {
        if (open) StartPanels.open[owner] = width
        onDispose { StartPanels.open.remove(owner) }
    }
}

private const val WIDE = 16f / 9f

/** Narrower than this part of the screen (unless chosen so) the picture is no use: it steps out of sight instead. */
private const val LEAST_PART = 8

/** It steps aside by no more than this part of the screen: further off it stood in the middle of the page. */
private const val FAR_PART = 8

/** The gap between the docked picture and the edges, dp. */
private const val MINI_GAP = 24

/**
 * Home may shrink the picture into the system's corner window only while it is on full screen ([full]). Taken back as
 * the player leaves the screen: left standing, Home shrank the channel list itself after any channel had been watched.
 */
@Suppress("FunctionNaming")
@Composable
internal fun HomeShrinks(activity: MainActivity?, full: Boolean) {
    DisposableEffect(activity, full) {
        activity?.pipEligible = full
        onDispose { activity?.pipEligible = false }
    }
}
