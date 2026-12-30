package tv.own.owntv.features.shell

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.mpx
import kotlin.math.ceil

/**
 * The menu and the categories lie over a screen that stands still. The thin line on a panel's open side is all that
 * sets it off: no shadow and no dimming, which a weak box would draw again on every frame.
 */
internal fun Modifier.panelEndLine(ink: Color): Modifier = drawBehind {
    val line = 1.mpx.toPx().coerceAtLeast(1f)
    drawRect(
        ink.copy(alpha = PANEL_LINE_ALPHA),
        topLeft = Offset(layoutDirection.leftOf(size.width - line, line, size.width), 0f),
        size = Size(line, size.height),
    )
}

/** A panel over the screen keeps the taps on its bare parts: they reached the channel under it. */
internal fun Modifier.keepsTaps(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/**
 * How wide the categories open: from the screen's start to the end of the channel list ([listStart] + [listWidth]), up
 * to a whole pixel, so that nothing of the list is left in sight beside them. The picture and the programme stay clear.
 */
internal fun Density.categoriesWidth(listStart: Dp, listWidth: Dp): Dp =
    ceil((listStart + listWidth).toPx() - PIXEL_NOISE).toDp()

/** Over the channels the menu never stands alone: the categories, where the screen has them, come and go with it. */
internal fun categoriesShown(isOpen: Boolean, isMenuOpen: Boolean, hasPanel: Boolean): Boolean =
    isOpen || (isMenuOpen && hasPanel)

/** Under an open panel, over the rest of the screen: a tap beside the panel closes it and presses nothing else. */
@Suppress("FunctionNaming")
@Composable
internal fun TapBeside(onTap: () -> Unit) {
    val tapped by rememberUpdatedState(onTap)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { tapped() } })
}

/** How opaque the rail is on its way [at] (-1 = past the edge): it [fades] on the way out, or goes once it is there. */
internal fun railAlpha(hidden: Boolean, at: Float, fades: Boolean): Float = when {
    !hidden -> 1f
    fades -> (1f + at).coerceIn(0f, 1f)
    at <= -1f -> 0f
    else -> 1f
}

/**
 * Whether the channels screen may play its channel. When it is [here], on top, always. Under Settings the channel is
 * heard and not seen, and with the [light] look it stops, to start again on the way back: this line is the whole rule.
 */
internal fun channelPlays(here: Boolean, light: Boolean = DevicePerf.lite): Boolean = here || !light

/**
 * Laid out all the time, but drawn only while [seen]: under a page over the whole screen it is work for nothing. While
 * the channel [plays] there, one pixel is drawn, under the page: a picture nobody draws takes no more frames, and the
 * decoder waiting for it stops the sound.
 */
internal fun Modifier.drawnWhile(seen: Boolean, plays: Boolean = false): Modifier = drawWithContent {
    when {
        seen -> drawContent()
        plays -> clipRect(right = 1f, bottom = 1f) { this@drawWithContent.drawContent() }
    }
}

private const val PANEL_LINE_ALPHA = 0.16f

/** What the division of the screen into parts leaves over a whole pixel is not another pixel. */
private const val PIXEL_NOISE = 0.01f
