@file:Suppress("TooManyFunctions", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.ui.components.OwnTVIcon

/** What a gesture shows in the middle of the picture while it lasts. */
internal sealed interface PlayerHint {
    data class Level(val icon: OwnTVIcon, val share: Float) : PlayerHint
    data class Wind(val deltaMs: Long, val targetMs: Long?) : PlayerHint
    data class Zoom(val mode: ZoomMode) : PlayerHint
}

internal enum class PlayerSheet { MORE, AUDIO, SUBTITLES, ZOOM, SPEED, QUALITY, SLEEP }

/** The buttons, sheets and hints over the picture, and what the touches on it do. */
@Stable
internal class PlayerState(private val playback: MobilePlayback, private val screen: ScreenControl) : PlayerTouchTarget {
    var controls by mutableStateOf(true)
        private set
    var sheet by mutableStateOf<PlayerSheet?>(null)
    var channels by mutableStateOf(false)
    var hint by mutableStateOf<PlayerHint?>(null)
        private set

    /** Bumped by every touch, so the wait before the buttons hide starts over. */
    var touched by mutableIntStateOf(0)
        private set

    /** Bumped by every gesture that ended, so its hint goes a moment later. */
    var gestures by mutableIntStateOf(0)
        private set

    override var full by mutableStateOf(false)
    var engine: PlaybackEngine = playback.mpv

    /** The channel keeps an archive: it can be wound back. */
    var rewinds by mutableStateOf(false)
    override var canZap by mutableStateOf(false)

    private var startLevel = 0f
    private var startMs by mutableLongStateOf(0L)

    fun touch() {
        touched++
    }

    fun showControls(show: Boolean) {
        controls = show
        touch()
    }

    fun clearHint() {
        hint = null
    }

    override fun tap() = showControls(!controls)

    override fun doubleTap(where: PlayerTap) {
        when (where) {
            PlayerTap.PLAY_PAUSE -> engine.togglePlayPause()
            PlayerTap.BACK -> step(-1)
            PlayerTap.FORWARD -> step(1)
        }
    }

    /** One step back or forward: through the film, or through the channel's archive. */
    fun step(direction: Int) {
        val ms = engine.seekStepMs.value * direction
        if (!wind(ms)) return
        hint = PlayerHint.Wind(ms, null)
        gestures++
    }

    private fun wind(deltaMs: Long): Boolean {
        when {
            engine.seekable -> engine.seekBy(deltaMs)
            rewinds -> playback.models.live.scrubLive((-deltaMs / MS).toInt())
            else -> return false
        }
        return true
    }

    override fun dragStart(drag: PlayerDrag) {
        when (drag) {
            PlayerDrag.BRIGHTNESS -> startLevel = screen.brightness
            PlayerDrag.VOLUME -> startLevel = screen.volume
            else -> startMs = engine.position.value
        }
    }

    override fun drag(drag: PlayerDrag, moved: Offset, width: Float, height: Float) {
        when (drag) {
            PlayerDrag.BRIGHTNESS -> {
                val level = PlayerGestures.level(startLevel, moved.y, height)
                screen.brightness = level
                hint = PlayerHint.Level(OwnTVIcon.SUN, level)
            }
            PlayerDrag.VOLUME -> {
                val level = PlayerGestures.level(startLevel, moved.y, height)
                screen.volume = level
                hint = PlayerHint.Level(if (level <= 0f) OwnTVIcon.VOLUME_MUTE else OwnTVIcon.VOLUME_HIGH, level)
            }
            PlayerDrag.SEEK -> if (engine.seekable || rewinds) {
                val delta = PlayerGestures.seekMs(moved.x, width, engine.duration.value)
                val target = if (engine.seekable) PlayerGestures.seekTarget(startMs, delta, engine.duration.value) else null
                hint = PlayerHint.Wind(delta, target)
            }
            PlayerDrag.CHANNEL, PlayerDrag.MINIMISE -> Unit
        }
    }

    override fun dragEnd(drag: PlayerDrag, moved: Offset, width: Float, height: Float) {
        when (drag) {
            PlayerDrag.SEEK -> {
                val delta = PlayerGestures.seekMs(moved.x, width, engine.duration.value)
                // The film went on while the finger moved: the wind lands where the hint said.
                val target = startMs + delta
                wind(if (engine.seekable) target - engine.position.value else delta)
            }
            PlayerDrag.CHANNEL -> {
                val step = PlayerGestures.channelStep(moved.y, height)
                if (step != 0) playback.models.live.zap(step)
            }
            PlayerDrag.MINIMISE -> if (PlayerGestures.minimises(moved.y, height)) playback.minimise()
            else -> Unit
        }
        gestures++
    }

    override fun pinch(fills: Boolean) {
        val mode = if (fills) ZoomMode.FILL else ZoomMode.FIT
        engine.setZoomModeByUser(mode)
        hint = PlayerHint.Zoom(mode)
        gestures++
    }

    private companion object {
        const val MS = 1_000L
    }
}
