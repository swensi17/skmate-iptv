@file:Suppress("FunctionNaming", "MagicNumber")

package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Tells [skips] whether its button may stand now; once this leaves the screen, it may not. */
@Composable
internal fun SkipsHere(skips: FilmSkips, canShow: Boolean) {
    SideEffect { skips.canShow = canShow }
    DisposableEffect(skips) { onDispose { skips.canShow = false } }
}

/**
 * Over the film: leaves the ad or the intro. With the controls hidden OK presses it ([FilmWind]) and Back puts it away;
 * with them up it stands over the time line and the arrows go to it. [play] takes the cursor when it is gone.
 */
@Composable
internal fun BoxScope.SkipButton(isUp: Boolean, canShow: Boolean, play: FocusRequester) {
    val skips = LocalFilmSkips.current ?: return
    SkipsHere(skips, canShow)
    val part = skips.offer.takeIf { canShow }
    BackHandler(enabled = part != null && !isUp) { skips.keep() }
    var isOn by remember { mutableStateOf(false) }
    LaunchedEffect(part == null) {
        if (part == null && isOn) {
            isOn = false
            // With the controls hidden there is nothing to stand on.
            runCatching { if (isUp) play.requestFocus() }
        }
    }
    if (part != null) SkipPlate(part.kind.label, skips, isUp) { isOn = it }
}

@Composable
private fun BoxScope.SkipPlate(label: Int, skips: FilmSkips, isUp: Boolean, onFocus: (Boolean) -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val isLit = !isUp || focused
    Box(
        Modifier.align(AbsoluteAlignment.BottomRight)
            .absolutePadding(right = (if (isUp) UP_SIDE else SIDE).mpx, bottom = (if (isUp) UP else LOW).mpx)
            .height(TALL.mpx).clip(RoundedCornerShape(ROUND.mpx)).background(if (isLit) Lit else Dark)
            // Taken off the screen under the cursor, it may still say that the cursor is gone.
            .onFocusChanged { if (it.isFocused || skips.offer != null) onFocus(it.isFocused) }
            .focusProperties { canFocus = isUp }
            .clickable(touch, indication = null, role = Role.Button, onClick = skips::leave),
        Alignment.Center,
    ) {
        val fill = if (isLit) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.16f)
        SkipFill(skips, fill, Modifier.matchParentSize())
        Text(
            stringResource(label), Modifier.padding(horizontal = EDGE.mpx), style = stageText(26, 600),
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
private const val ROUND = 18
private const val SIDE = 50
private const val LOW = 64
private const val UP_SIDE = 80
private const val UP = 330
