@file:Suppress("LongParameterList", "MaxLineLength")

package tv.own.owntv.ui.components

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.metadata.TrailerKeys
import tv.own.owntv.device.Device
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.ownTvTween
import tv.own.owntv.ui.theme.stageText

/**
 * A trailer inside the app, over everything: YouTube's own player as a bare picture, the app's controls over it.
 * They go a few seconds after the last key or touch and come back with the next one. Until the clip moves the
 * film's [still] is shown with a spinner. [videoKey] may hold several clips, the best first; when none plays,
 * a word about it and a button to close. The app never leaves for YouTube. With [film] it is no trailer but the
 * whole film.
 */
@Suppress("FunctionNaming")
@Composable
fun TrailerPlayerScreen(
    videoKey: String,
    title: String? = null,
    still: String? = null,
    film: ReelFilm? = null,
    onExit: () -> Unit,
) =
    // Video keeps its dark chrome in every theme.
    CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
        val context = LocalContext.current
        // Shown one over another without leaving the screen: each has a player of its own.
        val reel = remember(videoKey) { TrailerReel(clipsOf(videoKey), (film?.startMs ?: 0L) / MS) }
        val view = remember(reel) { reel.view(context) }
        DisposableEffect(reel) {
            onDispose {
                if (!reel.over) film?.keep(reel)
                reel.release(view)
            }
        }
        LaunchedEffect(reel.over) {
            if (!reel.over) return@LaunchedEffect
            film?.onPlace?.invoke((reel.length * MS).toLong(), (reel.length * MS).toLong())
            if (film != null) film.onOver() else onExit()
        }
        if (film != null) {
            LaunchedEffect(reel, reel.started) {
                while (reel.started) {
                    delay(KEEP_MS)
                    film.keep(reel)
                }
            }
        }
        LaunchedEffect(reel.aim) {
            if (reel.aim == null) return@LaunchedEffect
            delay(LAND_MS)
            reel.land()
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { reel.pause() }
        LifecycleEventEffect(Lifecycle.Event.ON_START) { reel.wake() }
        LaunchedEffect(reel, reel.at, reel.started) {
            if (!reel.started && !reel.failed) {
                delay(TrailerReel.START_MS)
                reel.next()
            }
        }
        if (view == null || reel.failed) trailerBlocked(film != null, onExit) else trailerWindow(reel, view, title, still, film != null, onExit)
    }

/** The address of a site's player is one clip; it may have commas of its own. */
private fun clipsOf(key: String): List<String> =
    if (SiteTalk.isSite(key)) listOf(key) else TrailerKeys.split(key).ifEmpty { listOf(key) }

/** A whole film in the trailer's player: where it begins, who keeps the place in it, and what comes when it is over. */
class ReelFilm(val startMs: Long, val onPlace: (atMs: Long, lengthMs: Long) -> Unit, val onOver: () -> Unit) {
    internal fun keep(reel: TrailerReel) {
        if (reel.started) onPlace((reel.second * MS).toLong(), (reel.length * MS).toLong())
    }
}

/**
 * Its own window, so that the menu and the clock never lie over the video. Whole and unclipped: the player shows video
 * straight from the decoder only while nothing makes it go through the app's own layer; a rounded corner or a veil
 * behind it had every frame copied, and frames were dropped all the time.
 */
@Suppress("CyclomaticComplexMethod")
@Composable
private fun trailerWindow(
    reel: TrailerReel,
    view: View,
    title: String?,
    still: String?,
    isFilm: Boolean,
    onExit: () -> Unit,
) = OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
    val play = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { play.requestFocus() } }
    BackHandler { onExit() }
    // Counts keys and touches: the controls show, and go again a while after the last one.
    var stamp by remember { mutableIntStateOf(0) }
    var isHudUp by remember { mutableStateOf(true) }
    LaunchedEffect(stamp, reel.playing, reel.started) {
        isHudUp = true
        if (reel.playing && reel.started) {
            // The first time, outlast YouTube's own start overlay: it is not ours to hide.
            delay(if (stamp == 0) FIRST_HIDE_MS else HIDE_MS)
            isHudUp = false
        }
    }
    val alpha by animateFloatAsState(if (isHudUp && !reel.isAd) 1f else 0f, ownTvTween(FADE_MS), label = "trailerHud")
    Box(
        Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown) stamp++
            reel.takes(e, isFilm)
        }.trapAllFocusExit().focusGroup(),
    ) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (!reel.started) trailerWait(still)
        val touch = { if (isHudUp && reel.started) isHudUp = false else stamp++; Unit }
        when {
            reel.isPlain -> trailerPlain(reel, play, onExit)
            !Device.mobile -> trailerHud(reel, title, isFilm, { alpha }, play) { stamp++ }
            // The advertisement of a site has buttons of its own.
            !reel.isAd -> {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = touch))
                // Gone, they take no touch.
                if (isHudUp || alpha > 0f) trailerTouchHud(reel, title, { alpha }, onTouch = { stamp++ }, onExit)
            }
        }
    }
}

/** A player with its own buttons: something to stand on for the keys, the touches go to the site. */
@Composable
private fun BoxScope.trailerPlain(reel: TrailerReel, play: FocusRequester, onExit: () -> Unit) {
    Box(Modifier.size(1.dp).focusRequester(play).clickable { reel.flip() })
    if (Device.mobile) trailerTouchClose(onExit)
}

/**
 * ◀ ▶ go ten seconds, the same way in every language, and through a film faster while they are held; the play button is
 * all there is to stand on, so ▲ ▼ end here.
 */
private fun TrailerReel.takes(e: KeyEvent, isFilm: Boolean): Boolean {
    val back = e.key == Key.DirectionLeft
    val on = e.key == Key.DirectionRight
    if (e.type == KeyEventType.KeyDown && (back || on)) {
        val far = if (isFilm && e.nativeKeyEvent.repeatCount > HELD) JUMP * FASTER else JUMP
        jump(if (back) -far else far)
    }
    return back || on || e.key == Key.DirectionUp || e.key == Key.DirectionDown
}

/** The film's still and a spinner while the clip loads. */
@Composable
private fun BoxScope.trailerWait(still: String?) {
    Box(Modifier.fillMaxSize().background(Color.Black))
    if (!still.isNullOrBlank()) {
        AsyncImage(still, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = DIM)))
    }
    OwnTVSpinner(Modifier.align(Alignment.Center), color = Color.White)
}

/** No clip plays: the owner may keep it to YouTube, or the device has no browser engine. */
@Composable
private fun trailerBlocked(isFilm: Boolean, onExit: () -> Unit) {
    val text = stringResource(if (isFilm) R.string.kino_blocked else R.string.player_trailer_blocked_title)
    if (Device.mobile) {
        MobileSheet(text, onExit) { close ->
            MobileButton(stringResource(R.string.content_close), { close {} }, Modifier.padding(SHEET_EDGE.dp))
        }
        return
    }
    val focus = remember { FocusRequester() }
    OwnTVPopup(onDismissRequest = onExit, stageLayout = true) {
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        BackHandler { onExit() }
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = DIM)).trapAllFocusExit().focusGroup(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.width(BLOCKED_WIDTH.mpx).stageGlass(BLOCKED_EDGE.mpx, overContent = true)
                    .padding(BLOCKED_EDGE.mpx),
            ) {
                Text(text, style = stageText(BLOCKED_TEXT, BOLD, TRACKING.mpxSp), color = StageColors.Text)
                StageButton(
                    stringResource(R.string.content_close), onClick = onExit,
                    modifier = Modifier.padding(top = BLOCKED_EDGE.mpx).focusRequester(focus),
                )
            }
        }
    }
}

private const val HIDE_MS = 4_000L
private const val FIRST_HIDE_MS = 8_000L
private const val FADE_MS = 320
private const val JUMP = 10f
private const val HELD = 8
private const val FASTER = 3
private const val MS = 1_000f
private const val KEEP_MS = 10_000L
private const val LAND_MS = 300L
private const val DIM = 0.45f
private const val SHEET_EDGE = 20
private const val BLOCKED_WIDTH = 720
private const val BLOCKED_EDGE = 32
private const val BLOCKED_TEXT = 30
private const val BOLD = 800
private const val TRACKING = -0.5f
