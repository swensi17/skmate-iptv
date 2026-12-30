package tv.own.owntv.features.shell

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import tv.own.owntv.features.shell.components.TvBoxPanels
import tv.own.owntv.ui.theme.mpx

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

/** A panel that opens from the screen's start stands beside the open side menu, or the menu covers its names. */
internal fun Modifier.besideMenu(): Modifier = offset { IntOffset(TvBoxPanels.menuWidth.roundToPx(), 0) }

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
 * The channel goes on playing, heard and not seen, while Settings are open over the channels screen. Set to false, it
 * stops there and starts again on the way back: this line is all there is to change.
 */
private const val CHANNEL_PLAYS_UNDER_SETTINGS = true

/** Whether the channels screen may play its channel: always when it is [here], on top, and under Settings if so set. */
internal fun channelPlays(here: Boolean, underSettings: Boolean = CHANNEL_PLAYS_UNDER_SETTINGS): Boolean =
    here || underSettings

/** Laid out all the time, but drawn only while [seen]: under a page over the whole screen it is work for nothing. */
internal fun Modifier.drawnWhile(seen: Boolean): Modifier = drawWithContent { if (seen) drawContent() }

private const val PANEL_LINE_ALPHA = 0.16f
