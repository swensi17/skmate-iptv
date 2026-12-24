package tv.own.owntv.features.shell.components

import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.player.pointerPress
import tv.own.owntv.player.pointerSeek
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.GuideStatusText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.stage.textExtra
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * The clock the player's channel info is drawn at. Every tick rebuilds the whole card, so a weak box ticks every few
 * seconds: the minutes left and the bars move slower than that. On the timeline, where the moment shows to the
 * second, it ticks every second everywhere.
 */
@Composable
internal fun rememberInfoClock(): androidx.compose.runtime.State<Long> {
    val seconds = tv.own.owntv.player.LocalTvBoxSeeking.current || !tv.own.owntv.ui.theme.DevicePerf.lite
    val tick = if (seconds) MS_PER_SEC else LITE_INFO_TICK_MS
    return androidx.compose.runtime.produceState(System.currentTimeMillis(), tick) {
        while (true) {
            value = System.currentTimeMillis()
            kotlinx.coroutines.delay(tick)
        }
    }
}

/** How often a weak box rebuilds the channel info away from the timeline. */
private const val LITE_INFO_TICK_MS = 5_000L

/** The channel's name in the info: as the first line, and under the programme. */
private const val CHANNEL_HEAD = 34
private const val CHANNEL_SMALL = 24

/**
 * The TV-box player's channel info, at the bottom of the picture: the logo, what is on, its times with
 * a short bar and the minutes left, the channel, what is on next with the stream's tags, and under it all
 * the timeline — the programme's span with the moment being watched ([offsetSec] behind live) marked.
 * With no guide it still says the channel and that there is no programme, so the bar never looks empty.
 */
@Composable
fun TvBoxPlayerInfo(channel: ChannelEntity?, nowNext: EpgNowNext?, offsetSec: Int?, now: Long) {
    val formatTime = rememberSystemTimeFormatter()
    // The moment on screen: the clock, less how far behind live the archive is.
    val watching = now - (offsetSec ?: 0) * 1000L
    // Between two refreshes the programme on air may have ended: the one after it is then what is on.
    val upNext = nowNext?.next
    val promoted = upNext?.takeIf { it.startMs <= watching && watching < it.stopMs }
    val current = nowNext?.now?.takeIf { watching < it.stopMs } ?: promoted
    val next = upNext.takeIf { promoted == null }
    // A finished video in a channel's place: the line and the times are the video's own.
    val video = tv.own.owntv.player.LocalFinishedVideo.current
    val videoTime = video?.let { clockOf(it.positionMs) + " / " + clockOf(it.durationMs) }
    // A film or a series on air: its poster in the logo's place and what it is about under the times (TMDB).
    val art = tv.own.owntv.ui.components.rememberProgrammeArt(current?.title)
    val about = tv.own.owntv.player.TvBoxAbout.open
    // The info goes away: the next time it opens short again.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { tv.own.owntv.player.TvBoxAbout.open = false } }
    // The poster stands from the title to the last line, whatever the text size: its width follows the text's height.
    val textHeight = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val posterWidth = with(androidx.compose.ui.platform.LocalDensity.current) {
        textHeight.intValue.takeIf { it > 0 }?.let { (it / POSTER_RATIO).toDp() } ?: POSTER_WIDTH.mpx
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.mpx)) {
        // The channel's logo always stands large at the left; a film's poster, when there is one, at the right.
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.mpx),
            verticalAlignment = if (art?.posterUrl != null) Alignment.Top else Alignment.CenterVertically,
        ) {
            infoLogo(channel)
            Column(
                // With the full description open the poster keeps its size: a long story wraps by the width it leaves.
                Modifier.weight(1f).onSizeChanged { if (!about) textHeight.intValue = it.height },
                verticalArrangement = Arrangement.spacedBy(8.mpx),
            ) {
                // The channel comes first, as on any television, unless the viewer put the programme there.
                if (programmeFirst()) {
                    programmeLine(current, watching, formatTime, CHANNEL_HEAD, videoTime)
                    channelLine(channel, CHANNEL_SMALL)
                } else {
                    channelLine(channel, CHANNEL_HEAD)
                    programmeLine(current, watching, formatTime, CHANNEL_NAME, videoTime)
                }
                val running = art?.takeIf { runningAbout() }
                if (about) fullAbout(current?.description, art) else running?.let { programmeAbout(it) }
                nextLine(next, formatTime)
            }
            infoPoster(art?.posterUrl, posterWidth)
        }
        val progress = video?.fraction() ?: current?.let {
            ((watching - it.startMs).toFloat() / (it.stopMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
        } ?: 1f
        // With the transport up the slider is a focus stop of its own, above the keys: ◀ ▶ there move the archive.
        val transport = tv.own.owntv.player.LocalTvBoxTransport.current
        val seekTo = tv.own.owntv.player.LocalTvBoxSeekTo.current
        // Seeking through an archive the bar spans a few hours, not one programme: a mark where each programme
        // starts, and over the dot, while it moves, the programme it is on with its poster.
        val programmes = tv.own.owntv.player.LocalTvBoxProgrammes.current
        val reachMs = tv.own.owntv.player.LocalTvBoxReachSec.current * MS_PER_SEC
        val span = if (transport != null && programmes.isNotEmpty()) {
            tv.own.owntv.player.seekWindow(watching, now, reachMs)
        } else {
            null
        }
        val spanKey = span?.let { it.from / SPAN_KEY_MS }
        val marks = remember(programmes, spanKey) {
            span?.let { tv.own.owntv.player.programmeMarks(programmes, it) }.orEmpty()
        }
        val dot = span?.let { tv.own.owntv.player.fracIn(watching, it) } ?: progress
        val seekPoster = seekPosterOn()
        val under = span?.let { programmes.firstOrNull { p -> watching >= p.startMs && watching < p.stopMs } }
        Box(
            Modifier.fillMaxWidth().then(
                if (transport != null) Modifier.focusRequester(transport.barFocus).focusable() else Modifier,
            ).then(
                // A pointer (air mouse, gyro remote) clicks a point on the line: the archive goes there.
                video?.let { Modifier.pointerSeek(it::seekTo) } ?: seekTo?.let { go ->
                    val from = span?.from ?: current?.startMs
                    val to = span?.to ?: current?.stopMs
                    if (from != null && to != null && to > from) {
                        Modifier.pointerSeek { f -> go(minOf(from + (f * (to - from)).toLong(), now)) }
                    } else {
                        null
                    }
                } ?: Modifier,
            ),
        ) {
            Timeline(
                progress = dot,
                behind = (offsetSec ?: 0) > 0,
                seeking = tv.own.owntv.player.LocalTvBoxSeeking.current && transport?.onBar != false,
                marks = marks,
            )
            tv.own.owntv.player.LocalTvBoxSeekRun.current?.let { moved ->
                if (under != null) {
                    // The poster already looked up for the info, when the dot is on the same programme: no new lookups.
                    val poster = art?.posterUrl?.takeIf { under.title == current?.title && seekPoster }
                    seekPeek(dot, under, poster, seekLabel(moved, watching), formatTime)
                } else if (video != null) {
                    val at = clockOf(video.positionMs)
                    seekCounter(dot, stringResource(R.string.player_seek_counter, signedDuration(moved), at))
                } else {
                    seekCounter(dot, seekLabel(moved, watching))
                }
            }
        }
        // On the timeline: how far into the programme, and back, pause and forward as the keys there use them.
        // Only a channel with an archive has a timeline and these keys: with nothing to go back to there is no row.
        if (tv.own.owntv.player.LocalTvBoxSeeking.current && tv.own.owntv.player.LocalTvBoxTransport.current != null) {
            transportRow(
                // With no programme the video's time stands under the channel's name already.
                time = when {
                    video != null -> videoTime.takeIf { current != null }
                    current == null -> null
                    else -> clockOf((watching - current.startMs).coerceAtLeast(0)) + " / " +
                        clockOf(current.stopMs - current.startMs)
                },
                paused = tv.own.owntv.player.LocalTvBoxPaused.current,
                moved = tv.own.owntv.player.LocalTvBoxSeekRun.current,
            )
        }
    }
}

@Composable
private fun programmeFirst(): Boolean {
    val settings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    return settings.playerProgrammeFirst.collectAsStateWithLifecycle(false).value
}

/** The channel's number and name, whole; what the stream is sits at the right end, in the room they leave. */
@Composable
private fun channelLine(channel: ChannelEntity?, size: Int) {
    val facts = tv.own.owntv.player.LocalTvBoxStreamFacts.current
    val content: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (channel != null) {
                val head = infoText(size, 700)
                val cut = TextOverflow.Ellipsis
                channel.number?.let {
                    Text(it.toString(), style = head, color = Color.White, maxLines = 1, overflow = cut)
                }
                Text(channel.name, style = head, color = Color.White, maxLines = 1, overflow = cut)
            }
        }
        facts?.let { tv.own.owntv.player.tvBoxStreamFacts(it) }
    }
    androidx.compose.ui.layout.Layout(content, Modifier.fillMaxWidth()) { parts, limits ->
        val loose = limits.copy(minWidth = 0, minHeight = 0)
        val name = parts.first().measure(loose)
        val room = (limits.maxWidth - name.width - 16.mpx.roundToPx()).coerceAtLeast(0)
        val tags = parts.getOrNull(1)?.measure(loose.copy(maxWidth = room))
        val height = maxOf(name.height, tags?.height ?: 0)
        layout(limits.maxWidth, height) {
            name.placeRelative(0, (height - name.height) / 2)
            tags?.placeRelative(limits.maxWidth - tags.width, (height - tags.height) / 2)
        }
    }
}

/** What is on: its times, a short bar, the minutes left and the title. */
@Composable
private fun programmeLine(
    current: XtEpgEntry?,
    watching: Long,
    formatTime: (Long) -> String,
    size: Int,
    videoTime: String?,
) {
    tv.own.owntv.player.timesAndTitle(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
            if (current == null) return@Row
            val times = infoText(20, 500)
            Text(
                range(formatTime, current),
                style = times, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            MiniBar(((watching - current.startMs).toFloat() / (current.stopMs - current.startMs).coerceAtLeast(1)).coerceIn(0f, 1f))
            val left = ((current.stopMs - watching) / 60_000L).toInt().coerceAtLeast(0)
            Text(
                stringResource(R.string.player_duration_minutes, left),
                style = times, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (current != null) {
                Text(
                    current.title, style = infoText(size, 700), color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            } else if (videoTime != null) {
                Text(
                    videoTime, style = infoText(size, 700).copy(fontFeatureSettings = "tnum"), color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            } else {
                GuideStatusText(stringResource(R.string.content_no_guide), infoText(size, 700), Color.White)
            }
        }
    }
}

/** What follows the programme on air. */
@Composable
private fun nextLine(next: XtEpgEntry?, formatTime: (Long) -> String) {
    if (next == null) return
    tv.own.owntv.player.timesAndTitle(Modifier.fillMaxWidth()) {
        Text(
            range(formatTime, next), style = infoText(NEXT_TEXT, NEXT_WEIGHT), color = Faint,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            next.title, style = infoText(NEXT_TEXT, NEXT_WEIGHT), color = Faint,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun range(formatTime: (Long) -> String, p: XtEpgEntry): String =
    stringResource(R.string.content_live_time_range_plain, formatTime(p.startMs), formatTime(p.stopMs))

/** The short bar after the times: how far the programme has got. */
@Composable
private fun MiniBar(progress: Float) {
    Box(
        Modifier.width(64.mpx).height(4.mpx).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.3f), cornerRadius = r)
            drawRoundRect(Color.White, size = Size(size.width * progress, size.height), cornerRadius = r)
        },
    )
}

/**
 * Under the timeline: "49:55 / 1:00:00" on the left; in the middle |◀ ◀◀ ⏸ ▶▶ ▶|, on the right live and record, as
 * keys focus walks with ◀ ▶ and OK presses (◀◀ ▶▶ held go on moving). The key in focus shows its name under it; the
 * one a run of presses is moving lights up.
 */
@Composable
private fun transportRow(time: String?, paused: Boolean, moved: Int?) {
    // The line above runs from left to right in every language: the keys that move along it do too.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) { transportParts(time, paused, moved) }
}

@Composable
private fun transportParts(time: String?, paused: Boolean, moved: Int?) {
    tv.own.owntv.player.threePartRow(TRANSPORT_H.mpx, Modifier.fillMaxWidth()) {
        Box {
            if (time != null) {
                Text(
                    time,
                    style = stageText(TRANSPORT_TIME, 600).copy(fontFeatureSettings = "tnum"), color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        transportKeys(paused, moved)
        transportEnds()
    }
}

/** |◀ ◀◀ ⏸ ▶▶ ▶|: a finished video has no programmes to step through. */
@Composable
private fun transportKeys(paused: Boolean, moved: Int?) {
    val t = tv.own.owntv.player.LocalTvBoxTransport.current
    val video = tv.own.owntv.player.LocalFinishedVideo.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(TRANSPORT_GAP.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (video == null) {
            transportKey(
                tv.own.owntv.ui.components.OwnTVIcon.SKIP_PREVIOUS, null, first = true,
                onPress = t?.let { { _: Int -> it.onPrevious() } }, onKey = t?.onKey,
            )
        }
        transportKey(
            tv.own.owntv.ui.components.OwnTVIcon.REWIND, null, lit = moved != null && moved < 0,
            first = video != null, repeats = true, onPress = t?.onBack, onKey = t?.onKey,
        )
        transportKey(
            if (paused) tv.own.owntv.ui.components.OwnTVIcon.PLAY else tv.own.owntv.ui.components.OwnTVIcon.PAUSE, null,
            big = true, focus = t?.pauseFocus, onPress = t?.let { { _: Int -> it.onPause() } }, onKey = t?.onKey,
        )
        transportKey(
            tv.own.owntv.ui.components.OwnTVIcon.FORWARD, null, lit = moved != null && moved > 0,
            repeats = true, onPress = t?.onForward, onKey = t?.onKey,
        )
        if (video == null) {
            transportKey(
                tv.own.owntv.ui.components.OwnTVIcon.SKIP_PREVIOUS, null, mirrored = true,
                last = t == null, onPress = t?.let { { _: Int -> it.onNext() } }, onKey = t?.onKey,
            )
        }
    }
}

/** From the start, live and record; a finished video has no live to go back to. */
@Composable
private fun transportEnds() {
    val t = tv.own.owntv.player.LocalTvBoxTransport.current
    val video = tv.own.owntv.player.LocalFinishedVideo.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(TRANSPORT_PAIR_GAP.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Watch the programme from its start, then back to live: both always here, as on every TV box.
        // At the live edge LIVE stays (quietly does nothing) so the row never shifts under the remote.
        if (t != null) {
            transportKey(
                tv.own.owntv.ui.components.OwnTVIcon.CATCHUP, stringResource(R.string.player_from_start),
                last = video != null && t.onRecord == null,
                onPress = { _ -> if (video != null) video.toStart() else t.onPrevious() }, onKey = t.onKey,
            )
            if (video == null) {
                transportKey(
                    tv.own.owntv.ui.components.OwnTVIcon.LIVE_DOT, null,
                    badge = stringResource(R.string.player_live), last = t.onRecord == null,
                    onPress = { _ -> t.onLive?.invoke() }, onKey = t.onKey,
                )
            }
        }
        t?.onRecord?.let { rec ->
            transportKey(
                tv.own.owntv.ui.components.OwnTVIcon.REC,
                stringResource(if (t.recording) R.string.recording_stop else R.string.recording_record),
                lit = t.recording, last = true, onPress = { _ -> rec() }, onKey = t.onKey,
            )
        }
    }
}

/**
 * One transport key: the glyph on a white disc while it has focus (or is [lit]), alone otherwise; [label] shows under
 * it in focus. The row's ends are walls, so ◀ on the first and ▶ on the last stay put.
 */
@Composable
internal fun transportKey(
    icon: tv.own.owntv.ui.components.OwnTVIcon,
    label: String?,
    lit: Boolean = false,
    big: Boolean = false,
    first: Boolean = false,
    last: Boolean = false,
    repeats: Boolean = false,
    mirrored: Boolean = false,
    /** A word in a frame in place of the glyph (LIVE). */
    badge: String? = null,
    /** One width for the keys beside each other on the right, glyph or word alike. */
    wide: Boolean = false,
    focus: androidx.compose.ui.focus.FocusRequester? = null,
    onPress: ((Int) -> Unit)?,
    onKey: (() -> Unit)?,
) {
    val size = if (big) TRANSPORT_BIG else TRANSPORT_KEY
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val own = remember { androidx.compose.ui.focus.FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val on = focused || lit
    val ink = if (on) Color(0xFF16181D) else Color.White
    // Every key on one line: the same slot height whatever its size, the name hung under it without moving it.
    Box(Modifier.height(TRANSPORT_BIG.mpx), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .then(
                    when {
                        wide -> Modifier.size(TRANSPORT_WIDE.mpx, TRANSPORT_KEY.mpx)
                        badge != null -> Modifier.height(TRANSPORT_KEY.mpx)
                        else -> Modifier.size(size.mpx)
                    },
                )
                .focusRequester(focus ?: own)
                .onPreviewKeyEvent { e ->
                    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    onKey?.invoke()
                    val ok = e.key == androidx.compose.ui.input.key.Key.DirectionCenter ||
                        e.key == androidx.compose.ui.input.key.Key.Enter || e.key == androidx.compose.ui.input.key.Key.NumPadEnter
                    when {
                        ok -> {
                            val r = e.nativeKeyEvent.repeatCount
                            if (r == 0 || repeats) {
                                onPress?.invoke(r)
                                // The press moves the picture and the row redraws: the key keeps the remote.
                                scope.launch { androidx.compose.runtime.withFrameNanos { }; runCatching { (focus ?: own).requestFocus() } }
                            }
                            true
                        }
                        e.key == androidx.compose.ui.input.key.Key.DirectionLeft -> first
                        e.key == androidx.compose.ui.input.key.Key.DirectionRight -> last
                        else -> false
                    }
                }
                .focusable(interactionSource = interaction)
                .pointerPress { onKey?.invoke(); onPress?.invoke(0) }
                .background(
                    if (on) Color.White else Color.Transparent,
                    // Round, as on every TV player: a circle behind a glyph, a capsule behind a word.
                    RoundedCornerShape(50),
                )
                .then(if (badge != null && !wide) Modifier.padding(horizontal = 10.mpx) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (badge != null) {
                Text(
                    badge, style = stageText(TRANSPORT_BADGE, 800), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.border(2.mpx, ink, RoundedCornerShape(6.mpx)).padding(horizontal = 8.mpx, vertical = 1.mpx),
                )
            } else {
                // Solid glyphs, as on every player: the outline set read as hollow "00" bars on the pause key.
                tv.own.owntv.ui.components.OwnTVIcon(
                    icon, ink,
                    Modifier.size((size * TRANSPORT_GLYPH).mpx).then(if (mirrored) Modifier.graphicsLayer { scaleX = -1f } else Modifier),
                    filled = true,
                )
            }
        }
        if (label != null && focused) {
            Text(
                label, style = stageText(TRANSPORT_LABEL, 600), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (TRANSPORT_LABEL + 10).mpx + textExtra(TRANSPORT_LABEL.mpxSp)),
            )
        }
    }
}

/** "49:55" or "1:00:00". */
private fun clockOf(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, h, m, sec) else "%d:%02d".format(java.util.Locale.ROOT, m, sec)
}

private const val TRANSPORT_H = 96
private const val TRANSPORT_TIME = 22
private const val TRANSPORT_GAP = 34
private const val TRANSPORT_KEY = 60
private const val TRANSPORT_WIDE = 100
private const val TRANSPORT_PAIR_GAP = 12
private const val TRANSPORT_BIG = 76
private const val TRANSPORT_GLYPH = 0.46f
private const val TRANSPORT_BADGE = 16
private const val TRANSPORT_LABEL = 15

/**
 * The full-width line under the info: the programme's span and the watched moment as a dot. Raised
 * (thicker, a larger ringed dot) while ▼ has put the viewer on it, which is where ◀ ▶ rewind.
 */
@Composable
internal fun Timeline(progress: Float, behind: Boolean, seeking: Boolean, marks: List<Float> = emptyList()) {
    val liveC = tv.own.owntv.ui.theme.liveAccent
    Box(
        Modifier.fillMaxWidth().height(24.mpx).drawBehind {
            val h = (if (seeking) 8.mpx else 4.mpx).toPx()
            val y = (size.height - h) / 2
            val r = CornerRadius(h / 2)
            val track = Color.White.copy(alpha = if (seeking) 0.35f else 0.25f)
            drawRoundRect(track, topLeft = Offset(0f, y), size = Size(size.width, h), cornerRadius = r)
            val x = size.width * progress
            drawRoundRect(liveC, topLeft = Offset(0f, y), size = Size(x, h), cornerRadius = r)
            // Where each programme starts on the span the bar shows: white ticks across the line.
            val markW = MARK_WIDTH.mpx.toPx()
            val markH = (if (seeking) MARK_HIGH_SEEKING else MARK_HIGH).mpx.toPx()
            for (m in marks) {
                drawRoundRect(
                    Color.White.copy(alpha = MARK_ALPHA),
                    topLeft = Offset(size.width * m - markW / 2, (size.height - markH) / 2),
                    size = Size(markW, markH),
                    cornerRadius = CornerRadius(markW / 2),
                )
            }
            val dot = (if (seeking) 12.mpx else 7.mpx).toPx()
            val center = Offset(x.coerceIn(dot, maxOf(dot, size.width - dot)), size.height / 2)
            if (seeking) drawCircle(liveC.copy(alpha = 0.45f), radius = dot + 5.mpx.toPx(), center = center)
            drawCircle(if (behind && !seeking) liveC else Color.White, radius = dot, center = center)
        },
    )
}

/**
 * Over the dot while ◀ ▶ move through the archive: how far the presses have gone ("−1:20", "+0:30") and the
 * moment they land on, to the second. It sits above the line and takes no room, so nothing moves under it.
 */
@Composable
private fun seekCounter(progress: Float, label: String) {
    overDot(progress) { counterPill(label, COUNTER_TEXT) }
}

/** "−1:20 · 13:42:10": how far the run went and the moment it lands on, to the second. */
@Composable
private fun seekLabel(movedSec: Int, atMs: Long): String {
    val clock = remember { java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.MEDIUM) }
    val at = remember(atMs / MS_PER_SEC) {
        java.time.Instant.ofEpochMilli(atMs).atZone(java.time.ZoneId.systemDefault()).format(clock)
    }
    return stringResource(R.string.player_seek_counter, signedDuration(movedSec), at)
}

@Composable
private fun counterPill(label: String, size: Int, modifier: Modifier = Modifier) {
    Text(
        label, style = stageText(size, COUNTER_WEIGHT), color = Color.Black, maxLines = 1,
        overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.background(Color.White, RoundedCornerShape(10.mpx))
            .padding(horizontal = 14.mpx, vertical = 6.mpx),
    )
}

/**
 * Over the dot while it moves through the archive: the programme it is on, its poster once known, its time and how
 * far the run went. Like the counter it takes no room and stays inside the bar at both ends. The counter is as
 * wide as the longest line, so no gap is left on the right.
 */
@Composable
private fun seekPeek(
    progress: Float,
    on: tv.own.owntv.player.LiveProgramme,
    poster: String?,
    label: String,
    formatTime: (Long) -> String,
) {
    overDot(progress) {
        Row(
            Modifier.widthIn(max = PEEK_WIDTH.mpx)
                .background(PeekBack, RoundedCornerShape(PEEK_RADIUS.mpx))
                .border(1.mpx, PeekRim, RoundedCornerShape(PEEK_RADIUS.mpx))
                .padding(PEEK_PAD.mpx),
            horizontalArrangement = Arrangement.spacedBy(14.mpx),
            verticalAlignment = Alignment.Bottom,
        ) {
            poster?.let { tv.own.owntv.ui.components.programmePoster(it, PEEK_POSTER.mpx) }
            Column(
                Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max),
                verticalArrangement = Arrangement.spacedBy(6.mpx),
            ) {
                Text(
                    on.title, style = stageText(PEEK_TITLE, 700), color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.content_live_time_range_plain, formatTime(on.startMs), formatTime(on.stopMs),
                    ),
                    style = stageText(PEEK_RANGE, 500), color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                counterPill(label, PEEK_COUNTER, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Places [content] above the bar over the dot, kept inside the bar at both ends, taking no room. */
@Composable
private fun overDot(progress: Float, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(
        content = content,
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val pill = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val room = (constraints.maxWidth - pill.width).coerceAtLeast(0)
        val x = (constraints.maxWidth * progress - pill.width / 2f).toInt().coerceIn(0, room)
        layout(constraints.maxWidth, 0) { pill.place(x, -pill.height - COUNTER_GAP.mpx.roundToPx()) }
    }
}

/** "−1:20", "+0:30", "−1:02:05": minus is back in time. */
private fun signedDuration(sec: Int): String {
    val a = kotlin.math.abs(sec)
    val sign = if (sec < 0) "\u2212" else "+"
    val h = a / SEC_PER_HOUR
    val m = a % SEC_PER_HOUR / SEC_PER_MIN
    val s = a % SEC_PER_MIN
    return if (h > 0) String.format(java.util.Locale.ROOT, "%s%d:%02d:%02d", sign, h, m, s)
    else String.format(java.util.Locale.ROOT, "%s%d:%02d", sign, m, s)
}

@Composable
private fun infoLogo(channel: ChannelEntity?) {
    ChannelLogoTile(
        logoUrl = channel?.displayLogoUrl,
        modifier = Modifier.size(132.mpx).padding(6.mpx),
        fill = Color.Transparent,
        onDark = true,
    ) { tv.own.owntv.ui.components.OwnTVIcon(OwnTVIcon.LIVE_TV, Color.White.copy(alpha = 0.6f), Modifier.size(56.mpx)) }
}

/** The poster of a film or series on air. */
@Composable
private fun infoPoster(posterUrl: String?, width: androidx.compose.ui.unit.Dp) {
    // It comes in a short cross-fade, the space growing with it, never in one frame.
    androidx.compose.animation.Crossfade(
        targetState = posterUrl,
        animationSpec = androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.dur(ART_FADE_MS)),
        modifier = Modifier.animateContentSize(
            androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.dur(ART_FADE_MS)),
        ),
        label = "info-art",
    ) { poster ->
        if (poster != null) tv.own.owntv.ui.components.programmePoster(poster, width)
    }
}

/** Settings › Player: whether the running line is wanted at all. */
@Composable
private fun runningAbout(): Boolean {
    val settings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    return settings.playerAbout.collectAsStateWithLifecycle(true).value
}

/** The year and what a film or series is about in one line that runs sideways, again and again, while shown. */
@Composable
private fun programmeAbout(art: tv.own.owntv.core.metadata.ProgrammeArt) {
    val separator = stringResource(R.string.content_epg_bits_separator)
    val text = listOfNotNull(art.year?.toString(), art.overview).joinToString(separator)
    if (text.isBlank()) return
    Text(
        text, style = infoText(ABOUT_TEXT, 500), color = Soft, maxLines = 1, overflow = marqueeOverflow(true),
        modifier = Modifier.widthIn(max = ABOUT_WIDTH.mpx).focusMarquee(true),
    )
}

/** The "Description" key: the guide's text, else the film's overview, as long as it is. */
@Composable
private fun fullAbout(guide: String?, art: tv.own.owntv.core.metadata.ProgrammeArt?) {
    val separator = stringResource(R.string.content_epg_bits_separator)
    val text = guide?.takeIf { it.isNotBlank() }
        ?: listOfNotNull(art?.year?.toString(), art?.overview).joinToString(separator)
    if (text.isBlank()) return
    Text(
        text,
        style = infoText(ABOUT_TEXT, 500), color = Soft, maxLines = FULL_ABOUT_LINES, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = ABOUT_WIDTH.mpx),
    )
}

/** Settings › Guide › Poster while seeking: the card over the slider with the programme's poster or without. */
@Composable
private fun seekPosterOn(): Boolean {
    val settings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    return androidx.compose.runtime.remember(settings) { settings.seekPoster }
        .collectAsState(true).value
}

/** The programme's text, at the size chosen in Settings › Player › Programme text size. */
@Composable
private fun infoText(size: Number, weight: Int) =
    stageText(size.toFloat() * tv.own.owntv.player.LocalTvBoxInfoText.current, weight)

private const val FULL_ABOUT_LINES = 9
private const val POSTER_WIDTH = 120
private const val POSTER_RATIO = 1.5f
private const val ART_FADE_MS = 260
private const val NEXT_TEXT = 20
private const val NEXT_WEIGHT = 500
private const val ABOUT_TEXT = 19
private const val ABOUT_WIDTH = 1300

private const val COUNTER_GAP = 10
private const val SPAN_KEY_MS = 30_000L
private const val MARK_WIDTH = 4
private const val MARK_HIGH = 14
private const val MARK_HIGH_SEEKING = 20
private const val MARK_ALPHA = 0.9f
private const val PEEK_WIDTH = 620
private const val PEEK_POSTER = 84
private const val PEEK_TITLE = 24
private const val PEEK_RANGE = 18
private const val PEEK_COUNTER = 20
private val PeekBack = Color(PEEK_RGB).copy(alpha = PEEK_ALPHA)
private const val PEEK_RGB = 0xFF14161BL
private val PeekRim = Color.White.copy(alpha = 0.10f)
private const val PEEK_ALPHA = 0.88f
private const val PEEK_RADIUS = 16
private const val PEEK_PAD = 12
private const val COUNTER_TEXT = 22
private const val COUNTER_WEIGHT = 700
private const val MS_PER_SEC = 1000L
private const val SEC_PER_MIN = 60
private const val SEC_PER_HOUR = 3600

private val Soft = Color.White.copy(alpha = 0.8f)
private val Faint = Color.White.copy(alpha = 0.62f)

private const val CHANNEL_NAME = 26
