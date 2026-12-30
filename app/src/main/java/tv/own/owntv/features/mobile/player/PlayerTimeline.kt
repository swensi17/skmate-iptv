@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.ui.components.formatTimestamp

private const val MS = 1_000L

/** The line of time under the picture: the whole film, or how far back a channel can be wound. */
@Composable
internal fun PlayerTimeline(playback: MobilePlayback, state: PlayerState, modifier: Modifier = Modifier) {
    val engine = playback.engine()
    val duration by engine.duration.collectAsStateWithLifecycle()
    val rewinds by playback.models.live.canRewindLive.collectAsStateWithLifecycle()
    val archive by playback.models.live.catchupActive.collectAsStateWithLifecycle()
    // Time runs from left to right in every language, as on every player.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        when {
            playback.live && !archive -> if (rewinds) LiveLine(playback.models.live, state, modifier)
            duration > 0L -> FilmLine(playback, state, duration, modifier)
        }
    }
}

@Composable
private fun FilmLine(playback: MobilePlayback, state: PlayerState, duration: Long, modifier: Modifier) {
    val engine = playback.engine()
    val position by engine.position.collectAsStateWithLifecycle()
    val buffered by engine.bufferedMs.collectAsStateWithLifecycle()
    var aimed by remember { mutableStateOf<Float?>(null) }
    val share = aimed ?: (position.toFloat() / duration)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(formatTimestamp((share * duration).toLong()), style = MobileType.Line, color = Color.White)
        Scrubber(
            share, ((position + buffered).toFloat() / duration), Modifier.weight(1f).padding(horizontal = 10.dp),
            onAim = { aimed = it; state.aim(it) },
            onLand = { landed ->
                engine.seekBy((landed * duration).toLong() - engine.position.value)
                aimed = null
                state.landed()
            },
        )
        Text(formatTimestamp(duration), style = MobileType.Line, color = Color.White)
    }
}

@Composable
private fun LiveLine(live: LiveViewModel, state: PlayerState, modifier: Modifier) {
    val offset by live.timeshiftOffsetSec.collectAsStateWithLifecycle()
    val channel by live.previewChannel.collectAsStateWithLifecycle()
    // The whole archive is days long: the line spans its last hours, further back is picked in the guide.
    val span = remember(channel?.id) { live.currentRewindReachSec().coerceIn(1, LIVE_LINE_SEC) }
    var aimed by remember { mutableStateOf<Float?>(null) }
    val behind = offset ?: 0
    val share = aimed ?: (1f - behind.toFloat() / span).coerceIn(0f, 1f)
    val shownBehind = aimed?.let { ((1f - it) * span).toInt() } ?: behind
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (shownBehind > 0) {
            Text(
                stringResource(R.string.player_live_offset, formatTimestamp(shownBehind * MS)),
                style = MobileType.Line, color = Color.White,
            )
        }
        Scrubber(
            share, 0f, Modifier.weight(1f).padding(horizontal = 10.dp),
            onAim = { aimed = it; state.aim(it) },
            onLand = { landed ->
                live.scrubLive(((1f - landed) * span).toInt() - (live.timeshiftOffsetSec.value ?: 0))
                aimed = null
                state.landed()
            },
        )
        if (behind > 0) MobileChip(stringResource(R.string.player_go_live), selected = true, onClick = live::goToLive)
    }
}

private const val LIVE_LINE_SEC = 4 * 3_600

@Composable
internal fun Scrubber(share: Float, buffered: Float, modifier: Modifier, onAim: (Float) -> Unit, onLand: (Float) -> Unit) {
    val accent = mobileAccent
    val aim by rememberUpdatedState(onAim)
    val land by rememberUpdatedState(onLand)
    Canvas(
        modifier.height(44.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                var at = (down.position.x / size.width).coerceIn(0f, 1f)
                aim(at)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id && it.pressed } ?: break
                    change.consume()
                    at = (change.position.x / size.width).coerceIn(0f, 1f)
                    aim(at)
                }
                land(at)
            }
        },
    ) {
        val thick = 4.dp.toPx()
        val top = (size.height - thick) / 2
        val round = CornerRadius(thick / 2)
        fun bar(color: Color, part: Float) =
            drawRoundRect(color, Offset(0f, top), Size(size.width * part.coerceIn(0f, 1f), thick), round)
        bar(Color.White.copy(alpha = 0.25f), 1f)
        bar(Color.White.copy(alpha = 0.35f), buffered)
        bar(accent, share)
        drawCircle(accent, 8.dp.toPx(), Offset(size.width * share.coerceIn(0f, 1f), size.height / 2))
    }
}
