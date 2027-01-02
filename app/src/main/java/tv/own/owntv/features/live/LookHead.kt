package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import tv.own.owntv.features.shell.awayFromMenu
import tv.own.owntv.features.shell.components.clearOfClock
import tv.own.owntv.features.shell.isUpPress
import tv.own.owntv.features.shell.towardsMenu
import tv.own.owntv.ui.theme.mpx

/**
 * The line over the channels: the [title], then the switch of looks [at] the edge of the column right of the list. Both
 * end before the clock, and a long title gives way to the switch.
 */
@Suppress("FunctionNaming")
@Composable
internal fun LookHead(
    at: Dp,
    modifier: Modifier = Modifier,
    looks: @Composable () -> Unit,
    title: @Composable () -> Unit,
) {
    val between = GAP.mpx
    Layout(listOf(title, looks), modifier.clearOfClock()) { (titles, switches), room ->
        val switch = switches.first().measure(Constraints())
        val x = minOf(at.roundToPx(), room.maxWidth - switch.width).coerceAtLeast(0)
        val name = titles.first().measure(Constraints(maxWidth = (x - between.roundToPx()).coerceAtLeast(0)))
        layout(room.maxWidth, name.height) {
            name.placeRelative(0, 0)
            switch.placeRelative(x, (name.height - switch.height) / 2)
        }
    }
}

/**
 * Where the remote goes from the switch standing apart from the buttons over the list: [below] it, [above] it and, from
 * its first look, to what is [before] it. [entry] is the look in use: that is where the remote comes in.
 */
internal class LookKeys(
    val entry: FocusRequester,
    private val before: () -> Unit,
    private val below: () -> Unit,
    private val above: (KeyEvent) -> Unit,
) {
    /** With the cursor on look [cell] of those up to [last]. True when the key is used up here. */
    fun take(e: KeyEvent, cell: Int, last: Int): Boolean {
        val isDown = e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown
        when {
            isDown -> below()
            e.isUpPress -> above(e)
            e.towardsMenu && cell == 0 -> before()
            else -> return e.awayFromMenu && cell == last
        }
        return true
    }
}

/**
 * An arrow that finds the switch by itself comes in on the look in use, never on the nearest one. ▼ comes from nowhere:
 * the first key after a mouse or a finger looks for a place from the top of the screen, and it belongs to the [channels].
 */
internal fun Modifier.entersLooks(entry: FocusRequester, channels: () -> Unit): Modifier = focusProperties {
    onEnter = {
        when (requestedFocusDirection) {
            FocusDirection.Down -> channels()
            FocusDirection.Up, FocusDirection.Left, FocusDirection.Right -> entry.requestFocus()
            else -> Unit
        }
    }
}

private const val GAP = 28
