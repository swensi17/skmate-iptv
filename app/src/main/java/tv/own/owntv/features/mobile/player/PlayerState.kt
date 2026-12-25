@file:Suppress("TooManyFunctions", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.roundToInt
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileHaptics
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
internal class PlayerState(
    private val playback: MobilePlayback,
    private val screen: ScreenControl,
    private val feel: (MobileHaptics) -> Unit,
) : PlayerTouchTarget {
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

    /** Where a moving finger was last felt, see [notch]. */
    private var felt: Int? = null

    /** A finger that moves a level or the time feels its steps, as on a wheel. */
    private fun notch(at: Int, touch: MobileHaptics = MobileHaptics.TICK) {
        if (felt != null && felt != at) feel(touch)
        felt = at
    }

    /** The time line under the finger, at [share] of its length. */
    fun aim(share: Float) {
        touch()
        notch((share * LINE_NOTCHES).roundToInt())
    }

    fun landed() {
        felt = null
    }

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
        feel(MobileHaptics.PRESS)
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
        felt = null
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
                notch((level * LEVEL_NOTCHES).roundToInt())
                hint = PlayerHint.Level(OwnTVIcon.SUN, level)
            }
            PlayerDrag.VOLUME -> {
                val level = PlayerGestures.level(startLevel, moved.y, height)
                screen.volume = level
                notch((level * LEVEL_NOTCHES).roundToInt())
                hint = PlayerHint.Level(if (level <= 0f) OwnTVIcon.VOLUME_MUTE else OwnTVIcon.VOLUME_HIGH, level)
            }
            PlayerDrag.SEEK -> if (engine.seekable || rewinds) {
                val delta = PlayerGestures.seekMs(moved.x, width, engine.duration.value)
                val target = if (engine.seekable) PlayerGestures.seekTarget(startMs, delta, engine.duration.value) else null
                hint = PlayerHint.Wind(delta, target)
                notch((delta / WIND_NOTCH_MS).toInt())
            }
            // Felt where letting go already does it.
            PlayerDrag.CHANNEL -> notch(PlayerGestures.channelStep(moved.y, height), MobileHaptics.PRESS)
            PlayerDrag.MINIMISE -> notch(if (PlayerGestures.minimises(moved.y, height)) 1 else 0, MobileHaptics.PRESS)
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
        feel(MobileHaptics.PRESS)
        val mode = if (fills) ZoomMode.FILL else ZoomMode.FIT
        engine.setZoomModeByUser(mode)
        hint = PlayerHint.Zoom(mode)
        gestures++
    }

    private companion object {
        const val MS = 1_000L
        const val LEVEL_NOTCHES = 10
        const val LINE_NOTCHES = 20
        const val WIND_NOTCH_MS = 10_000L
    }
}
