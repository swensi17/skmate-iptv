@file:Suppress("FunctionNaming", "MagicNumber")

package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.core.settings.InfoClockPlace
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Tells [skips] whether its buttons may stand now; once this leaves the screen, they may not. */
@Composable
internal fun SkipsHere(skips: FilmSkips, canShow: Boolean, isUp: Boolean = false) {
    SideEffect {
        skips.canShow = canShow
        if (skips.keys.isUp != isUp) skips.keys.raise(isUp)
    }
    DisposableEffect(skips) { onDispose { skips.canShow = false } }
}

/**
 * Over the film and its controls: leave the ad or the intro, or watch it. The keys come by [SkipKeys.takes], before
 * the controls get them, so OK never stops the film instead. With the controls up the cursor itself follows, and [play]
 * takes it when the remote goes down or the buttons are gone; Back puts them away.
 */
@Composable
internal fun BoxScope.SkipButtons(isUp: Boolean, canShow: Boolean, play: FocusRequester) {
    val skips = LocalFilmSkips.current ?: return
    SkipsHere(skips, canShow, isUp)
    val part = skips.offer.takeIf { canShow }
    BackHandler(enabled = skips.keys.lit != null) { skips.keep() }
    val cursor = remember(skips) { SkipCursor(skips) }
    val lit = skips.keys.lit
    LaunchedEffect(lit, isUp, cursor.on) { cursor.follow(lit, isUp, play) }
    if (part == null) return
    val clock = if (LocalTvBoxCornerClock.current == InfoClockPlace.BOTTOM_RIGHT) CLOCK else 0
    val place = if (isUp) {
        Modifier.absoluteOffset { IntOffset(0, -skips.keys.panel - (ABOVE + clock).mpx.roundToPx()) }
            .absolutePadding(right = UP_SIDE.mpx)
    } else {
        Modifier.absolutePadding(right = SIDE.mpx, bottom = LOW.mpx)
    }
    // Skipping is on the left in every language: the arrows go by the screen.
    Row(Modifier.align(AbsoluteAlignment.BottomRight).then(place), Arrangement.Absolute.spacedBy(GAP.mpx)) {
        for (key in SkipKey.entries) {
            val text = if (key == SkipKey.SKIP) part.kind.label else R.string.content_key_watch
            SkipPlate(stringResource(text), key, cursor.at(key).focusProperties { canFocus = isUp })
        }
    }
}

/** The screen's own cursor, which goes after the remote ([SkipKeys]) while the controls are up. */
@Stable
private class SkipCursor(private val skips: FilmSkips) {
    private val spots = SkipKey.entries.associateWith { FocusRequester() }

    /** The button it is on. */
    var on by mutableStateOf<SkipKey?>(null)
        private set

    fun at(key: SkipKey) = Modifier.focusRequester(spots.getValue(key)).onFocusChanged {
        if (it.isFocused) {
            on = key
            skips.keys.stand(key)
        } else if (on == key && skips.offer != null) {
            // Taken off the screen under the cursor, a button may still say that the cursor is gone.
            on = null
        }
    }

    suspend fun follow(lit: SkipKey?, isUp: Boolean, play: FocusRequester) {
        val before = on
        // With the controls hidden there is nothing to stand on.
        if (!isUp || lit == null) on = null
        if (!isUp || lit == before) return
        // The controls that have just come up ask for the cursor too: after them.
        if (lit != null) withFrameNanos { }
        runCatching { (if (lit == null) play else spots.getValue(lit)).requestFocus() }
    }
}

@Composable
private fun SkipPlate(text: String, key: SkipKey, modifier: Modifier) {
    val skips = LocalFilmSkips.current ?: return
    val isLit = skips.keys.lit == key
    val touch = remember { MutableInteractionSource() }
    Box(
        Modifier.height(TALL.mpx).clip(RoundedCornerShape(ROUND.mpx)).background(if (isLit) Lit else Dark)
            .then(modifier)
            .clickable(touch, indication = null, role = Role.Button) { skips.keys.press(key) },
        Alignment.Center,
    ) {
        if (key == SkipKey.SKIP) {
            val fill = if (isLit) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.16f)
            SkipFill(skips, fill, Modifier.matchParentSize())
        }
        Text(
            text, Modifier.padding(horizontal = EDGE.mpx), style = stageText(26, 600),
            color = if (isLit) Ink else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The light that fills the button till the part goes by itself; none when it waits for the viewer. */
@Composable
internal fun SkipFill(skips: FilmSkips, color: Color, modifier: Modifier) {
    val waited = skips.waited ?: return
    // A second ahead: it is full when the part goes.
    val aim = ((waited + 1) / FilmSkips.WAIT).coerceIn(0.0, 1.0).toFloat()
    val share by animateFloatAsState(aim, tween(MotionPrefs.dur(SECOND_MS), easing = LinearEasing), label = "skip")
    Box(
        modifier.graphicsLayer {
            scaleX = share
            transformOrigin = TransformOrigin(0f, 0.5f)
        }.background(color),
    )
}

/** What is skipped, chosen over the film: the setting itself. */
@Composable
internal fun skipDialog(onDismiss: () -> Unit) {
    val skips = LocalFilmSkips.current ?: return
    val now = skips.mode
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusRetrying(focus) }
    BackHandler { onDismiss() }
    DialogScaffold(title = stringResource(R.string.skip_title), onDismiss = onDismiss) {
        items(SkipMode.entries.size) { i ->
            val mode = SkipMode.entries[i]
            OptionRow(
                label = stringResource(mode.label),
                selected = mode == now,
                modifier = if (mode == now) Modifier.focusRequester(focus) else Modifier,
                onClick = {
                    skips.choose(mode)
                    onDismiss()
                },
            )
        }
    }
}

private val Lit = Color(0xFFE9EAEC)
private val Dark = Color(24, 26, 29).copy(alpha = 0.9f)
private val Ink = Color(0xFF121212)
private const val SECOND_MS = 1_000
private const val TALL = 76
private const val EDGE = 34
private const val ROUND = 4
private const val SIDE = 50
private const val LOW = 64
private const val UP_SIDE = 80
private const val ABOVE = 12
private const val CLOCK = 110
private const val GAP = 14
