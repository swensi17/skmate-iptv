@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

private const val JUMP_MS = 380
private const val FILL_MS = 220
private const val HIGHEST = 1.35f
private const val LOWEST = 0.92f

/** The heart's jump and how much of it is filled. What it starts with stands still. */
@Stable
private class StarMotion(on: Boolean) {
    val size = Animatable(1f)
    val fill = Animatable(if (on) 1f else 0f)
    private var last = on

    suspend fun to(on: Boolean) {
        if (on == last) return
        last = on
        val ms = MotionPrefs.partMs(MotionPrefs.Part.FAVOURITE, JUMP_MS)
        if (ms == 0) {
            fill.snapTo(if (on) 1f else 0f)
            return
        }
        coroutineScope {
            launch { fill.animateTo(if (on) 1f else 0f, tween(MotionPrefs.partMs(MotionPrefs.Part.FAVOURITE, FILL_MS))) }
            launch { if (on) jump(ms) else size.animateTo(1f, tween(ms)) }
        }
    }

    @Suppress("MagicNumber")
    private suspend fun jump(ms: Int) {
        size.animateTo(
            1f,
            keyframes {
                durationMillis = ms
                HIGHEST at ms * 2 / 5
                LOWEST at ms * 7 / 10
            },
        )
    }
}

@Composable
private fun rememberStar(on: Boolean): StarMotion {
    val star = remember { StarMotion(on) }
    LaunchedEffect(on) { star.to(on) }
    return star
}

/** The heart alone: an outline that fills with white and jumps when the channel becomes a favourite. */
@Composable
internal fun FavouriteGlyph(on: Boolean, modifier: Modifier = Modifier, outline: Color = StageColors.Muted) {
    val star = rememberStar(on)
    Box(modifier.graphicsLayer { scaleX = star.size.value; scaleY = star.size.value }) {
        OwnTVIcon(OwnTVIcon.FAVORITE, outline, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - star.fill.value })
        OwnTVIcon(
            OwnTVIcon.FAVORITE, StageColors.Text, filled = true,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = star.fill.value
                scaleY = star.fill.value
                alpha = star.fill.value
            },
        )
    }
}

/** The small heart in a channel's row: only a favourite has one, and a new one jumps in. */
@Composable
internal fun FavouriteMark(on: Boolean, modifier: Modifier = Modifier) {
    val was = remember { mutableStateOf(on) }
    if (!on) {
        LaunchedEffect(Unit) { was.value = false }
        return
    }
    var shown by remember { mutableStateOf(was.value) }
    LaunchedEffect(Unit) { shown = true; was.value = true }
    FavouriteGlyph(shown, modifier.size(14.dp), outline = Color.Transparent)
}

private fun label(on: Boolean): Int = if (on) R.string.content_remove_favourite else R.string.content_add_favourite

private fun touch(on: Boolean): MobileHaptics = if (on) MobileHaptics.OFF else MobileHaptics.DONE

/** The button that makes a channel a favourite, [on] when it is one. */
@Composable
internal fun FavouriteStar(on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(label(on))
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = felt(touch(on), onToggle)).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { FavouriteGlyph(on, Modifier.size(24.dp)) }
}

/** The same in a menu: the heart is seen filling, then the menu goes by [close]. */
@Composable
internal fun FavouriteRow(on: Boolean, onToggle: () -> Unit, close: (() -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    MobileRow(
        stringResource(label(on)),
        {
            if (!pressed) {
                pressed = true
                onToggle()
                scope.launch {
                    delay(MotionPrefs.partMs(MotionPrefs.Part.FAVOURITE, JUMP_MS).toLong())
                    close {}
                }
            }
        },
        lead = { FavouriteGlyph(on, Modifier.padding(end = 16.dp).size(24.dp), outline = StageColors.Text) }, touch = touch(on), inset = true,
    )
}

private const val BURST_MS = 650
private const val BURST_IN = 0.28f
private const val BURST_REST = 0.45f
private const val BURST_OUT = 0.7f
private const val BURST_FROM = 0.3f
private const val BURST_HIGH = 1.2f
private const val BURST_GROUND = 0.82f

/** The heart over a channel's picture after two taps: it jumps in, stands a moment and melts. [times] counts the taps. */
@Composable
internal fun FavouriteBurst(times: Int, on: Boolean, modifier: Modifier = Modifier) {
    val way = remember { Animatable(1f) }
    LaunchedEffect(times) {
        val ms = MotionPrefs.partMs(MotionPrefs.Part.FAVOURITE, BURST_MS)
        if (times == 0 || ms == 0) return@LaunchedEffect
        way.snapTo(0f)
        way.animateTo(1f, tween(ms, easing = LinearEasing))
    }
    val seen by remember { derivedStateOf { way.value < 1f } }
    if (!seen) return
    val ground = LocalStagePalette.current.page
    Box(
        modifier.graphicsLayer { alpha = burstAlpha(way.value) }.background(ground.copy(alpha = BURST_GROUND)), contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(
            OwnTVIcon.FAVORITE, if (on) StageColors.Text else StageColors.Muted, filled = on,
            modifier = Modifier.size(30.dp).graphicsLayer {
                val size = burstSize(way.value, on)
                scaleX = size
                scaleY = size
            },
        )
    }
}

private fun burstAlpha(way: Float): Float = when {
    way < BURST_IN / 2 -> way / (BURST_IN / 2)
    way < BURST_OUT -> 1f
    else -> (1f - way) / (1f - BURST_OUT)
}

/** In with a jump when it is lit, and only smaller when it goes out. */
private fun burstSize(way: Float, on: Boolean): Float = when {
    !on -> 1f - BURST_FROM * way
    way < BURST_IN -> BURST_FROM + (BURST_HIGH - BURST_FROM) * (way / BURST_IN)
    way < BURST_REST -> BURST_HIGH + (1f - BURST_HIGH) * ((way - BURST_IN) / (BURST_REST - BURST_IN))
    else -> 1f
}
