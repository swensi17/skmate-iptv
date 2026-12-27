@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import tv.own.owntv.MainActivity
import tv.own.owntv.device.Device
import tv.own.owntv.device.DeviceKind
import tv.own.owntv.features.live.LiveRevivalEffect
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.Stand
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.mobile.kit.swallowTouches
import tv.own.owntv.ui.components.TimeshiftResumeDialog
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StagePalette

private const val WIDE_SHARE = 0.62f
private const val FILM_WIDTH = 16f
private const val FILM_HEIGHT = 9f

/** Where the picture stands, in the window's own coordinates. */
private data class Place(val x: Dp, val y: Dp, val width: Dp, val height: Dp)

/**
 * The player over the app. One picture moves between the strip, the page and the whole screen; what stands
 * around it changes with the layout. [miniSlot] is where the strip or the dock keeps the place for it, in window pixels.
 */
@Composable
internal fun MobilePlayerHost(playback: MobilePlayback, stand: Stand, miniSlot: Rect?) {
    val activity = MainActivity.from(LocalContext.current)
    val pip = activity?.inPip == true
    SideEffect { activity?.pipEligible = playback.shown }
    val screen = rememberScreenControl()
    if (!playback.shown) {
        FullScreenEffect(full = false, turn = false, screen)
        return
    }
    val feel = rememberTouch()
    val state = remember(playback, feel) { PlayerState(playback, screen, feel) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mini = stand != Stand.OPEN
        val docked = stand == Stand.DOCK && !pip
        val layout = if (docked) PlayerLayout.DOCK else playerLayout(maxWidth.value, maxHeight.value, mini, playback.expanded, pip)
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val place = placeOf(layout, maxWidth, maxHeight, insets, miniSlot)
        FeedState(playback, state, layout == PlayerLayout.FULL)
        val turn = !mini && playback.turnsPhone()
        FullScreenEffect(full = layout == PlayerLayout.FULL && !pip, turn = turn, screen)
        HeldSidewaysEffect(watch = turn) { playback.expanded = false }
        PullEffect(state, layout)
        val pulled = Modifier.fadesWithPull(state, layout)
        if (!layout.small) Backdrop(layout, pulled)
        // Placed by hand and never mirrored: the slot's place is already the one on the glass.
        Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(place.x, place.y).absoluteOffset { IntOffset(0, state.pull.roundToInt()) }.size(place.width, place.height)) {
            PlayerPicture(playback, compact = layout == PlayerLayout.MINI, large = layout == PlayerLayout.FULL && !pip, Modifier.fillMaxSize())
        }
        if (docked) OverDock(playback, Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(place.x, place.y).size(place.width, place.height))
        if (pip || layout.small) return@BoxWithConstraints
        val back = { leave(state) }
        BackHandler(onBack = back)
        Box(Modifier.fillMaxSize().then(pulled).graphicsLayer { translationY = state.pull }) { Around(playback, layout, place, insets) }
        // The touches stay where the picture was: on what moves, the finger would move along.
        Box(
            Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(place.x, place.y).size(place.width, place.height).playerTouch { state },
        ) {
            CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
                Box(Modifier.graphicsLayer { translationY = state.pull }) { PlayerControls(playback, state, back) { toggleFull(playback, layout) } }
            }
        }
        ChannelsOver(playback, state, layout)
        PlayerSheets(playback, state)
        TimeshiftOffer(playback)
    }
}

/** The whole screen lies sideways on a phone; a tablet stays as it is held. */
private fun MobilePlayback.turnsPhone(): Boolean = expanded && !docks && Device.kind == DeviceKind.PHONE

/** What the picture stands on: the app under it is neither seen nor touched. */
@Composable
private fun Backdrop(layout: PlayerLayout, modifier: Modifier) {
    val fill = if (layout == PlayerLayout.FULL) Color.Black else LocalStagePalette.current.page
    Box(Modifier.fillMaxSize().then(modifier).background(fill).swallowTouches())
}

/** The channels over the whole screen. */
@Composable
private fun ChannelsOver(playback: MobilePlayback, state: PlayerState, layout: PlayerLayout) {
    if (layout != PlayerLayout.FULL || !state.channels || !playback.live) return
    CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
        PlayerChannelPanel(playback, playback::programmeOf) { state.channels = false }
    }
}

/** Beside the list the picture has no buttons of its own, only what went wrong with it. */
@Composable
private fun OverDock(playback: MobilePlayback, modifier: Modifier) {
    Box(modifier) {
        CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) { PlayerError(playback, Modifier.align(Alignment.Center)) }
    }
    TimeshiftOffer(playback)
}

/** Back closes what is open over the picture first, then the whole screen, then puts the player away. */
private fun leave(state: PlayerState) {
    if (state.channels) state.channels = false else state.putAway()
}

/** Let go too early, the player goes back up. */
@Composable
private fun PullEffect(state: PlayerState, layout: PlayerLayout) {
    LaunchedEffect(layout) { state.dropped() }
    LaunchedEffect(state.pulling) {
        if (!state.pulling && state.pull > 0f) animate(state.pull, 0f, animationSpec = tween(MotionPrefs.dur(BACK_MS))) { v, _ -> state.pull = v }
    }
}

/** Pulled down, the page around the picture goes with it and lets the section under it through. */
private fun Modifier.fadesWithPull(state: PlayerState, layout: PlayerLayout): Modifier =
    if (layout != PlayerLayout.PAGE && layout != PlayerLayout.SIDE) this
    else graphicsLayer { alpha = 1f - (state.pull / (size.height * FADE_HEIGHT)).coerceIn(0f, 1f) }

private const val BACK_MS = 220
private const val FADE_HEIGHT = 0.6f

private fun toggleFull(playback: MobilePlayback, layout: PlayerLayout) {
    when {
        layout != PlayerLayout.FULL -> playback.expanded = true
        playback.expanded -> playback.expanded = false
        else -> playback.minimise()
    }
}

@Composable
private fun FeedState(playback: MobilePlayback, state: PlayerState, full: Boolean) {
    val engine = playback.engine()
    val rewinds by playback.models.live.canRewindLive.collectAsStateWithLifecycle()
    val archive by playback.models.live.catchupActive.collectAsStateWithLifecycle()
    SideEffect {
        state.engine = engine
        state.full = full
        state.rewinds = playback.live && !archive && rewinds
        state.canZap = playback.live
        state.onAir = playback.live && !archive
    }
    // The list over the picture belongs to the whole screen: elsewhere it already stands beside it.
    LaunchedEffect(full) { if (!full) state.channels = false }
    LiveRevivalEffect(playback.models.live, enabled = playback.live && !archive)
}

@Composable
private fun placeOf(
    layout: PlayerLayout,
    width: Dp,
    height: Dp,
    insets: PaddingValues,
    miniSlot: Rect?,
): Place {
    val top = insets.calculateTopPadding()
    val left = insets.calculateLeftPadding(LayoutDirection.Ltr)
    val right = insets.calculateRightPadding(LayoutDirection.Ltr)
    return when (layout) {
        PlayerLayout.FULL -> Place(0.dp, 0.dp, width, height)
        PlayerLayout.PAGE -> {
            // On a tall tablet a full-width picture would leave no room for the list.
            val w = width - left - right
            val h = minOf(w * (FILM_HEIGHT / FILM_WIDTH), height * HALF)
            Place(left, top, w, h)
        }
        PlayerLayout.SIDE -> {
            val w = (width - left - right) * WIDE_SHARE
            val x = if (LocalLayoutDirection.current == LayoutDirection.Rtl) width - right - w else left
            Place(x, top, w, w * (FILM_HEIGHT / FILM_WIDTH))
        }
        PlayerLayout.MINI, PlayerLayout.DOCK -> with(LocalDensity.current) {
            miniSlot?.let { Place(it.left.toDp(), it.top.toDp(), it.width.toDp(), it.height.toDp()) } ?: Place(0.dp, height, 1.dp, 1.dp)
        }
    }
}

private const val HALF = 0.5f

/** What fills the window around a picture that does not take all of it. */
@Composable
private fun Around(playback: MobilePlayback, layout: PlayerLayout, place: Place, insets: PaddingValues) {
    val direction = LocalLayoutDirection.current
    val bottom = insets.calculateBottomPadding()
    when (layout) {
        PlayerLayout.PAGE -> PlayerDetails(
            playback,
            Modifier.padding(
                start = insets.calculateStartPadding(direction), end = insets.calculateEndPadding(direction),
                top = place.y + place.height, bottom = bottom,
            ),
        )
        PlayerLayout.SIDE -> PlayerDetails(
            playback,
            Modifier.padding(
                start = place.width + insets.calculateStartPadding(direction), end = insets.calculateEndPadding(direction),
                top = place.y, bottom = bottom,
            ),
        )
        else -> Unit
    }
}

/** A channel left while paused was kept on the device: go on from there, or join it live. */
@Composable
private fun TimeshiftOffer(playback: MobilePlayback) {
    val live = playback.models.live
    val at by live.timeshiftResumeAt.collectAsStateWithLifecycle()
    if (at != null) TimeshiftResumeDialog(onResume = live::resumeTimeshift, onGoLive = live::dismissTimeshiftResume)
}
