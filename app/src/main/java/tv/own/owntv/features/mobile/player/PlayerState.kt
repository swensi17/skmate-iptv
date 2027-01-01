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
    data class Channel(val name: String, val next: Boolean) : PlayerHint
    data class Zoom(val mode: ZoomMode) : PlayerHint
}

internal enum class PlayerSheet { MORE, AUDIO, SUBTITLES, ZOOM, SPEED, QUALITY, SLEEP, EPISODES, SKIPS, TURN }

/** The buttons, sheets and hints over the picture, and what the touches on it do. */
@Stable
internal class PlayerState(
    private val playback: MobilePlayback,
    private val screen: ScreenControl,
    private val feel: (MobileHaptics) -> Unit,
    private val motion: PlayerMotion,
) : PlayerTouchTarget {
    var controls by mutableStateOf(true)
        private set
    var sheet by mutableStateOf<PlayerSheet?>(null)
    var channels by mutableStateOf(false)

    /** Nothing lies over the picture: a key may stand in its corner. */
    val canOffer: Boolean get() = !channels && sheet == null
    var hint by mutableStateOf<PlayerHint?>(null)
        private set

    /** Bumped by every touch, so the wait before the buttons hide starts over. */
    var touched by mutableIntStateOf(0)
        private set

    /** Bumped by every gesture that ended, so its hint goes a moment later. */
    var gestures by mutableIntStateOf(0)
        private set

    override var full by mutableStateOf(false)

    /** The window turns when it is asked to. */
    var canTurn by mutableStateOf(true)
    var engine: PlaybackEngine = playback.mpv

    /** The channel keeps an archive: it can be wound back. */
    var rewinds by mutableStateOf(false)
    override var canZap by mutableStateOf(false)

    override var onAir by mutableStateOf(false)

    /** How far down the player already was when a finger took it, in pixels. */
    private var startPull = 0f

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

    override fun told(gesture: PlayerGesture): PlayerAction = GesturePrefs.of(gesture)

    override fun tap(where: PlayerTap) {
        val action = told(where.once)
        if (action != PlayerAction.NOTHING && action != PlayerAction.CONTROLS) feel(MobileHaptics.PRESS)
        perform(action)
    }

    override fun doubleTap(where: PlayerTap) {
        feel(MobileHaptics.PRESS)
        perform(told(where.twice))
    }

    private fun perform(action: PlayerAction) {
        when (action) {
            PlayerAction.CONTROLS -> showControls(!controls)
            // Beside the picture the list is in sight already; a film has none.
            PlayerAction.CHANNELS -> if (canZap && full) channels = true else showControls(!controls)
            PlayerAction.PREVIOUS -> toNeighbour(-1)
            PlayerAction.NEXT -> toNeighbour(1)
            PlayerAction.PAUSE -> playback.togglePause(engine)
            PlayerAction.BACK -> step(-1)
            PlayerAction.FORWARD -> step(1)
            PlayerAction.GUIDE -> playback.models.live.previewChannel.value?.takeIf { canZap }?.let(playback::programmeOf)
            else -> Unit
        }
    }

    private fun toNeighbour(step: Int) {
        if (canZap) {
            nameOf(step)
            zap(step)
            gestures++
        } else if (step > 0) {
            engine.next()
        } else {
            engine.previous()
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
            PlayerDrag.MINIMISE -> {
                motion.grab()
                startPull = motion.pull
            }
            else -> startMs = engine.position.value
        }
    }

    override fun drag(drag: PlayerDrag, moved: Offset, width: Float, height: Float) {
        when (drag) {
            PlayerDrag.BRIGHTNESS -> {
                val level = PlayerGestures.level(startLevel, moved.y, height, ScreenPrefs.dragSpeed.factor)
                screen.brightness = level
                notch((level * LEVEL_NOTCHES).roundToInt())
                hint = PlayerHint.Level(OwnTVIcon.SUN, level)
            }
            PlayerDrag.VOLUME -> {
                val level = PlayerGestures.level(startLevel, moved.y, height, ScreenPrefs.dragSpeed.factor)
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
            PlayerDrag.CHANNEL -> toChannel(PlayerGestures.channelStep(moved.y, height))
            PlayerDrag.SIDEWAYS -> aside(PlayerGestures.swiped(moved.x, width))
            PlayerDrag.MINIMISE -> {
                motion.pull = (startPull + moved.y).coerceAtLeast(0f)
                notch(if (PlayerGestures.minimises(moved.y, height)) 1 else 0, MobileHaptics.PRESS)
            }
            PlayerDrag.EXPAND -> notch(if (PlayerGestures.expands(moved.y, height)) 1 else 0, MobileHaptics.PRESS)
        }
    }

    /** The channel letting go would switch to, by its name. */
    private fun toChannel(step: Int) {
        notch(step, MobileHaptics.PRESS)
        nameOf(step)
    }

    private fun nameOf(step: Int) {
        hint = if (step == 0) null else playback.models.live.channelBeside(step)?.let { PlayerHint.Channel(it.name, step > 0) }
    }

    /** Swiped to a side: what letting go does is felt, and a channel is named. */
    private fun aside(gesture: PlayerGesture?) {
        notch(gesture?.ordinal ?: 0, MobileHaptics.PRESS)
        nameOf(
            when (gesture?.let(::told)) {
                PlayerAction.PREVIOUS -> -1
                PlayerAction.NEXT -> 1
                else -> 0
            },
        )
    }

    private fun zap(step: Int) {
        if (step != 0) playback.models.live.zap(step)
    }

    override fun dragEnd(drag: PlayerDrag, moved: Offset, width: Float, height: Float) {
        when (drag) {
            PlayerDrag.SEEK -> {
                val delta = PlayerGestures.seekMs(moved.x, width, engine.duration.value)
                // The film went on while the finger moved: the wind lands where the hint said.
                val target = startMs + delta
                wind(if (engine.seekable) target - engine.position.value else delta)
            }
            PlayerDrag.CHANNEL -> zap(PlayerGestures.channelStep(moved.y, height))
            PlayerDrag.SIDEWAYS -> PlayerGestures.swiped(moved.x, width)?.let { perform(told(it)) }
            PlayerDrag.MINIMISE -> {
                if (PlayerGestures.minimises(moved.y, height)) putAway()
                // Put away it goes on from where the finger left it; held sideways it has nowhere to go and comes back.
                motion.release()
            }
            PlayerDrag.EXPAND -> if (PlayerGestures.expands(moved.y, height)) playback.expanded = true
            // Chosen by hand it stays for the next time.
            PlayerDrag.BRIGHTNESS -> if (ScreenPrefs.ownBrightness) ScreenPrefs.keepBrightness(screen.brightness)
            else -> Unit
        }
        gestures++
    }

    /** From the whole screen back to where it was opened, or out of the way. */
    fun putAway() {
        if (playback.expanded) playback.expanded = false else playback.minimise()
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
