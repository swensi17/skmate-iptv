package tv.own.owntv.features.title

import android.content.Context
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.core.live.WatchSession
import tv.own.owntv.core.metadata.TrailerKeys
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.hideMiddle
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * The film's trailer behind its page, without sound, in YouTube's own player. The still lies over it and leaves only
 * while the clip runs clean ([ClipWatch]), so nothing of YouTube's is seen. A device has one video decoder to give:
 * [stop] frees it at once, and is called before the film itself is opened.
 */
@Stable
internal class FilmTrailer(private val context: Context, private val keys: List<String>) {
    /** The still makes way for the clip. */
    var shown by mutableStateOf(false)
        private set

    /** The player while there is one, and how much its picture grows for the black bands to go past the edges. */
    var view by mutableStateOf<YouTubePlayerView?>(null)
        private set
    var grow by mutableFloatStateOf(1f)
        private set

    /** The page is read further down, or is not on screen: the clip stands still. */
    var held by mutableStateOf(false)
    private var stopped = false
    private var player: YouTubePlayer? = null
    private var watch = ClipWatch()
    private var failed = false
    private var asked = ""

    /** Runs through the clips until one has been shown to its end. */
    suspend fun run() {
        // A page only passed through loads nothing.
        delay(SETTLE_MS)
        for (key in keys) {
            val by = ClipBands.grow(context, key)
            snapshotFlow { held }.first { !it }
            if (stopped) return
            grow = by
            open(key)
            if (follow()) break
        }
        shown = false
        delay(LEAVE_MS)
        release()
    }

    suspend fun obey() = snapshotFlow { held }.collect { if (it) player?.pause() else player?.play() }

    fun stop() {
        stopped = true
        release()
    }

    private fun release() {
        shown = false
        player = null
        view?.let { runCatching { it.release() } }
        view = null
    }

    /** True once the clip was shown to its end; false when the next one is to be tried. */
    private suspend fun follow(): Boolean {
        var waited = 0L
        var heard = 0L
        while (!stopped && !watch.over) {
            delay(TICK_MS)
            if (held) continue
            waited += TICK_MS
            if (watch.heard) heard += TICK_MS
            if (failed || watch.isUseless(waited, heard)) return stopped
        }
        return true
    }

    private fun open(key: String) {
        watch = ClipWatch()
        failed = false
        shown = false
        asked = key
        val ready = player
        if (ready != null) ready.loadVideo(key, 0f) else if (view == null) create()
    }

    /** Some boxes have no usable browser engine, and making the view fails there: the still stays. */
    private fun create() {
        runCatching {
            val made = YouTubePlayerView(context).apply {
                enableAutomaticInitialization = false
                val whole = ViewGroup.LayoutParams.MATCH_PARENT
                layoutParams = ViewGroup.LayoutParams(whole, whole)
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
            view = made
            val bare = IFramePlayerOptions.Builder(context).controls(0).fullscreen(0).rel(0)
                .ivLoadPolicy(NO_NOTES).build()
            made.hideMiddle()
            made.initialize(Listener(), bare)
        }.onFailure { failed = true }
    }

    private inner class Listener : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            if (stopped) return
            player = youTubePlayer
            youTubePlayer.mute()
            youTubePlayer.loadVideo(asked, 0f)
        }

        override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) = tell {
            // Told to stand still before it had begun: it begins all the same.
            val on = state == PlayerConstants.PlayerState.PLAYING
            if (on && held) youTubePlayer.pause()
            if (state == PlayerConstants.PlayerState.ENDED) ended() else playing(on)
        }

        override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) = tell { second(second) }

        override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) = tell { duration(duration) }

        override fun onPlaybackQualityChange(
            youTubePlayer: YouTubePlayer,
            playbackQuality: PlayerConstants.PlaybackQuality,
        ) = tell { quality(playbackQuality !in Soft) }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
            failed = true
        }

        private inline fun tell(what: ClipWatch.() -> Unit) {
            watch.what()
            if (!stopped) shown = watch.shown
        }
    }

    private companion object {
        const val SETTLE_MS = 1_200L
        const val LEAVE_MS = 800L
        const val TICK_MS = 250L
        const val NO_NOTES = 3
        val Soft = setOf(
            PlayerConstants.PlaybackQuality.UNKNOWN,
            PlayerConstants.PlaybackQuality.SMALL,
            PlayerConstants.PlaybackQuality.MEDIUM,
        )
    }
}

/**
 * The clips of [trailerKey] (one or several, the best first) for a page now on screen; null when none is to be shown:
 * switched off, not for this device or network, or something else is playing. [touch]: a phone or a tablet.
 */
@Composable
internal fun rememberFilmTrailer(trailerKey: String?, touch: Boolean): FilmTrailer? {
    val context = LocalContext.current
    val settings = koinInject<SettingsRepository>()
    val network = koinInject<ConnectivityObserver>()
    val session = koinInject<WatchSession>()
    val runs by produceState(false, trailerKey) {
        if (trailerKey == null) return@produceState
        val device = withContext(Dispatchers.Default) { TrailerDevice.of(context) }
        if (!device.able) return@produceState
        combine(settings.filmTrailer, network.isMetered, session.watching) { choice, metered, watching ->
            device.runs(choice, touch, metered) && watching.isEmpty()
        }.collect { value = it }
    }
    val clip = remember(trailerKey, runs) {
        val keys = if (runs) TrailerKeys.split(trailerKey.orEmpty()) else emptyList()
        if (keys.isEmpty()) null else FilmTrailer(context, keys)
    }
    if (clip != null) {
        LaunchedEffect(clip) { clip.run() }
        LaunchedEffect(clip) { clip.obey() }
        DisposableEffect(clip) { onDispose { clip.stop() } }
    }
    return clip
}

/** Whether the settings have a trailer to switch: a device that cannot run one is not offered it. */
@Composable
internal fun rememberTrailerAble(): Boolean {
    val context = LocalContext.current
    val able by produceState(TrailerDevice.isAble) {
        value = withContext(Dispatchers.Default) { TrailerDevice.of(context) }.able
    }
    return able
}

/** The clip stands still while [away] says the page is read further down, and while the app is not on screen. */
@Composable
internal fun holdTrailer(clip: FilmTrailer?, away: () -> Boolean) {
    if (clip == null) return
    var hidden by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { hidden = true }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { hidden = false }
    LaunchedEffect(clip) { snapshotFlow { hidden || away() }.collect { clip.held = it } }
}

/** Read further down than the head: the picture is no longer what is looked at. */
internal val LazyListState.isScrolled: Boolean get() = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0

/** The film takes the decoder: the clip gives it up first, then the film is opened. */
internal fun FilmTrailer?.before(onPlay: (Long) -> Unit): (Long) -> Unit = { at ->
    this?.stop()
    onPlay(at)
}

/** The clip itself, as large as the picture it stands behind. */
@Composable
internal fun BoxScope.trailerPicture(clip: FilmTrailer) {
    val view = clip.view ?: return
    AndroidView(
        factory = { view },
        modifier = Modifier.fillMaxSize().graphicsLayer {
            scaleX = clip.grow
            scaleY = clip.grow
        },
    )
}

/** How much of the still is left over the clip. */
@Composable
internal fun stillOver(clip: FilmTrailer): () -> Float {
    val left = animateFloatAsState(if (clip.shown) 0f else 1f, tween(MotionPrefs.dur(FADE_MS)), label = "trailer")
    return { left.value }
}

private const val FADE_MS = 600
