package tv.own.owntv.ui.components

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import tv.own.owntv.ui.theme.mpx

/**
 * A line cut short scrolls to its end while its row has focus, so a long name is read on the TV
 * without opening anything. Idle rows keep their "…"; a line that fits does not move. It goes round [passes] times and
 * stands with its "…" again: without an end it kept the screen redrawn for as long as the remote lay still. Under a
 * window over the page, a film's or a menu's, it stands: nobody reads it there, and the page was redrawn for it.
 */
fun Modifier.focusMarquee(focused: Boolean, passes: Int = PASSES): Modifier =
    if (focused) composed { if (LocalWindowInfo.current.isWindowFocused) running(passes) else Modifier } else this

/** The line gives no word of its end, so that is reckoned from the way it goes. */
@Composable
private fun running(passes: Int): Modifier {
    var room by remember { mutableIntStateOf(0) }
    var line by remember { mutableIntStateOf(0) }
    var isOver by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    // The sizes are read only here, never while composing: they are known after the row's first frame, and the row was
    // composed and drawn once more for them on every step down a list.
    LaunchedEffect(passes) {
        if (passes == Int.MAX_VALUE) return@LaunchedEffect
        snapshotFlow { room to line }.collectLatest { (space, whole) ->
            if (space !in 1..<whole) return@collectLatest
            delay(marqueeMs(space, whole, with(density) { Speed.toPx() }, passes))
            isOver = true
        }
    }
    // The name may change under the cursor, as the next programme begins: the new one goes round as well.
    if (isOver) return Modifier.onOtherLine { isOver = false }
    return Modifier
        .onSizeChanged { room = it.width }
        .basicMarquee(
            iterations = passes,
            initialDelayMillis = MARQUEE_DELAY_MS,
            repeatDelayMillis = MARQUEE_DELAY_MS,
            spacing = MarqueeSpacing.fractionOfContainer(SPACING),
            velocity = Speed,
        )
        .onSizeChanged { line = it.width }
}

/** Tells when the line that stands here gives way to one of another length. */
@Composable
private fun Modifier.onOtherLine(told: () -> Unit): Modifier {
    val first = remember { intArrayOf(0) }
    return layout { measurable, constraints ->
        val whole = measurable.maxIntrinsicWidth(constraints.maxHeight)
        if (first[0] == 0) first[0] = whole else if (first[0] != whole) told()
        val line = measurable.measure(constraints)
        layout(line.width, line.height) { line.place(0, 0) }
    }
}

/** How long a line of [line] pixels goes round in [room], [speed] pixels a second. */
internal fun marqueeMs(room: Int, line: Int, speed: Float, passes: Int): Long {
    val way = line + room * SPACING
    return passes * (MARQUEE_DELAY_MS + (way / speed * SECOND_MS).toLong()) + END_MS
}

/** The overflow that goes with [focusMarquee]: a line that runs is given all the room it asks for and has no "…". */
@Suppress("UNUSED_PARAMETER")
fun marqueeOverflow(focused: Boolean): TextOverflow = TextOverflow.Ellipsis

/** A line cut short goes round without a stop for as long as it is on screen, as the player's title does. */
fun Modifier.endlessMarquee(): Modifier = basicMarquee(
    iterations = Int.MAX_VALUE,
    initialDelayMillis = MARQUEE_DELAY_MS,
    repeatDelayMillis = 0,
    spacing = MarqueeSpacing(ENDLESS_GAP.mpx),
)

private const val ENDLESS_GAP = 72
private const val PASSES = 2

/** Both as the toolkit has them, named here to reckon with. */
private val Speed = 30.dp
private const val SPACING = 1f / 3f
private const val SECOND_MS = 1_000

/** The last frame of the way is shown before the line stands. */
private const val END_MS = 100L
private const val MARQUEE_DELAY_MS = 900
