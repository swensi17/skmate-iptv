package tv.own.owntv.ui.components

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlin.math.abs
import kotlin.math.roundToInt

/** The player of a site as the reel needs it. */
internal interface ReelPlayer {
    fun load(key: String)
    fun play()
    fun pause()
    fun seek(to: Float)

    /** The sound, 0 to 1. */
    fun sound(share: Float)

    /** Only YouTube takes a speed. */
    fun pace(speed: Double) = Unit
}

/**
 * The clips of one trailer, the best first, in YouTube's own player: one that does not play gives way to the next.
 * An address in place of a key is the player of another site ([SiteView]).
 */
@Stable
@Suppress("TooManyFunctions")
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

    /** The sound in percent. */
    var volume by mutableIntStateOf(LOUD)
        private set
    var speed by mutableDoubleStateOf(1.0)
        private set

    /** How far the opening has come, 0 to 1, by what the site itself tells. */
    var come by mutableFloatStateOf(BEGUN)
        private set
    private var player: ReelPlayer? = null

    /** The site's player has come and takes words. */
    var isReady by mutableStateOf(false)
        private set

    /** The player itself said no: the clip is deleted, or kept to its site; or there is no browser engine. */
    private var isRefused = false

    /** It had been playing and stopped well before its end: the site let go of it, the clip itself is good. */
    var isBroken = false
        private set

    /** Nothing plays, and nobody said why: the site is closed here. */
    val isSilent: Boolean get() = failed && !isRefused

    /** YouTube did not come at all, so no other clip of it will. */
    val isClosed: Boolean get() = isSilent && !isReady && hasSpeed

    /** The last place it was seen at. */
    var reached = from
        private set

    /** The site shows its advertisement: nothing of ours lies over it, and it is not skipped. */
    var isAd by mutableStateOf(false)
        private set

    /** A player that takes no words: it is shown as it is. */
    val isPlain: Boolean = keys.firstOrNull()?.let { SiteTalk.isSite(it) && SiteTalk.of(it) == null } == true

    /** YouTube takes a speed, the others play at their own. */
    val hasSpeed: Boolean = keys.firstOrNull()?.let { !SiteTalk.isSite(it) } == true

    /** How much taller than the picture the player is to be above and below, in dp of the page: see [SiteFrame]. */
    val spare: Int = if (hasSpeed) SPARE else 0
    private var isOn = false
    private var isOwed = false
    private var settledAt = -1L

    /** Where the viewer goes to; the player is sent there once they stop ([land]). */
    var aim by mutableStateOf<Float?>(null)
        private set

    val share: Float get() = if (length > 0f) (second / length).coerceIn(0f, 1f) else 0f

    /** The player's view; null where it cannot be made: some no-name boxes have no usable browser engine. */
    fun view(context: Context): View? = runCatching {
        val key = keys.firstOrNull().orEmpty()
        if (SiteTalk.isSite(key)) SiteView(context, key, ::heard, ::shown).also { player = it } else tube(context)
    }.onFailure {
        isRefused = true
        failed = true
    }.getOrNull()

    private fun tube(context: Context): View =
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
            hideMiddle()
            initialize(Listener(), bare)
        }

    /** It did not begin in time; where the player itself did not come, the other clips are not tried. */
    fun late() {
        if (isReady || !hasSpeed) next() else failed = true
    }

    /** The player said no. A lone clip that was playing did not fail by that: it is over, or was cut short. */
    private fun refused() {
        isRefused = true
        if (!started || isAd || keys.size > 1) next() else if (length > 0f && isAtEnd) over = true else cut()
    }

    /** The player said it was the end; it says so of a stream that broke off too. */
    private fun ended() {
        playing = false
        if (keys.size > 1 || isAtEnd) over = true else cut()
    }

    private val isAtEnd: Boolean
        get() = length <= 0f || length - second <= (length * TAIL).coerceIn(LEAST_TAIL, MOST_TAIL)

    private fun cut() {
        isBroken = true
        next()
    }

    /** The clip did not play, or not in time. */
    fun next() {
        if (second > 0f) reached = second
        started = false
        come = BEGUN
        second = 0f
        length = 0f
        if (at < keys.lastIndex) {
            at++
            player?.load(keys[at])
        } else {
            failed = true
        }
    }

    fun flip() {
        if (isAd) return
        if (isPlain) {
            (player as? SiteView)?.tap()
            return
        }
        if (playing) player?.pause() else player?.play()
    }

    fun pause() {
        player?.pause()
    }

    fun sound(percent: Int) {
        volume = percent.coerceIn(0, LOUD)
        player?.sound(volume / LOUD.toFloat())
    }

    fun pace(to: Double) {
        if (!hasSpeed) return
        speed = to
        player?.pace(to)
    }

    private fun nearer(step: Float) {
        if (started) return
        come = if (step == SiteHeard.MORE) come + (ALMOST - come) * MORE else maxOf(come, step)
    }

    /** The app is on screen again: a plain player was stopped with its whole page. */
    fun wake() {
        if (isPlain) (player as? SiteView)?.onResume()
    }

    private fun shown() {
        isReady = true
        nearer(PAGE)
        if (isPlain) started = true
    }

    fun heard(site: SiteHeard) {
        if (!isAd) {
            site.length?.let { length = it }
            site.at?.let(::placed)
        }
        site.step?.let(::nearer)
        when (site.state) {
            SiteHeard.State.PLAY -> begin()
            SiteHeard.State.PAUSE -> playing = false
            SiteHeard.State.END -> if (isOn) ended()
            SiteHeard.State.ERROR -> refused()
            SiteHeard.State.AD -> {
                isAd = true
                started = true
            }
            SiteHeard.State.ON -> {
                isAd = false
                if (isOwed) begin()
            }
            null -> Unit
        }
    }

    /** After a jump the player still tells the old place for a moment. */
    private fun placed(at: Float) {
        val whole = at.toInt().coerceAtLeast(0)
        val isSettled = aim == null && SystemClock.uptimeMillis() > settledAt
        if (isSettled && second.toInt() != whole) second = whole.toFloat()
    }

    private fun begin() {
        playing = true
        started = true
        // Told under the advertisement, the film begins after it.
        isOwed = isAd
        if (isOn || isAd) return
        isOn = true
        if (from > 0f) goTo(from)
    }

    /** The jump is shown at once: a paused player does not tell the time. */
    fun jump(seconds: Float) = goTo(second + seconds)

    fun goTo(place: Float) {
        if (isAd || isPlain) return
        val to = place.coerceAtLeast(0f)
        second = if (length > 0f) to.coerceAtMost((length - 1f).coerceAtLeast(0f)) else to
        aim = second
    }

    /** A held key asks for a new place many times a second: the player gets the last of them. */
    fun land() {
        aim?.let {
            settledAt = SystemClock.uptimeMillis() + SETTLE_MS
            player?.seek(it)
        }
        aim = null
    }

    fun release(view: View?) {
        player = null
        runCatching {
            (view as? YouTubePlayerView)?.release()
            (view as? SiteView)?.shut()
        }
    }

    private class Tube(private val tube: YouTubePlayer) : ReelPlayer {
        override fun load(key: String) = tube.loadVideo(key, 0f)
        override fun play() = tube.play()
        override fun pause() = tube.pause()
        override fun seek(to: Float) = tube.seekTo(to)
        override fun sound(share: Float) = tube.setVolume((share * LOUD).roundToInt())
        override fun pace(speed: Double) = tube.setPlaybackRate(rateOf(speed))
    }

    inner class Listener : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = Tube(youTubePlayer)
            isReady = true
            nearer(READY)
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
            nearer(LENGTH)
        }

        override fun onVideoLoadedFraction(youTubePlayer: YouTubePlayer, loadedFraction: Float) {
            if (loadedFraction > 0f) nearer(IN_HAND)
        }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
            Log.w("TrailerPlayer", "trailer error key=${keys[at]} error=$error")
            refused()
        }

        override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
            when (state) {
                PlayerConstants.PlayerState.ENDED -> ended()
                PlayerConstants.PlayerState.PLAYING -> {
                    started = true
                    playing = true
                    over = false
                }
                PlayerConstants.PlayerState.PAUSED -> playing = false
                PlayerConstants.PlayerState.UNSTARTED -> nearer(FOUND)
                else -> Unit
            }
        }
    }

    companion object {
        /** A clip that has not begun by then gives way to the next one. */
        const val START_MS = 15_000L

        /** A site that has not even answered by then is taken for closed. */
        const val ANSWER_MS = 8_000L
        const val LOUD = 100

        /** YouTube's own words and links are this far from the edges of its page. */
        private const val SPARE = 140
        private const val BEGUN = 0.06f
        private const val PAGE = 0.2f
        private const val READY = 0.4f
        private const val FOUND = 0.6f
        private const val LENGTH = 0.7f
        private const val IN_HAND = 0.9f
        private const val ALMOST = 0.96f
        private const val MORE = 0.15f
        private const val NO_NOTES = 3
        private const val SETTLE_MS = 700L

        /** So near the end, as a share of the whole and in seconds, it is the end. */
        private const val TAIL = 0.05f
        private const val LEAST_TAIL = 5f
        private const val MOST_TAIL = 30f
    }
}

/** YouTube's speed nearest to [speed]. */
internal fun rateOf(speed: Double): PlayerConstants.PlaybackRate = Rates.minBy { (_, of) -> abs(of - speed) }.first

@Suppress("MagicNumber")
private val Rates = listOf(
    PlayerConstants.PlaybackRate.RATE_0_25 to 0.25,
    PlayerConstants.PlaybackRate.RATE_0_5 to 0.5,
    PlayerConstants.PlaybackRate.RATE_0_75 to 0.75,
    PlayerConstants.PlaybackRate.RATE_1 to 1.0,
    PlayerConstants.PlaybackRate.RATE_1_25 to 1.25,
    PlayerConstants.PlaybackRate.RATE_1_5 to 1.5,
    PlayerConstants.PlaybackRate.RATE_1_75 to 1.75,
    PlayerConstants.PlaybackRate.RATE_2 to 2.0,
)
