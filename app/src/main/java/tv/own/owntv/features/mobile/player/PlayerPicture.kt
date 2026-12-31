@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.player.AudioOnlyBadge
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.FilmStartWait
import tv.own.owntv.player.MpvVideoSurface
import tv.own.owntv.player.SubtitleOverlay
import tv.own.owntv.player.rememberFilmStart
import tv.own.owntv.ui.components.OwnTVSpinner

private const val SMALL_SUBTITLES = 0.6f
private const val NETWORK_CHECK_MS = 2_000L

/** No data for this long, and the channel is said to be silent. */
private const val SILENT_MS = 10_000L

/** Data comes and there is no picture: the engine reads the stream anew and then opens it again, and needs this long. */
private const val STUCK_MS = 20_000L
private const val LOOK_MS = 1_000L

/**
 * The picture itself, at whatever size it is given. The same call in every layout, so moving it never restarts the
 * stream. [waits]: a circle turns on it while it loads; where a play button is in sight, that one does it.
 */
@Composable
internal fun PlayerPicture(playback: MobilePlayback, small: Boolean, waits: Boolean, large: Boolean, modifier: Modifier = Modifier) {
    val onExo by playback.models.live.liveOnExo.collectAsStateWithLifecycle()
    val engine = playback.engine()
    val soundOnly by engine.audioOnlyMedia.collectAsStateWithLifecycle()
    val error by engine.error.collectAsStateWithLifecycle()
    val start = if (onExo) null else rememberFilmStart(engine, playback.source)
    Box(modifier.background(Color.Black)) {
        if (onExo) {
            ExoPreviewSurface(playback.models.live.previewEngine, Modifier.fillMaxSize(), keepAwake = true)
        } else {
            MpvVideoSurface(playback.player, Modifier.fillMaxSize(), autoFrameRate = false)
            SubtitleOverlay(playback.player, Modifier.fillMaxSize(), sizeScale = if (large) 1f else SMALL_SUBTITLES)
        }
        if (soundOnly) AudioOnlyBadge(Modifier.fillMaxSize(), compact = true)
        if (start != null && !small) FilmStartWait(start, engine, playback.source, playback.models.movies, playback.models.series)
        if (error != null) RetryOnceBack(engine::retry)
        if (playback.face == PlayFace.WAIT && error == null && !small) {
            if (waits && start?.isOver != false) OwnTVSpinner(Modifier.align(Alignment.Center), sizeDp = 44, color = Color.White)
            // Under the circle or the button that stands in its place.
            WaitWords(withoutNetwork(atOnce = false), playback.live, playback.models.live.previewEngine::receivingData, Modifier.align(Alignment.Center).padding(top = 96.dp))
        }
    }
}

/**
 * Why the circle turns: no network, or a channel that sends nothing. A channel that dropped is tried for minutes before
 * it is given up, and all that time the circle said nothing. It only looks at the engine: the tries go on by the
 * engine's own times, and a stream it brings back quickly is never called silent.
 */
@Composable
internal fun WaitWords(isOffline: Boolean, isLive: Boolean, receives: () -> Boolean, modifier: Modifier = Modifier) {
    val comes by rememberUpdatedState(receives)
    val isLong by produceState(false) {
        var waited = 0L
        var silent = 0L
        while (silent < SILENT_MS && waited < STUCK_MS) {
            delay(LOOK_MS)
            waited += LOOK_MS
            silent = if (comes()) 0L else silent + LOOK_MS
        }
        value = true
    }
    val words = when {
        isOffline -> R.string.player_error_title_internet
        isLive && isLong -> R.string.player_error_title_signal
        else -> return
    }
    Text(stringResource(words), modifier, style = MobileType.Body, color = Color.White)
}

/**
 * What failed without a network opens again by itself once there is one: the engine has given up by then, and
 * the button would be the only way back. One attempt for one loss, so a dead channel is not asked over and over.
 */
@Composable
private fun RetryOnceBack(retry: () -> Unit) {
    val without = withoutNetwork(atOnce = true)
    val lost = remember { mutableStateOf(false) }
    val again by rememberUpdatedState(retry)
    LaunchedEffect(without) {
        if (without) {
            lost.value = true
        } else if (lost.value) {
            lost.value = false
            again()
        }
    }
}

/** Whether the phone is on no network at all. Asked only where it is shown: a wait or an error on the picture. */
@Composable
internal fun withoutNetwork(atOnce: Boolean): Boolean {
    val connectivity = koinInject<ConnectivityObserver>()
    val without by produceState(atOnce && !connectivity.hasNetworkNow(), connectivity) {
        while (true) {
            delay(NETWORK_CHECK_MS)
            value = !connectivity.hasNetworkNow()
        }
    }
    return without
}
