@file:Suppress("MaxLineLength", "MatchingDeclarationName")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.features.mobile.Stand

private const val WIDE_SHARE = 0.62f
private const val FILM_WIDTH = 16f
private const val FILM_HEIGHT = 9f
private const val HALF = 0.5f

/** The picture's corners in the strip. */
private val StripCorner = 4.dp

/** Where the player goes from here: how it stands now, how it stands once put [after], and the places kept for it. */
internal class PlayerStands(val now: Stand, val after: Stand, private val strip: Rect?, private val dock: Rect?) {
    fun slotOf(stand: Stand): Rect? = if (stand == Stand.DOCK) dock else strip
}

/**
 * Every place the player has now. [big] is its open layout, also while it leaves for the strip, and [page] the
 * picture's place there; [view] is how the video itself is laid out. [target] and [rest] are for [PlayerMotion].
 */
@Suppress("LongParameterList")
internal class PlayerStage(
    val layout: PlayerLayout,
    val mini: Boolean,
    val big: PlayerLayout,
    val window: Size,
    val page: Rect,
    val view: Rect,
    val target: Spot,
    val rest: Spot?,
)

@Composable
internal fun BoxWithConstraintsScope.playerStage(stands: PlayerStands, expanded: Boolean, pip: Boolean, insets: PaddingValues): PlayerStage {
    val mini = stands.now != Stand.OPEN
    val window = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val slot = stands.slotOf(stands.now)
    val opens = playerLayout(maxWidth.value, maxHeight.value, mini = false, expanded = false, pip = pip)
    val docked = stands.now == Stand.DOCK && !pip && slot != null
    val layout = if (docked) PlayerLayout.DOCK else playerLayout(maxWidth.value, maxHeight.value, mini, expanded, pip)
    val last = remember { arrayOf(opens) }
    val big = if (layout.small) last[0] else layout
    SideEffect { last[0] = big }
    val page = placeOf(big, window, insets)
    val opened = placeOf(opens, window, insets)
    if (!layout.small) {
        val target = Spot.of(page, open = 1f)
        return PlayerStage(layout, mini, big, window, page, view = page, target, restOf(stands, target, opened, window))
    }
    val view = if (docked) slot else stripView(slot, opened, window)
    return PlayerStage(layout, mini, big, window, page, view, putAt(slot, layout, window), rest = null)
}

/** The place of an open player's picture. */
@Composable
private fun placeOf(layout: PlayerLayout, window: Size, insets: PaddingValues): Rect = with(LocalDensity.current) {
    val top = insets.calculateTopPadding().toPx()
    val left = insets.calculateLeftPadding(LayoutDirection.Ltr).toPx()
    val right = insets.calculateRightPadding(LayoutDirection.Ltr).toPx()
    val free = window.width - left - right
    when (layout) {
        PlayerLayout.PAGE -> {
            // On a tall tablet a full-width picture would leave no room for the list.
            Rect(Offset(left, top), Size(free, minOf(free * (FILM_HEIGHT / FILM_WIDTH), window.height * HALF)))
        }
        PlayerLayout.SIDE -> {
            val w = free * WIDE_SHARE
            val x = if (LocalLayoutDirection.current == LayoutDirection.Rtl) window.width - right - w else left
            Rect(Offset(x, top), Size(w, w * (FILM_HEIGHT / FILM_WIDTH)))
        }
        else -> Rect(Offset.Zero, window)
    }
}

/** The picture put away at [slot]; without one (the keyboard took its room) it waits under the window. */
@Composable
private fun putAt(slot: Rect?, layout: PlayerLayout, window: Size): Spot {
    val corner = with(LocalDensity.current) { StripCorner.toPx() }
    return slot?.let { Spot.of(it, open = 0f, corner = if (layout == PlayerLayout.MINI) corner else 0f) }
        ?: Spot(window.width / 2, window.height + window.width, window.width, open = 0f)
}

/** Where a pull down leads the picture: to its place in the strip or the dock, or from the whole screen to the page. */
@Composable
private fun restOf(stands: PlayerStands, now: Spot, page: Rect, window: Size): Spot {
    val slot = stands.slotOf(stands.after)
    return when {
        stands.after != Stand.OPEN && slot != null -> putAt(slot, if (stands.after == Stand.DOCK) PlayerLayout.DOCK else PlayerLayout.MINI, window)
        stands.after == Stand.OPEN && Spot.of(page, open = 1f) != now -> Spot.of(page, open = 1f)
        else -> now.copy(y = now.y + window.height * SINK, span = now.span * SUNK, open = SUNK)
    }
}

private const val SINK = 0.4f
private const val SUNK = 0.7f
private const val SAME_SHAPE = 1.02f

/**
 * The view in the strip is laid out as large as on the page it opens to and only drawn small: going there and back
 * its surface keeps its size. A page of another shape than a film gets a film's box as wide as fits.
 */
private fun stripView(slot: Rect?, page: Rect, window: Size): Rect {
    val span = filmSpan(page.width, page.height)
    val height = span * FILM_HEIGHT / FILM_WIDTH
    val film = page.width <= span * SAME_SHAPE && page.height <= height * SAME_SHAPE
    return Rect(slot?.topLeft ?: Offset(0f, window.height), if (film) page.size else Size(span, height))
}
