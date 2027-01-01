@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import android.content.pm.ActivityInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import tv.own.owntv.MainActivity
import tv.own.owntv.R
import tv.own.owntv.features.live.LiveRevivalEffect
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.Stand
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.PageCover
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.mobile.mobilePanelColor
import tv.own.owntv.player.LocalFilmSkips
import tv.own.owntv.player.rememberFilmSkips
import tv.own.owntv.ui.components.TimeshiftResumeDialog
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.videoOnWholeScreen

/**
 * The player over the app. One picture moves between the strip, the page and the whole screen, see [PlayerMotion];
 * what stands around it changes with the layout. [cover] is told while it hides the app.
 */
@Composable
internal fun MobilePlayerHost(playback: MobilePlayback, stands: PlayerStands, cover: PageCover) {
    val activity = MainActivity.from(LocalContext.current)
    val pip = activity?.inPip == true
    SideEffect { activity?.pipEligible = playback.shown }
    val screen = rememberScreenControl()
    val scope = rememberCoroutineScope()
    val motion = remember(scope) { PlayerMotion(scope) { playback.stripMotion } }
    if (!playback.shown) {
        SideEffect { motion.idle() }
        FullScreenEffect(full = false, ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, screen)
        return
    }
    DisposableEffect(cover, motion) {
        cover.lies { motion.isWhole }
        onDispose { cover.gone() }
    }
    PlayFaceEffect(playback)
    val feel = rememberTouch()
    val state = remember(playback, feel, motion) { PlayerState(playback, screen, feel, motion) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stage = playerStage(stands, playback.expanded, pip, WindowInsets.safeDrawing.asPaddingValues())
        SideEffect { motion.stand(stage) }
        val wide = maxWidth.value
        val high = maxHeight.value
        SideEffect { state.canTurn = canTurn(wide, high, Build.VERSION.SDK_INT) }
        val obeys = stands.now == Stand.OPEN && holdsTurn(wide, high, playback.expanded)
        // It lies on its side anyway: one Back is then enough to put the player away.
        val lies = wide > high && !playback.docks
        val isEnough = obeys && lies && ScreenPrefs.turn == ScreenTurn.SIDEWAYS
        LaunchedEffect(isEnough, playback.expanded) { if (isEnough) playback.expanded = false }
        Player(playback, state, motion, stage, pip, screen, obeys)
    }
}

@Suppress("CyclomaticComplexMethod")
@Composable
private fun BoxScope.Player(playback: MobilePlayback, state: PlayerState, motion: PlayerMotion, stage: PlayerStage, pip: Boolean, screen: ScreenControl, obeys: Boolean) {
    val layout = stage.layout
    val full = layout == PlayerLayout.FULL
    FeedState(playback, state, full)
    // Held here, so what was left already is still known when the player comes back from the strip.
    val skips = rememberFilmSkips(playback.engine(), playback.source, playback.models.movies, playback.models.series)
    val turn = !stage.mini && playback.turnsPhone()
    FullScreenEffect(full = full && !pip, orientationOf(ScreenPrefs.turn, turn, obeys), screen)
    if (full) videoOnWholeScreen()
    HeldSidewaysEffect(watch = turn && ScreenPrefs.turn == ScreenTurn.AUTO) { playback.expanded = false }
    // On its way to the strip the page it leaves is still seen, but no longer in the way of a finger.
    val leaves = layout.small && (motion.moving || motion.layout != layout)
    val around = !layout.small || leaves
    if (around) Backdrop(stage.big, takes = !leaves, Modifier.ground(motion))
    // Placed by hand and never mirrored: the slot's place is already the one on the glass.
    val view = stage.view
    val docked = layout == PlayerLayout.DOCK
    val waits = pip || docked || !state.controls || state.channels
    Box(Modifier.align(AbsoluteAlignment.TopLeft).at(view).movesWith(motion, view).cornersOver(motion, mobilePanelColor())) {
        PlayerPicture(playback, small = layout == PlayerLayout.MINI, waits, large = full && !pip, Modifier.fillMaxSize())
    }
    if (docked) OverDock(playback, Modifier.align(AbsoluteAlignment.TopLeft).at(view))
    if (pip) return
    if (around) Box(Modifier.fillMaxSize().goesUnder(motion, stage.page)) { Around(playback, stage.big, stage.page, WindowInsets.safeDrawing.asPaddingValues()) }
    if (!layout.small) CompositionLocalProvider(LocalFilmSkips provides skips) { Open(playback, state, layout, stage.page, motion) }
}

/** What an open player adds to its picture: the touches, the buttons and the windows. */
@Composable
private fun BoxScope.Open(playback: MobilePlayback, state: PlayerState, layout: PlayerLayout, page: Rect, motion: PlayerMotion) {
    val back = { leave(state) }
    BackHandler(onBack = back)
    // The touches stay where the picture was: on what moves, the finger would move along.
    Box(Modifier.align(AbsoluteAlignment.TopLeft).at(page).playerTouch { state }) {
        CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
            Box(Modifier.movesWith(motion, page, isOver = true)) { PlayerControls(playback, state, back) { toggleFull(playback, layout) } }
        }
    }
    ChannelsOver(playback, state, layout)
    PlayerSheets(playback, state)
    TimeshiftOffer(playback)
}

/** A place on the glass, in window pixels. */
@Composable
private fun Modifier.at(place: Rect): Modifier = with(LocalDensity.current) {
    absoluteOffset { IntOffset(place.left.roundToInt(), place.top.roundToInt()) }.size(place.width.toDp(), place.height.toDp())
}

/** Beside the list a touch opens the whole screen; what went wrong stands over it. The video takes every touch from what is under it. */
@Composable
private fun OverDock(playback: MobilePlayback, modifier: Modifier) {
    val label = stringResource(R.string.multiview_tile_fullscreen)
    Box(modifier.clickable(onClickLabel = label, role = Role.Button, onClick = felt(action = playback::whole))) {
        CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) { PlayerError(playback, Modifier.align(Alignment.Center)) }
    }
    TimeshiftOffer(playback)
}

/** Back closes what is open over the picture first, then the whole screen, then puts the player away. */
private fun leave(state: PlayerState) {
    if (state.channels) state.channels = false else state.putAway()
}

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

/** What fills the window around a picture that does not take all of it. */
@Composable
private fun Around(playback: MobilePlayback, layout: PlayerLayout, place: Rect, insets: PaddingValues) {
    val direction = LocalLayoutDirection.current
    val bottom = insets.calculateBottomPadding()
    val start = insets.calculateStartPadding(direction)
    val end = insets.calculateEndPadding(direction)
    with(LocalDensity.current) {
        when (layout) {
            PlayerLayout.PAGE -> PlayerDetails(playback, Modifier.padding(start = start, end = end, top = place.bottom.toDp(), bottom = bottom))
            PlayerLayout.SIDE -> PlayerDetails(playback, Modifier.padding(start = place.width.toDp() + start, end = end, top = place.top.toDp(), bottom = bottom))
            else -> Unit
        }
    }
}

/** A channel left while paused was kept on the device: go on from there, or join it live. */
@Composable
private fun TimeshiftOffer(playback: MobilePlayback) {
    val live = playback.models.live
    val at by live.timeshiftResumeAt.collectAsStateWithLifecycle()
    if (at != null) TimeshiftResumeDialog(onResume = live::resumeTimeshift, onGoLive = live::dismissTimeshiftResume)
}
