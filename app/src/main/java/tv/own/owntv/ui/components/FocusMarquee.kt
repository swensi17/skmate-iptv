package tv.own.owntv.ui.components

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.theme.mpx

/**
 * A line cut short scrolls to its end while its row has focus, so a long name is read on the TV
 * without opening anything. Idle rows keep their "…"; a line that fits does not move. It goes round [PASSES] times and
 * stands: without an end it kept the screen redrawn for as long as the remote lay still.
 */
fun Modifier.focusMarquee(focused: Boolean): Modifier =
    if (focused) {
        basicMarquee(
            iterations = PASSES,
            initialDelayMillis = MARQUEE_DELAY_MS,
            repeatDelayMillis = MARQUEE_DELAY_MS,
        )
    } else {
        this
    }

/** The overflow that goes with [focusMarquee]: a scrolling line is clipped, not ended with "…". */
fun marqueeOverflow(focused: Boolean): TextOverflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis

/** A line cut short goes round without a stop for as long as it is on screen, as the player's title does. */
fun Modifier.endlessMarquee(): Modifier = basicMarquee(
    iterations = Int.MAX_VALUE,
    initialDelayMillis = MARQUEE_DELAY_MS,
    repeatDelayMillis = 0,
    spacing = MarqueeSpacing(ENDLESS_GAP.mpx),
)

private const val ENDLESS_GAP = 72
private const val PASSES = 2
private const val MARQUEE_DELAY_MS = 900

