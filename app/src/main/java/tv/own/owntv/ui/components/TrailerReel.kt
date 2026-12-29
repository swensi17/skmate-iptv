package tv.own.owntv.ui.components

import android.content.Context
import android.util.Log
import android.view.ViewGroup
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/** The clips of one trailer, the best first, in YouTube's own player: one that does not play gives way to the next. */
@Stable
internal class TrailerReel(private val keys: List<String>, private val from: Float = 0f) {
    /** Which clip is tried now. */
    var at by mutableIntStateOf(0)
        private set

    /** Its picture moves: until then the film's still is shown. */
    var started by mutableStateOf(false)
        private set
    var playing by mutableStateOf(true)
        private set

    /** Seen to its end. */
    var over by mutableStateOf(false)
        private set

    /** None of the clips plays here, or there is no browser engine to play them. */
    var failed by mutableStateOf(keys.isEmpty())
        private set
    var second by mutableFloatStateOf(0f)
        private set
    var length by mutableFloatStateOf(0f)
        private set
    var quality by mutableStateOf<PlayerConstants.PlaybackQuality?>(null)
        private set
    private var player: YouTubePlayer? = null

    /** Where the viewer goes to; the player is sent there once they stop ([land]). */
    var aim by mutableStateOf<Float?>(null)
        private set

    val share: Float get() = if (length > 0f) (second / length).coerceIn(0f, 1f) else 0f

    /** The player's view; null where it cannot be made: some no-name boxes have no usable browser engine. */
    fun view(context: Context): YouTubePlayerView? = runCatching {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            val whole = ViewGroup.LayoutParams.MATCH_PARENT
            layoutParams = ViewGroup.LayoutParams(whole, whole)
            keepScreenOn = true
            // Only the picture: the keys and the touches are the app's own.
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            val bare = IFramePlayerOptions.Builder(context).controls(0).fullscreen(0).rel(0)
                .ivLoadPolicy(NO_NOTES).ccLoadPolicy(0).build()
            initialize(Listener(), bare)
        }
    }.onFailure { failed = true }.getOrNull()

    /** The clip did not play, or not in time. */
    fun next() {
        started = false
        second = 0f
        length = 0f
        if (at < keys.lastIndex) {
            at++
            player?.loadVideo(keys[at], 0f)
        } else {
            failed = true
        }
    }

    fun flip() {
        if (playing) player?.pause() else player?.play()
    }

    fun pause() {
        player?.pause()
    }

    /** The jump is shown at once: a paused player does not tell the time. */
    fun jump(seconds: Float) = goTo(second + seconds)

    fun goTo(place: Float) {
        val to = place.coerceAtLeast(0f)
        second = if (length > 0f) to.coerceAtMost((length - 1f).coerceAtLeast(0f)) else to
        aim = second
    }

    /** A held key asks for a new place many times a second: the player gets the last of them. */
    fun land() {
        aim?.let { player?.seekTo(it) }
        aim = null
    }

    fun release(view: YouTubePlayerView?) {
        player = null
        runCatching { view?.release() }
    }

    private inner class Listener : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = youTubePlayer
            youTubePlayer.loadVideo(keys[at], from)
        }

        /** Told ten times a second; the line of the time needs whole seconds. */
        override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
            if (aim != null) return
            val whole = second.toInt().coerceAtLeast(0)
            if (this@TrailerReel.second.toInt() != whole) this@TrailerReel.second = whole.toFloat()
        }

        override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
            length = duration
        }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
            Log.w("TrailerPlayer", "trailer error key=${keys[at]} error=$error")
            next()
        }

        override fun onPlaybackQualityChange(
            youTubePlayer: YouTubePlayer,
            playbackQuality: PlayerConstants.PlaybackQuality,
        ) {
            quality = playbackQuality
        }

        override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
            when (state) {
                PlayerConstants.PlayerState.ENDED -> over = true
                PlayerConstants.PlayerState.PLAYING -> {
                    started = true
                    playing = true
                }
                PlayerConstants.PlayerState.PAUSED -> playing = false
                else -> Unit
            }
        }
    }

    companion object {
        /** A clip that has not begun by then gives way to the next one. */
        const val START_MS = 15_000L
        private const val NO_NOTES = 3
    }
}
