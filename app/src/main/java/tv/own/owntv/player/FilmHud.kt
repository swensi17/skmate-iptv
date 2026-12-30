package tv.own.owntv.player

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.player.ControlCluster
import tv.own.owntv.core.player.PlayerControl
import tv.own.owntv.core.uispec.UiSpecStore
import tv.own.owntv.features.shell.components.TRANSPORT_KEY
import tv.own.owntv.features.shell.components.Timeline
import tv.own.owntv.features.shell.components.TransportInk
import tv.own.owntv.features.shell.components.TransportPlate
import tv.own.owntv.features.shell.components.clockOf
import tv.own.owntv.features.shell.components.clockStyle
import tv.own.owntv.features.shell.components.transportKey
import tv.own.owntv.features.title.nameWithoutYear
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.endlessMarquee
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.gradientWash
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Where the remote lands in a film's controls: on pause, or on the timeline when ◀ ▶ brought them up. */
internal class FilmFocus(val play: FocusRequester, val bar: FocusRequester)

/** What of the film is on screen: [position] is read where it is drawn, so the rest does not redraw every second. */
internal class FilmPlace(
    val position: () -> Long,
    val duration: Long,
    val canSeek: Boolean,
    val watchingMs: () -> Long?,
)

/**
 * A film's, an episode's or a recording's controls, in the channels' look: the name and the line under it, the
 * timeline, the transport keys, the tiles. All of it is in reach at once: the arrows walk it, ◀ ▶ on the timeline
 * wind.
 */
@Composable
internal fun filmHud(
    player: PlaybackEngine,
    place: FilmPlace,
    focus: FilmFocus,
    facts: StreamFacts?,
    tools: Map<PlayerControl, TvBoxAction?>,
) {
    val glass = LocalTvBoxGlass.current
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(SHADE_H.dp).gradientWash(
                vertical = true,
                0f to Color.Transparent,
                SHADE_MID to TvBoxShade.copy(alpha = if (glass) SHADE_GLASS else SHADE_SOFT),
                1f to if (glass) TvBoxShade.copy(alpha = SHADE_GLASS_LOW) else TvBoxShade,
            ),
        )
        var infoHeight by remember { mutableIntStateOf(0) }
        val skips = LocalFilmSkips.current
        tvBoxInfoClock { infoHeight }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().onSizeChanged {
                infoHeight = it.height
                skips?.keys?.panel = it.height
            }
                .padding(start = SIDE.dp, end = SIDE.dp, bottom = BOTTOM.dp),
            verticalArrangement = Arrangement.spacedBy(STEP.dp),
        ) {
            val card = if (glass) Modifier.tvBoxGlass().padding(horizontal = 30.dp, vertical = 24.dp) else Modifier
            Column(Modifier.fillMaxWidth().then(card), verticalArrangement = Arrangement.spacedBy(18.mpx)) {
                filmText(player, place, facts)
                // Media time runs left to right in every language.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    if (place.duration > 0) filmTimeline(player, place, focus.bar)
                    filmKeys(player, place, focus)
                }
            }
            // Up from any tile is the pause key: the timeline above spans the screen and would win by itself.
            filmTiles(tools, Modifier.focusProperties { up = focus.play })
        }
    }
}

/** The name with the stream's tags at its right, and under it the season, the length and a recording's own time. */
@Composable
private fun filmText(player: PlaybackEngine, place: FilmPlace, facts: StreamFacts?) {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val year = meta.year?.takeIf { it.isNotBlank() }
    val title = meta.shownTitle().orEmpty().let { if (year == null) it else nameWithoutYear(it) }
    val watching = place.watchingMs()
    val time = rememberSystemTimeFormatter()
    val under = listOfNotNull(
        year,
        meta.localizedSubtitle()?.takeIf { it.isNotBlank() },
        meta.shownSeason(),
        (place.duration / MINUTE_MS).toInt().takeIf { it > 0 }
            ?.let { stringResource(R.string.player_duration_minutes, it) },
        watching?.let(time),
    ).joinToString(stringResource(R.string.content_metadata_separator))
    val scale = LocalTvBoxInfoText.current
    Column(verticalArrangement = Arrangement.spacedBy(8.mpx)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, style = stageText(TITLE * scale, BOLD), color = Color.White,
                maxLines = 1, overflow = marqueeOverflow(true), modifier = Modifier.weight(1f).endlessMarquee(),
            )
            facts?.let { Box(Modifier.widthIn(max = FACTS_W.mpx)) { tvBoxStreamFacts(it) } }
        }
        if (under.isNotEmpty()) {
            Text(
                under, style = stageText(UNDER * scale, MEDIUM), color = Color.White.copy(alpha = SOFT),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The channels' line over the whole film; a press of ◀ ▶ winds by the seek step, a pointer goes to its point. */
@Composable
private fun filmTimeline(player: PlaybackEngine, place: FilmPlace, focus: FocusRequester) {
    val step by player.seekStepMs.collectAsStateWithLifecycle()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val at = place.position()
    Box(
        Modifier.fillMaxWidth().focusRequester(focus)
            .onKeyEvent { e ->
                val by = when (e.key) {
                    Key.DirectionLeft -> -step
                    Key.DirectionRight -> step
                    else -> null
                }
                if (by != null && e.type == KeyEventType.KeyDown) player.seekBy(by)
                by != null
            }
            .focusable(interactionSource = interaction)
            .pointerSeek { f -> player.seekBy((f * place.duration).toLong() - at) },
    ) {
        Timeline(progress = filmProgress(at, place.duration), behind = false, seeking = focused)
    }
}

/** The time reached and the whole length, left of the keys; OK there goes to the timeline, where the arrows wind. */
@Composable
private fun filmTime(place: FilmPlace, bar: FocusRequester, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) TransportInk else Color.White
    val toBar = { runCatching { bar.requestFocus() }; Unit }
    val at = clockOf(place.position().coerceIn(0L, place.duration))
    val both = stringResource(R.string.player_trailer_progress, at, clockOf(place.duration))
    val text = buildAnnotatedString {
        append(at)
        withStyle(SpanStyle(color = ink.copy(alpha = LENGTH_SOFT), fontWeight = FontWeight.Medium)) {
            append(both.removePrefix(at))
        }
    }
    Box(
        modifier.height(TRANSPORT_KEY.mpx)
            .onKeyEvent { e ->
                val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (isOk && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) toBar()
                // The left end of the row is a wall.
                isOk || e.key == Key.DirectionLeft
            }
            .focusable(interactionSource = interaction)
            .pointerPress(toBar)
            .background(if (focused) Color.White else TransportPlate, RoundedCornerShape(StageRadii.Tool))
            .chosenFocusRing(focused, StageRadii.Tool)
            .padding(horizontal = TIME_SIDE.mpx),
        Alignment.Center,
    ) {
        Text(
            text, style = clockStyle(TIME, TIME_WEIGHT), color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How much of the film is behind, 0..1; 0 while its length is unknown. */
internal fun filmProgress(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

/**
 * Under the line: the time at the left; in the middle the previous episode, back, pause, forward, the next one. A clip
 * of a list has no steps back and forward, but always both ways through the list.
 */
@Composable
private fun filmKeys(player: PlaybackEngine, place: FilmPlace, focus: FilmFocus) {
    val playFocus = focus.play
    val isInList = (player as? SiteEngine)?.inList() == true
    val canWind = place.canSeek && !isInList
    // The time stands before the keys once the length is known.
    val isAlone = place.duration <= 0
    val nav by player.nav.collectAsStateWithLifecycle()
    val isFirst = isAlone && !nav.hasPrev
    val step by player.seekStepMs.collectAsStateWithLifecycle()
    val playing by player.isPlaying.collectAsStateWithLifecycle()
    // The first and the last episode have no such key: the remote goes to pause rather than nowhere.
    var shown by remember { mutableStateOf(nav) }
    LaunchedEffect(nav) {
        if (nav != shown) runCatching { playFocus.requestFocus() }
        shown = nav
    }
    Box(Modifier.fillMaxWidth()) {
        if (!isAlone) filmTime(place, focus.bar, Modifier.align(Alignment.CenterStart))
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(KEY_GAP.mpx), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (nav.hasPrev || isInList) {
                besideKey(OwnTVIcon.SKIP_PREVIOUS, isAlone, last = false, isThere = nav.hasPrev, player::previous)
            }
            if (canWind) {
                transportKey(
                    OwnTVIcon.REWIND, null, first = isFirst, repeats = true,
                    onPress = { player.seekBy(-step) }, onKey = null,
                )
            }
            transportKey(
                if (playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY, null, big = true,
                first = isFirst && !canWind, last = !canWind && !nav.hasNext, focus = playFocus,
                onPress = { player.togglePlayPause() }, onKey = null,
            )
            if (canWind) {
                transportKey(
                    OwnTVIcon.FORWARD, null, last = !nav.hasNext, repeats = true,
                    onPress = { player.seekBy(step) }, onKey = null,
                )
            }
            if (nav.hasNext || isInList) {
                besideKey(OwnTVIcon.SKIP_NEXT, first = false, last = true, isThere = nav.hasNext, player::next)
            }
        }
    }
}

/** To the one before or after; at the end of a list it stays in its place, pale, and the remote goes past it. */
@Composable
private fun besideKey(icon: OwnTVIcon, first: Boolean, last: Boolean, isThere: Boolean, onPress: () -> Unit) = Box(
    if (isThere) Modifier else Modifier.graphicsLayer { alpha = PALE }.focusProperties { canFocus = false },
) { transportKey(icon, null, first = first, last = last, onPress = { if (isThere) onPress() }, onKey = null) }

/** The tools as the channels' tiles, in the shared order of controls (an assistant's film bar included). */
@Composable
private fun filmTiles(tools: Map<PlayerControl, TvBoxAction?>, modifier: Modifier) {
    val spec by org.koin.compose.koinInject<UiSpecStore>().spec.collectAsStateWithLifecycle()
    val film = spec.player.film
    val order = listOf(ControlCluster.MEDIA, ControlCluster.TOOLS)
        .flatMap { film.arrange(it, PlayerControl.clusterFor(tv = true, cluster = it)) }
    TvBoxActionRow(
        order.mapNotNull { control -> tools[control]?.copy(id = control.name) },
        firstFocus = remember { FocusRequester() },
        modifier = modifier,
        film = film,
    )
}

/** How the controls come up and go: a fade with a short slide from below, the same for channels and films. */
internal fun hudEnter(): EnterTransition =
    fadeIn(tween(MotionPrefs.dur(HUD_FADE_MS))) + slideInVertically(tween(MotionPrefs.dur(HUD_FADE_MS))) { it / SLIDE }

internal fun hudExit(): ExitTransition =
    fadeOut(tween(MotionPrefs.dur(HUD_FADE_MS))) +
        slideOutVertically(tween(MotionPrefs.dur(HUD_FADE_MS))) { it / SLIDE }

private const val HUD_FADE_MS = 220
private const val SLIDE = 6
private const val SHADE_H = 460
private const val SHADE_MID = 0.5f
private const val SHADE_SOFT = 0.35f
private const val SHADE_GLASS = 0.2f
private const val SHADE_GLASS_LOW = 0.45f
private const val SIDE = 44
private const val BOTTOM = 36
private const val STEP = 22
private const val TITLE = 34
private const val UNDER = 20
private const val KEY_GAP = 14
private const val PALE = 0.35f
private const val TIME = 20
private const val TIME_WEIGHT = 600
private const val TIME_SIDE = 20
private const val LENGTH_SOFT = 0.62f
private const val FACTS_W = 620
private const val BOLD = 700
private const val MEDIUM = 500
private const val SOFT = 0.8f
private const val MINUTE_MS = 60_000L
