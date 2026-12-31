@file:Suppress("LongParameterList", "MaxLineLength")

package tv.own.owntv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.kino.SkipNames
import tv.own.owntv.core.metadata.TrailerKeys
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.device.Device
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.player.SiteControls
import tv.own.owntv.player.LocalFilmSkips
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.player.SiteHud
import tv.own.owntv.player.SiteSleepEffect
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.player.reelWatch
import tv.own.owntv.player.rememberFilmSkips
import tv.own.owntv.player.rememberSiteEngine
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.ui.theme.videoOnWholeScreen

/**
 * A trailer inside the app, over everything: the site's own player as a bare picture under the controls of the film
 * player. Until the clip moves the film's [face] fills with light. [videoKey] may hold several clips, the best first;
 * when none plays, a word about it and a button to close. The app never leaves for YouTube. With [film] it is no
 * trailer but the whole film; a trailer keeps no place. The clips on its [sides] follow it: the next one by itself.
 */
@Suppress("FunctionNaming")
@Composable
internal fun TrailerPlayerScreen(
    videoKey: String,
    face: FilmFace,
    film: ReelFilm? = null,
    sides: ReelSides? = null,
    onExit: () -> Unit,
) =
    // Video keeps its dark chrome in every theme.
    CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
        videoOnWholeScreen()
        val context = LocalContext.current
        // Shown one over another without leaving the screen: each has a player of its own.
        val way = rememberReelWay(videoKey, film)
        val reel = remember(way, way.turns) { TrailerReel(clipsOf(way.key), way.from) }
        val frame = remember(reel) {
            if (way.isShut) null else reel.view(context)?.let { SiteFrame(context, it, (reel.spare * context.resources.displayMetrics.density).roundToInt()) }
        }
        DisposableEffect(reel) {
            onDispose {
                if (!reel.over) film?.keep(reel)
                reel.release(frame?.player)
            }
        }
        LaunchedEffect(reel.over) {
            if (!reel.over) return@LaunchedEffect
            // With a next one its card is on the screen now, or the buttons that lead to it.
            if (film == null) onExit() else film.end(reel, isLast = sides?.next == null)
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
        reelPatience(reel, way)
        reelWatch(reel, film?.countedAs)
        val told = if (film == null) face.copy(line = stringResource(R.string.home_trending_trailer)) else face
        val hasFailed = way.isOver(reel)
        if (frame != null && !hasFailed) {
            trailerWindow(reel, frame, told, marksOf(way.key, film), sides, onExit)
        } else if (hasFailed) {
            trailerStopped(reel, way, videoKey, film, sides, onExit)
        }
    }

/** A clip that broke off is not passed over: the viewer was in the middle of it. */
@Composable
private fun trailerStopped(reel: TrailerReel, way: ReelWay, videoKey: String, film: ReelFilm?, sides: ReelSides?, onExit: () -> Unit) =
    if (!way.isShut && way.hasPlayed(reel)) {
        trailerBlocked(stringResource(blockedWords(film)), onExit, onRetry = { way.retry(reel) })
    } else {
        trailerFailed(film, sides.takeIf { film?.miss(videoKey) == true }, reel.isClosed || way.isShut, onExit)
    }

/** The name the ads of [key] are marked by; a trailer has nothing to leave out. */
private fun marksOf(key: String, film: ReelFilm?): String? = film?.let { SkipNames.ofClip(key) }

/** The address of a site's player is one clip; it may have commas of its own. */
private fun clipsOf(key: String): List<String> =
    if (SiteTalk.isSite(key)) listOf(key) else TrailerKeys.split(key).ifEmpty { listOf(key) }

/** A whole film in the trailer's player: where it begins, who keeps the place in it, and what comes when it is over. */
class ReelFilm(
    val startMs: Long,
    /** Of a channel: it is called a video, not a film. */
    val isClip: Boolean,
    val onPlace: (atMs: Long, lengthMs: Long) -> Unit,
    /** The clips that did not open one after another: shared by all that are played in a row. */
    internal val missed: MutableSet<String> = HashSet(),
    /** The same film at another site. */
    val spare: String? = null,
    /** By which key it is counted as watched; null: it is not. */
    val countedAs: String? = null,
    val onOver: () -> Unit,
) {
    /** [key] did not open; false: nor did those before it, so the site is shut off and the list does not go on. */
    internal fun miss(key: String): Boolean {
        missed.add(key)
        return missed.size < MISSES
    }

    internal fun end(reel: TrailerReel, isLast: Boolean) {
        missed.clear()
        val length = (reel.length * MS).toLong()
        onPlace(length, length)
        if (isLast) onOver()
    }

    internal fun keep(reel: TrailerReel) {
        if (!reel.started) return
        missed.clear()
        onPlace((reel.second * MS).toLong(), (reel.length * MS).toLong())
    }
}

/**
 * Its own window, so that the menu and the clock never lie over the video. The film player's controls come with the
 * first picture; the advertisement of a site and a player with its own buttons are left alone.
 * [marks]: the name its ads are marked by ([SkipNames]).
 */
@Composable
private fun trailerWindow(
    reel: TrailerReel,
    frame: SiteFrame,
    face: FilmFace,
    marks: String?,
    sides: ReelSides?,
    onExit: () -> Unit,
) =
    OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
        BackHandler { onExit() }
        SiteSleepEffect(onExit)
        val engine = rememberSiteEngine(reel, MediaMeta(title = face.name, subtitle = face.line))
        LaunchedEffect(engine, sides) { engine.put(sides) }
        val skips = rememberFilmSkips(engine, remember(marks) { flowOf(marks) })
        val zoom by engine.zoomMode.collectAsStateWithLifecycle()
        Box(Modifier.fillMaxSize().background(Color.Black).trapAllFocusExit().focusGroup()) {
            key(frame) {
                AndroidView(factory = { frame }, modifier = Modifier.fillMaxSize(), update = { it.zoom = if (reel.isAd) ZoomMode.FIT else zoom })
            }
            FilmWait(face, reel.come, isOver = reel.started)
            val isOurs = reel.started && !reel.isAd && !reel.isPlain
            CompositionLocalProvider(LocalFilmSkips provides skips) {
                val next = sides?.follows?.takeIf { reel.over }
                when {
                    next != null -> upNext(next, hasFailed = false, onExit)
                    !isOurs -> trailerStand(reel, onExit)
                    // At the end the buttons come up anew.
                    else -> key(reel.over) { if (Device.mobile) SiteControls(engine, onExit) else SiteHud(engine, onExit) }
                }
            }
        }
    }

/** Without the controls: something to stand on for the keys, the touches go to the site. */
@Composable
private fun BoxScope.trailerStand(reel: TrailerReel, onExit: () -> Unit) {
    val stand = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { stand.requestFocus() } }
    Box(Modifier.size(1.dp).focusRequester(stand).clickable { if (reel.isPlain) reel.flip() })
    if (Device.mobile) trailerTouchClose(onExit)
}

/** Over a picture with no buttons of ours: only the way out. */
@Composable
private fun BoxScope.trailerTouchClose(onExit: () -> Unit) = Box(
    Modifier.align(Alignment.TopEnd)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(8.dp),
) { MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), onExit, filled = true) }

/** Its owner shows a clip on YouTube alone: the list goes on past it, as it does at an end. */
@Composable
private fun trailerFailed(film: ReelFilm?, sides: ReelSides?, isClosed: Boolean, onExit: () -> Unit) {
    val connectivity = koinInject<ConnectivityObserver>()
    val isOnline = remember(connectivity) { connectivity.isOnlineNow() }
    val next = sides?.follows?.takeIf { isOnline && !isClosed }
    if (next != null) {
        OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
            BackHandler { onExit() }
            SiteSleepEffect(onExit)
            Box(Modifier.fillMaxSize().background(Color.Black).trapAllFocusExit().focusGroup()) {
                upNext(next, hasFailed = true, onExit)
            }
        }
        return
    }
    val words = when {
        isClosed && connectivity.hasNetworkNow() -> R.string.kino_closed
        else -> blockedWords(film)
    }
    trailerBlocked(stringResource(words), onExit)
}

private fun blockedWords(film: ReelFilm?): Int = when {
    film == null -> R.string.player_trailer_blocked_title
    film.isClip -> R.string.kino_clip_blocked
    else -> R.string.kino_blocked
}

/** No clip plays: the owner may keep it to YouTube, or the device has no browser engine. [onRetry]: it did play. */
@Composable
private fun trailerBlocked(text: String, onExit: () -> Unit, onRetry: (() -> Unit)? = null) {
    if (Device.mobile) {
        MobileSheet(text, onExit) { close ->
            onRetry?.let {
                MobileButton(stringResource(R.string.common_retry), it, Modifier.padding(start = SHEET_EDGE.dp, top = SHEET_EDGE.dp, end = SHEET_EDGE.dp))
            }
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
                Row(Modifier.padding(top = BLOCKED_EDGE.mpx), horizontalArrangement = Arrangement.spacedBy(BLOCKED_GAP.mpx)) {
                    onRetry?.let { StageButton(stringResource(R.string.common_retry), onClick = it, modifier = Modifier.focusRequester(focus)) }
                    StageButton(
                        stringResource(R.string.content_close), onClick = onExit,
                        modifier = if (onRetry == null) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

private const val MS = 1_000f
private const val MISSES = 3
private const val KEEP_MS = 10_000L
private const val LAND_MS = 300L
private const val DIM = 0.45f
private const val SHEET_EDGE = 20
private const val BLOCKED_WIDTH = 720
private const val BLOCKED_EDGE = 32
private const val BLOCKED_GAP = 16
private const val BLOCKED_TEXT = 30
private const val BOLD = 800
private const val TRACKING = -0.5f
