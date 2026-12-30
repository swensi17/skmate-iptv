@file:Suppress("FunctionNaming")

package tv.own.owntv.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import kotlin.math.abs
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Presses in a row to one side: [byMs] is how far they went, back is below zero, [toMs] the place they came to. */
internal class WindRun(val byMs: Long, val toMs: Long)

/** One more press of [stepMs]: the same side counts on, the other one begins its own count. */
internal fun windOn(run: WindRun?, stepMs: Long, atMs: Long, lengthMs: Long): WindRun {
    val to = ((run?.toMs ?: atMs) + stepMs).coerceIn(0L, (lengthMs - LAST_MS).coerceAtLeast(0L))
    val before = run?.byMs?.takeIf { (it > 0) == (stepMs > 0) } ?: 0L
    return WindRun(before + stepMs, to)
}

/**
 * Whether [key] stops a film that [runs] or starts one that stands; null: it is no such key. OK does so over a clear
 * picture only, with the controls up it presses the button it is on.
 */
internal fun flipsBy(key: Key, runs: Boolean, isUp: Boolean): Boolean? = when (key) {
    Key.Spacebar, Key.MediaPlayPause -> true
    Key.MediaPlay -> !runs
    Key.MediaPause -> runs
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true.takeIf { !isUp }
    else -> null
}

/** Winding a film while its controls are hidden: the picture stays clear, only a mark says how far. */
@Stable
internal class FilmWind(private val player: PlaybackEngine, private val skips: FilmSkips?) {
    /** The last run; it is still drawn while its mark fades. */
    var run by mutableStateOf<WindRun?>(null)
        private set
    var isOn by mutableStateOf(false)
        private set
    var presses by mutableIntStateOf(0)
        private set

    /** Whether the key winds; then it has done so. Left is always back, as on the timeline. */
    fun takes(e: KeyEvent): Boolean = winds(e.key)

    /** The key that has stopped or started the film: till it is let go it presses nothing that comes under it. */
    private var held: Key? = null

    /** The pause at the first press, no second one on the button that comes up with it. */
    fun flips(e: KeyEvent, isUp: Boolean): Boolean {
        val flips = flipsBy(e.key, player.isPlaying.value || player.buffering.value, isUp) ?: return false
        if (e.nativeKeyEvent.repeatCount == 0) {
            held = e.key
            if (flips) player.togglePlayPause()
        }
        return true
    }

    /** The key belongs to the buttons that skip a part, or it is the one still held since it stopped the film. */
    fun holds(e: KeyEvent): Boolean {
        val isAnew = e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0
        val isTaken = skips?.keys?.takes(e.key, isDown = e.type == KeyEventType.KeyDown, isAnew = isAnew) == true
        val isHeld = held == e.key
        if (isHeld && (isAnew || e.type == KeyEventType.KeyUp)) held = null
        return isTaken || (isHeld && !isAnew)
    }

    private fun winds(key: Key): Boolean {
        val step = player.seekStepMs.value
        val by = when (key) {
            Key.DirectionLeft, Key.MediaRewind -> -step
            Key.DirectionRight, Key.MediaFastForward -> step
            else -> return false
        }
        run = windOn(run.takeIf { isOn }, by, player.position.value, player.duration.value)
        isOn = true
        presses++
        player.seekBy(by)
        return true
    }

    suspend fun rest() {
        delay(STAYS_MS)
        isOn = false
    }
}

@Composable
internal fun rememberFilmWind(player: PlaybackEngine): FilmWind {
    val skips = LocalFilmSkips.current
    val wind = remember(player, skips) { FilmWind(player, skips) }
    LaunchedEffect(wind.presses) { if (wind.isOn) wind.rest() }
    return wind
}

/** The keys wind a film or a clip of a known length; a channel's archive has its own way. */
internal fun windsFilm(hasArchive: Boolean, isLive: Boolean, duration: Long): Boolean =
    !hasArchive && !isLive && duration > 0L

/** Over the picture with the controls up or not: how far it was wound and the buttons that skip a part. */
@Composable
internal fun BoxScope.FilmOver(wind: FilmWind, isUp: Boolean, isFine: Boolean, isAlone: Boolean, play: FocusRequester) {
    FilmWound(wind, isHidden = !isUp && isFine)
    SkipButtons(isUp, canShow = isFine && isAlone, play)
}

/** A dark plate at the side the film goes to: the arrows, the seconds of this run and the new place. */
@Composable
private fun FilmWound(wind: FilmWind, isHidden: Boolean) {
    AnimatedVisibility(
        wind.isOn && isHidden, Modifier.fillMaxSize(),
        enter = fadeIn(tween(MotionPrefs.dur(IN_MS))), exit = fadeOut(tween(MotionPrefs.dur(OUT_MS))),
    ) {
        val run = wind.run ?: return@AnimatedVisibility
        val isBack = run.byMs < 0
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val edge = maxWidth * EDGE
            Box(
                Modifier.align(if (isBack) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
                    .absolutePadding(left = edge, right = edge).size(PLATE.mpx)
                    .background(Color.Black.copy(alpha = DARK), RoundedCornerShape(StageRadii.Plate)),
                Alignment.Center,
            ) { WoundWords(run, isBack) }
        }
    }
}

@Composable
private fun WoundWords(run: WindRun, isBack: Boolean) =
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.mpx)) {
        OwnTVIcon(if (isBack) OwnTVIcon.REWIND else OwnTVIcon.FORWARD, Color.White, Modifier.size(ICON.mpx))
        Text(
            stringResource(R.string.settings_live_buffer_seconds, (abs(run.byMs) / MS).toInt()),
            style = stageText(COUNT, BOLD), color = Color.White,
        )
        Text(formatTimestamp(run.toMs), style = stageText(PLACE, MEDIUM), color = Color.White)
    }

private const val MS = 1_000L
private const val LAST_MS = 1_000L
private const val STAYS_MS = 900L
private const val IN_MS = 120
private const val OUT_MS = 200
private const val EDGE = 0.14f
private const val DARK = 0.55f
private const val PLATE = 184
private const val ICON = 44
private const val COUNT = 26
private const val PLACE = 20
private const val BOLD = 700
private const val MEDIUM = 500
