package tv.own.owntv.features.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.features.epg.guidePaging
import tv.own.owntv.features.shell.awayFromMenu
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.nearestFit
import tv.own.owntv.ui.components.pageTo
import tv.own.owntv.ui.components.pageView
import tv.own.owntv.ui.components.withPoster
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.stage.usualFrame
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** One programme of the side guide; [archive] is set on an aired one that can be watched again. */
private data class SideLine(
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
    val archive: EpgProgrammeEntity?,
)

/** A day's heading or a programme, in time order. */
private sealed interface SideItem {
    data class Day(val startMs: Long) : SideItem
    data class Line(val line: SideLine) : SideItem
}

/**
 * The focused channel's guide in the list's place (▶ on a channel): its programmes by day on the panel's grey, aired
 * ones with the archive mark and what is on marked live; the preview stays on the right. A focused programme tells
 * what it is about. OK on an aired one plays it from the archive, on what is on watches the channel; ◀ or Back go
 * back to the list.
 */
@Composable
internal fun LiveGuideSide(
    channel: ChannelEntity,
    scheduleFor: suspend (ChannelEntity) -> EpgNowNext?,
    archiveFor: suspend (ChannelEntity) -> List<EpgProgrammeEntity>,
    onWatch: () -> Unit,
    onPlayArchive: (EpgProgrammeEntity) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Back, where it means something else than [onClose]. */
    onBack: (() -> Unit)? = null,
    /** ◀: the categories beside it, the guide staying; null closes the guide as Back does. */
    onLeft: (() -> Unit)? = null,
    /** Bumped when focus should come back into the guide (the categories closed beside it). */
    refocus: Int = 0,
    /** Hold OK (or Menu) on a programme with a poster: show the poster over the whole screen. */
    onShowPoster: (tv.own.owntv.core.metadata.ProgrammeArt) -> Unit = {},
    /** False while the guide slides away: Back then belongs to what is under it again. */
    shown: Boolean = true,
    /** False while the channel list beside it holds the focus and the guide only follows along. */
    takeFocus: Boolean = true,
    /** Tells the screen whether the remote is inside the column, so the list beside it can squeeze or widen. */
    onFocusInside: (Boolean) -> Unit = {},
    /** ▶ at the guide's right edge (the days, or the lines without days): on to what stands beside it. */
    onRightEdge: (() -> Unit)? = null,
    stay: Boolean = false,
    /** The programme the remote rests on, for a card beside the guide; null when the remote leaves it. */
    onLine: (tv.own.owntv.core.parser.XtEpgEntry?) -> Unit = {},
    /** Menu, or held OK on a programme with no poster: the channel's own menu. */
    onMenu: (() -> Unit)? = null,
) {
    val formatTime = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
    val formatDay = tv.own.owntv.ui.format.rememberBestDateFormatter("EEEEdMMMM")
    // The clock goes on while the guide stays open: a programme that has begun is watched, not reminded of.
    val now by produceState(System.currentTimeMillis(), channel.id) {
        while (true) {
            value = System.currentTimeMillis()
            kotlinx.coroutines.delay(CLOCK_STEP_MS)
        }
    }
    // Kept with the channel it was read for: OK on a line of the channel before opened this one's archive at its time.
    val guideComing = tv.own.owntv.ui.components.rememberGuideComing()
    val archiveTitle = stringResource(R.string.content_catchup)
    val read by produceState<Pair<Long, List<SideItem>>?>(null, channel.id) {
        val arrival = GuideArrival(guideComing)
        while (true) {
            val at = System.currentTimeMillis()
            val guide = runCatching { scheduleFor(channel) }.getOrNull()
            val archive = if (channel.catchup) runCatching { archiveFor(channel) }.getOrNull() else null
            // Archive the guide says nothing about: an hour a line, so every day of it can be watched.
            val known = archive?.let { a -> a + guideRows(guide, channel, at) }
            val gaps = known?.let { tv.own.owntv.core.live.ArchiveGaps.fill(channel, it, at, archiveTitle) }
            val aired = archive.orEmpty() + gaps.orEmpty()
            val items = sideItems(guide, aired, at)
            // Read again with no answer: what is shown stays.
            if (items.isNotEmpty() || value?.first != channel.id) value = channel.id to items
            // Once what is on has ended its line is the archive's, so the guide is read again then.
            val onAir = items.firstOrNull { it is SideItem.Line && at in it.line.startMs until it.line.stopMs }
            val ends = (onAir as? SideItem.Line)?.line?.stopMs
            // Nothing on air known: read again as a guide still downloading arrives.
            if (ends == null) arrival.next() else kotlinx.coroutines.delay(ends - at + CLOCK_STEP_MS)
        }
    }
    val c = tv.own.owntv.features.shell.components.tvBoxPanelColors()
    // Reminders for what has not started yet: OK on a coming programme sets one or takes it away.
    val reminderManager = org.koin.compose.koinInject<tv.own.owntv.core.reminder.ReminderManager>()
    val settings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val profile by settings.activeProfileId.collectAsState(-1L)
    val leadDefault = tv.own.owntv.core.reminder.ReminderSchedule.DEFAULT_LEAD_MINUTES
    val leadMinutes by settings.reminderLeadMinutes.collectAsState(leadDefault)
    val reminders by remember(profile) {
        if (profile < 0) kotlinx.coroutines.flow.flowOf(emptyList()) else reminderManager.observe(profile)
    }.collectAsState(emptyList())
    val reminded = remember(reminders, channel.id) {
        reminders.filter { it.channelId == channel.id }.associate { it.startMs to it.id }
    }
    val reminderSet = stringResource(R.string.content_reminder_set)
    val list = rememberLazyListState()
    // The line on air stands in the middle of the column, however few programmes follow it.
    // Its own height, known before the guide is read: the page's heading takes a part of the screen from it.
    val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    var column by remember { mutableIntStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val onAirPlace = with(density) {
        val room = (if (column > 0) column else screen) - (HEAD_TOP + HEAD_H + HEAD_GAP).mpx.roundToPx()
        onAirPlace(room, fittedRow(room, LINE_H.mpx.roundToPx(), 0))
    }
    val lineFocus = remember { FocusRequester() }
    val dayFocus = remember { FocusRequester() }
    val loaded = read?.takeIf { it.first == channel.id }?.second
    val firstLineIndex = remember(loaded) { loaded?.indexOfFirst { it is SideItem.Line } ?: -1 }
    // What is on, or the programme watched in the archive, or — a channel with only its archive — the last aired
    // line; never a day's heading.
    val openAt = LocalWatchedArchive.current?.takeIf { it.channelId == channel.id }?.atMs ?: now
    val onAirIndex = loaded?.let { items ->
        items.indexOfFirst { it is SideItem.Line && openAt < it.line.stopMs }
            .takeIf { it >= 0 } ?: items.indexOfLast { it is SideItem.Line }
    }?.coerceAtLeast(0) ?: 0
    // The line that takes focus when the guide or a day asks for it: what is on at first, a day's first line after.
    // Kept by its time: read again when a programme ends, the list may lose its oldest line and every number moves.
    var wantLine by remember(channel.id) { mutableStateOf<Long?>(null) }
    val wanted = remember(loaded, wantLine) {
        loaded?.indexOfFirst { it is SideItem.Line && it.line.startMs == wantLine } ?: -1
    }
    val target = if (wanted >= 0) wanted else onAirIndex
    var focusLineAsk by remember { mutableIntStateOf(0) }
    var wantDay by remember(channel.id) { mutableStateOf<Long?>(null) }
    var focusDayAsk by remember { mutableIntStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val smooth = tv.own.owntv.ui.theme.MotionPrefs.smooth
    var hasFocus by remember { mutableStateOf(false) }
    BackHandler(enabled = shown && (!stay || hasFocus)) { (onBack ?: onClose)() }
    val headFocus = remember { FocusRequester() }
    // The line in focus: its day is lit in the days column, and its poster is looked up once focus rests on it.
    var focusedLine by remember(channel.id) { mutableStateOf<SideLine?>(null) }
    // Told once the cursor rests: the card beside lays out a picture and a long text for every line it is given.
    val restedLine = tv.own.owntv.ui.components.rememberRested(focusedLine)
    LaunchedEffect(restedLine, hasFocus) {
        val l = restedLine?.takeIf { hasFocus }
        onLine(l?.let { tv.own.owntv.core.parser.XtEpgEntry(it.title, it.description, it.startMs, it.stopMs) })
    }
    val restingTitle by produceState<String?>(null, focusedLine) {
        value = null
        val l = focusedLine ?: return@produceState
        kotlinx.coroutines.delay(POSTER_SETTLE_MS)
        value = l.title
    }
    val art = tv.own.owntv.ui.components.rememberProgrammeArt(restingTitle).withPoster()
    val days = remember(loaded) { loaded.orEmpty().filterIsInstance<SideItem.Day>().map { it.startMs } }
    // Focus comes over from the list: asked again for a moment, since the list can still hold it while the panel
    // slides in. With no guide it rests on the channel's name, so ◀ and Back still answer.
    // Also when the lines come later than the column, with a guide still downloading.
    // And when the next programme begins: the line on air keeps its place.
    LaunchedEffect(channel.id, loaded.isNullOrEmpty(), onAirIndex, onAirPlace) {
        if (loaded.isNullOrEmpty() || hasFocus) return@LaunchedEffect
        runCatching { list.scrollToItem(onAirIndex, -onAirPlace) }
    }
    // Once for a channel: when a programme ended and the guide was read again, it pulled the remote from the card.
    LaunchedEffect(channel.id, loaded != null, takeFocus) {
        if (loaded == null) return@LaunchedEffect
        if (!takeFocus) return@LaunchedEffect
        repeat(FOCUS_TRIES) {
            if (hasFocus) return@LaunchedEffect
            androidx.compose.runtime.withFrameNanos { }
            runCatching { (if (loaded.isEmpty()) headFocus else lineFocus).requestFocus() }
            kotlinx.coroutines.delay(FOCUS_RETRY_MS)
        }
    }
    // Read again, the list can come without the line the remote is on: it goes to what is on now.
    LaunchedEffect(loaded) {
        if (loaded == null || !hasFocus) return@LaunchedEffect
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        if (!hasFocus) focusLineAsk++
    }
    // A line far off is not laid out: the list is brought to it first, the focus asked on the next frame.
    LaunchedEffect(focusLineAsk) {
        if (focusLineAsk == 0) return@LaunchedEffect
        val visible = list.layoutInfo.visibleItemsInfo.any { it.index == target }
        if (!visible) runCatching { list.scrollToItem((target - 1).coerceAtLeast(0)) }
        androidx.compose.runtime.withFrameNanos { }
        runCatching { lineFocus.requestFocus() }
    }
    // Back from the categories: focus into the guide again, on the line it was left on.
    LaunchedEffect(refocus) {
        if (refocus == 0 || loaded == null) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { (if (loaded.isEmpty()) headFocus else lineFocus).requestFocus() }
    }
    LaunchedEffect(focusDayAsk) {
        if (focusDayAsk == 0) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { dayFocus.requestFocus() }
    }
    Row(
        modifier.background(c.fill.copy(alpha = 1f))
            .onFocusChanged { if (hasFocus != it.hasFocus) onFocusInside(it.hasFocus); hasFocus = it.hasFocus },
    ) {
    Column(
        Modifier.weight(1f).fillMaxHeight()
            .onSizeChanged { column = it.height }
            .guidePaging(
                focused = { hasFocus },
                lastIndex = { loaded?.lastIndex ?: -1 },
                current = { target },
                view = { list.pageView() },
            ) { row ->
                val from = target
                val rows = loaded.orEmpty()
                // A day's heading takes no focus: the programme next to it does.
                val to = nearestFit(row, rows.lastIndex, forward = row > from) { rows[it] is SideItem.Line }
                if (to != null) scope.launch {
                    list.pageTo(from, to)
                    wantLine = (rows[to] as? SideItem.Line)?.line?.startMs
                    focusLineAsk++
                }
            }
            .onPreviewKeyEvent { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.sideKey == Key.DirectionLeft -> { (onLeft ?: onClose)(); true }
                    // With no programme there is nothing to the right: the focus stays instead of getting lost.
                    else -> e.sideKey == Key.DirectionRight && loaded?.isEmpty() == true
                }
            }
            .padding(top = HEAD_TOP.mpx),
    ) {
        Row(
            Modifier.padding(horizontal = SIDE_INSET.mpx).focusRequester(headFocus)
                // With no programme the remote rests here: Menu or held OK still open the channel's menu.
                .onPreviewKeyEvent { e ->
                    val held = e.key == Key.DirectionCenter && e.nativeKeyEvent.repeatCount == 1
                    val asked = e.type == KeyEventType.KeyDown && (e.key == Key.Menu || held)
                    if (asked) onMenu?.invoke()
                    asked && onMenu != null
                }
                .focusable(),
            horizontalArrangement = Arrangement.spacedBy(16.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LivePlate(channel.displayLogoUrl, 76.mpx, HEAD_H.mpx)
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(10.mpx)) {
                    channel.number?.let { Text(it.toString(), style = stageText(24, 700), color = c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(channel.name, style = stageText(24, 700), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        when {
            loaded == null -> androidx.compose.foundation.layout.Spacer(Modifier.height(1.mpx))
            // No guide: a picture and one line in the middle of the panel, not a line lost at its top.
            loaded.isEmpty() -> androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth().weight(1f).padding(bottom = EMPTY_LIFT.mpx),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.mpx)) {
                    OwnTVIcon(OwnTVIcon.EPG, c.faint, Modifier.size(EMPTY_ICON.mpx))
                    Text(
                        stringResource(R.string.content_no_guide_short), style = stageText(22, 600), color = c.soft,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            else -> ListColumn(
                Modifier.fillMaxWidth().weight(1f).padding(top = HEAD_GAP.mpx),
                state = list,
                contentPadding = PaddingValues(horizontal = 12.mpx),
            ) {
                itemsIndexed(loaded, key = { _, it -> if (it is SideItem.Day) "d${it.startMs}" else "l${(it as SideItem.Line).line.startMs}" }) { i, item ->
                    when (item) {
                        // As high as a programme: with every row alike the column begins and ends on a whole one.
                        is SideItem.Day -> androidx.compose.foundation.layout.Box(
                            Modifier.heightIn(min = fittedRow(LINE_H.mpx)),
                            contentAlignment = Alignment.BottomStart,
                        ) {
                            Text(
                                dayName(item.startMs, now, formatDay), style = stageText(DAY_TEXT, 700), color = tv.own.owntv.ui.theme.liveAccent,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 16.mpx, bottom = 6.mpx),
                            )
                        }
                        is SideItem.Line -> sideLine(
                            firstLine = i == firstLineIndex,
                            lastLine = i == loaded.lastIndex,
                            item.line, now, formatTime,
                            poster = art?.takeIf { !stay && focusedLine == item.line && restingTitle == item.line.title },
                            expand = !stay,
                            onShowPoster = onShowPoster,
                            onMenu = onMenu,
                            reminded = item.line.startMs in reminded,
                            onFocused = { focusedLine = item.line; wantLine = item.line.startMs },
                            onRight = if (days.size > 1) {
                                { wantDay = dayOf(item.line.startMs); focusDayAsk++; Unit }
                            } else {
                                onRightEdge
                            },
                            onPick = { l ->
                                val aired = l.archive
                                val now = System.currentTimeMillis()
                                when {
                                    aired != null -> onPlayArchive(aired)
                                    now in l.startMs until l.stopMs -> onWatch()
                                    l.startMs > now -> scope.launch {
                                        val set = reminded[l.startMs]
                                        if (set != null) {
                                            reminderManager.dismiss(set)
                                        } else if (profile >= 0 && reminderManager.add(
                                                profile, channel.id, channel.name, channel.epgChannelId,
                                                l.title, l.startMs, l.stopMs, leadMinutes,
                                            )
                                        ) {
                                            val notices = tv.own.owntv.ui.components.TvNotices
                                            notices.show(reminderSet, l.title, REMINDER_NOTICE_MS)
                                        }
                                    }
                                }
                            },
                            modifier = if (i == target) Modifier.focusRequester(lineFocus) else Modifier,
                        )
                    }
                }
            }
        }
    }
    // The days the guide covers: focus on one brings the guide to it; OK or ◀ go into that day.
    if (days.size > 1 && (!stay || hasFocus)) {
        // The day under the cursor is the chosen one: focus and the lit day never part.
        var dayUnderCursor by remember { mutableStateOf<Long?>(null) }
        val lit = dayUnderCursor ?: focusedLine?.let { dayOf(it.startMs) }
        val goInto: (Long) -> Unit = { day ->
            val first = loaded.orEmpty().firstOrNull { it is SideItem.Line && dayOf(it.line.startMs) == day }
            (first as? SideItem.Line)?.let { wantLine = it.line.startMs; focusLineAsk++ }
        }
        val daysList = rememberLazyListState()
        Column(
            Modifier.width(DAYS_W.mpx).fillMaxHeight().padding(top = DAYS_TOP.mpx, end = 12.mpx)
                .onFocusChanged { if (!it.hasFocus) dayUnderCursor = null },
        ) {
        // What the column is: a heading over it, and a soft shade where the days slide under it.
        Text(
            stringResource(R.string.content_guide_days), style = stageText(DAY_TEXT, 700), color = c.faint,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.mpx),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
        ListColumn(
            Modifier.fillMaxSize(),
            state = daysList,
            verticalArrangement = Arrangement.spacedBy(6.mpx),
        ) {
            itemsIndexed(days, key = { _, d -> d }) { di, day ->
                dayCell(
                    onRight = onRightEdge,
                    day, now, lit = day == lit,
                    first = di == 0, last = di == days.lastIndex,
                    onFocused = {
                        dayUnderCursor = day
                        val at = loaded.orEmpty().indexOfFirst { it is SideItem.Day && it.startMs == day }
                        if (at >= 0) scope.launch {
                            runCatching { if (smooth) list.animateScrollToItem(at) else list.scrollToItem(at) }
                        }
                    },
                    onEnter = { goInto(day) },
                    modifier = if (day == (wantDay ?: lit)) Modifier.focusRequester(dayFocus) else Modifier,
                )
            }
        }
        if (daysList.canScrollBackward) {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth().height(DAYS_FADE.mpx)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.fill.copy(alpha = 1f), Color.Transparent))),
            )
        }
        }
        }
    }
    }
}

/**
 * The one way the side guide comes and goes, on the channels screen and in the player's channel panel alike: it slides
 * in from the right where the list was (at once with animations off) and back out. [channel] null hides it.
 */
@Composable
internal fun LiveGuideSideHost(
    channel: ChannelEntity?,
    scheduleFor: suspend (ChannelEntity) -> EpgNowNext?,
    archiveFor: suspend (ChannelEntity) -> List<EpgProgrammeEntity>,
    onWatch: (ChannelEntity) -> Unit,
    onPlayArchive: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onLeft: (() -> Unit)? = null,
    refocus: Int = 0,
    onShowPoster: (tv.own.owntv.core.metadata.ProgrammeArt) -> Unit = {},
    takeFocus: Boolean = true,
    /** Tells the screen whether the remote is inside the column, so the list beside it can squeeze or widen. */
    onFocusInside: (Boolean) -> Unit = {},
    /** ▶ at the guide's right edge (the days, or the lines without days): on to what stands beside it. */
    onRightEdge: (() -> Unit)? = null,
    /** A column that stands beside the list: Back belongs to it only while it has the focus. */
    stay: Boolean = false,
    /** Stands between the channels and the picture: it comes up in place, a slide would run over the picture. */
    beside: Boolean = false,
    onLine: (tv.own.owntv.core.parser.XtEpgEntry?) -> Unit = {},
    onMenu: ((ChannelEntity) -> Unit)? = null,
) {
    val slide = tv.own.owntv.ui.theme.MotionPrefs.layerMs(GUIDE_SLIDE_MS)
    // The channel stays drawn while the panel slides out, after the caller has let it go.
    var shown by remember { mutableStateOf(channel) }
    if (channel != null) shown = channel
    // A column that leaves has already lost its place to the wider list and picture: it goes at once.
    var column by remember { mutableStateOf(beside) }
    if (channel != null) column = beside
    val fadeIn = tv.own.owntv.ui.theme.panelFadeIn(GUIDE_SLIDE_MS)
    val slideSpec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(slide)
    androidx.compose.animation.AnimatedVisibility(
        visible = channel != null,
        enter = if (column) {
            fadeIn
        } else {
            androidx.compose.animation.slideInHorizontally(slideSpec) { it / GUIDE_SLIDE_PART } + fadeIn
        },
        exit = if (column) {
            androidx.compose.animation.ExitTransition.None
        } else {
            androidx.compose.animation.slideOutHorizontally(slideSpec) { it / GUIDE_SLIDE_PART } +
                tv.own.owntv.ui.theme.panelFadeOut(GUIDE_SLIDE_MS)
        },
        modifier = modifier,
    ) {
        val ch = shown ?: return@AnimatedVisibility
        LiveGuideSide(
            channel = ch,
            scheduleFor = scheduleFor,
            archiveFor = archiveFor,
            takeFocus = takeFocus,
            onFocusInside = onFocusInside,
            onRightEdge = onRightEdge,
            stay = stay,
            onLine = onLine,
            onWatch = { onWatch(ch) },
            onPlayArchive = { onPlayArchive(ch, it) },
            onClose = onClose,
            onBack = onBack,
            modifier = Modifier.fillMaxSize(),
            onLeft = onLeft,
            refocus = refocus,
            onShowPoster = onShowPoster,
            shown = channel != null,
            onMenu = onMenu?.let { open -> { open(ch) } },
        )
    }
}

/** How long the side guide takes to slide in and out, and the share of its width it travels. */
internal const val GUIDE_SLIDE_MS = 170
private const val GUIDE_SLIDE_PART = 4

/** One day: weekday over date; the day being read is marked, today in brand blue. */
@Composable
private fun dayCell(
    onRight: (() -> Unit)?,
    day: Long,
    now: Long,
    lit: Boolean,
    first: Boolean,
    last: Boolean,
    onFocused: () -> Unit,
    onEnter: () -> Unit,
    modifier: Modifier,
) {
    val c = tv.own.owntv.features.shell.components.tvBoxPanelColors()
    val weekday = tv.own.owntv.ui.format.rememberBestDateFormatter("EEEE")
    val today = dayOf(now)
    val named = when (day) {
        today -> androidx.compose.ui.res.stringResource(R.string.content_epg_today)
        dayOf(today - HALF_DAY_MS) -> androidx.compose.ui.res.stringResource(R.string.content_epg_yesterday)
        dayOf(today + DAY_MS + HALF_DAY_MS) -> androidx.compose.ui.res.stringResource(R.string.content_epg_tomorrow)
        else -> null
    }
    val date = tv.own.owntv.ui.format.rememberBestDateFormatter("dMMM")
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value
    val ink = when {
        focused -> c.focusInk
        day == dayOf(now) -> tv.own.owntv.ui.theme.liveAccent
        lit -> c.text
        else -> c.soft
    }
    Column(
        modifier.fillMaxWidth().heightIn(min = fittedRow(DAY_CELL_H.mpx))
            .background(
                when {
                    focused -> c.focus
                    lit -> c.line
                    else -> Color.Transparent
                },
                tv.own.owntv.ui.stage.FocusBarShape,
            )
            .chosenFocusRing(focused, plain = usualFrame(tv.own.owntv.ui.theme.stageAccent.accent, c.focus))
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.sideKey) {
                    Key.DirectionLeft -> { onEnter(); true }
                    Key.DirectionRight -> { onRight?.invoke(); true }
                    // The column's ends are walls: ▲ on the first day, ▼ on the last, never leave it for the picture.
                    Key.DirectionUp -> first
                    Key.DirectionDown -> last
                    else -> false
                }
            }
            .clickable(interactionSource = interaction, indication = null) { onEnter() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(named ?: shortDay(weekday(day)), style = stageText(DAY_NAME_TEXT, 600), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(date(day), style = stageText(DAY_DATE_TEXT, 700), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One programme: start time, title, the archive mark or LIVE; focused, it also tells what it is about. */
@Composable
private fun sideLine(
    firstLine: Boolean,
    lastLine: Boolean,
    line: SideLine,
    now: Long,
    formatTime: (Long) -> String,
    poster: tv.own.owntv.core.metadata.ProgrammeArt?,
    onShowPoster: (tv.own.owntv.core.metadata.ProgrammeArt) -> Unit,
    onFocused: () -> Unit,
    onRight: (() -> Unit)?,
    onPick: (SideLine) -> Unit,
    modifier: Modifier,
    /** A card beside the guide shows the focused programme: the line itself stays one row. */
    expand: Boolean = true,
    onMenu: (() -> Unit)? = null,
    reminded: Boolean = false,
) {
    val c = tv.own.owntv.features.shell.components.tvBoxPanelColors()
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value
    val onAir = now in line.startMs until line.stopMs
    val ink = when {
        focused -> c.focusInk
        onAir -> tv.own.owntv.ui.theme.liveAccent
        // Aired with no archive: there is nothing to watch, so it stands back further.
        line.stopMs <= now && line.archive == null -> c.faint
        line.stopMs <= now -> c.soft
        else -> c.text
    }
    val rested = tv.own.owntv.ui.components.rememberFocusRested(focused)
    val about = line.description?.trim()?.takeIf { expand && rested && it.isNotEmpty() }
    val posterUrl = poster?.posterUrl
    // The text opens under the line after the list has scrolled to it: at the bottom it fell below the edge.
    val inView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(about != null, posterUrl) {
        if (about == null) return@LaunchedEffect
        kotlinx.coroutines.delay(OPEN_MS)
        runCatching { inView.bringIntoView() }
    }
    // Held OK opened the poster: its release must not also play the programme.
    var heldOk by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().bringIntoViewRequester(inView)
            // A hairline under each programme, as between the channels: the guide reads as a table.
            .tableRule(!lastLine)
            .background(if (focused) c.focus else Color.Transparent, tv.own.owntv.ui.stage.FocusBarShape)
            .chosenFocusRing(focused, plain = usualFrame(tv.own.owntv.ui.theme.stageAccent.accent, c.focus))
            .onFocusChanged { if (it.isFocused) onFocused() else heldOk = false }
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    e.awayFromMenu -> onRight?.let { it(); true } ?: true
                    // The guide's ends are walls: focus never leaves it upward or downward for the picture beside.
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp && firstLine -> true
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && lastLine -> true
                    // Hold OK, or the remote's Menu key: the poster over the whole screen, else the channel's menu.
                    e.type == KeyEventType.KeyDown && ok && e.nativeKeyEvent.repeatCount > 0 -> {
                        // A held OK never plays the line on release, poster or not.
                        heldOk = true
                        if (e.nativeKeyEvent.repeatCount == 1) {
                            if (poster != null) onShowPoster(poster) else onMenu?.invoke()
                        }
                        true
                    }
                    e.type == KeyEventType.KeyUp && ok && heldOk -> { heldOk = false; true }
                    e.type == KeyEventType.KeyDown && e.key == Key.Menu && poster != null -> { onShowPoster(poster); true }
                    e.type == KeyEventType.KeyDown && e.key == Key.Menu && onMenu != null -> { onMenu(); true }
                    else -> false
                }
            }
            .combinedClickable(
                interactionSource = interaction, indication = null,
                // A mouse held on the line; the remote's held OK is taken above.
                onLongClick = { if (poster != null) onShowPoster(poster) else onMenu?.invoke() },
            ) { onPick(line) }
            .padding(horizontal = 16.mpx)
            .then(if (tv.own.owntv.ui.theme.MotionPrefs.smooth) Modifier.animateContentSize() else Modifier),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = fittedRow(LINE_H.mpx)),
            horizontalArrangement = Arrangement.spacedBy(18.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                formatTime(line.startMs), style = stageText(LINE_TEXT, 600).copy(fontFeatureSettings = "tnum"), color = ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                // As wide as the time is at this font: "10:30 PM" at a large one was cut.
                modifier = Modifier.widthIn(min = TIME_W.mpx),
            )
            Text(
                line.title, style = stageText(LINE_TEXT, if (onAir) 700 else 500), color = ink,
                maxLines = 1, overflow = tv.own.owntv.ui.components.marqueeOverflow(focused),
                modifier = Modifier.weight(1f).focusMarquee(focused),
            )
            if (line.archive != null) OwnTVIcon(OwnTVIcon.REWIND, ink, Modifier.size(textIcon(20.mpx)))
            if (reminded) OwnTVIcon(OwnTVIcon.BELL, ink, Modifier.size(textIcon(20.mpx)))
            if (onAir) {
                tv.own.owntv.ui.stage.StageLiveTag(stringResource(R.string.player_live), LIVE_TEXT)
            }
        }
        if (about != null || (focused && posterUrl != null)) {
            // The same poster layout as every card: the text round the poster, to its end, never "…".
            val soft = c.focusInk.copy(alpha = 0.78f)
            if (posterUrl != null) {
                tv.own.owntv.features.shell.components.aroundPoster(
                    posterW = POSTER_W, title = null, fullAbout = about.orEmpty(), ink = c.focusInk, soft = soft,
                    modifier = Modifier.padding(bottom = 14.mpx),
                ) { tv.own.owntv.ui.components.programmePoster(posterUrl, POSTER_W.mpx) }
            } else if (about != null) {
                tv.own.owntv.ui.components.wholeText(
                    about, stageText(ABOUT_TEXT, 500), soft, lines = 0..ABOUT_LINES,
                    modifier = Modifier.padding(bottom = 14.mpx),
                )
            }
        }
    }
}

/** What the guide has on now and later, as programmes: the archive's hours end where it begins. */
private fun guideRows(guide: EpgNowNext?, ch: ChannelEntity, now: Long): List<EpgProgrammeEntity> =
    guide?.let { g -> listOfNotNull(g.now, g.next) + g.upcoming }.orEmpty().filter { it.stopMs > now }.map {
        EpgProgrammeEntity(
            sourceId = ch.sourceId, epgChannelId = "", startMs = it.startMs, stopMs = it.stopMs, title = it.title,
        )
    }

/** The archive's aired programmes and the guide's coming ones, in time order, a heading at each new day. */
private fun sideItems(guide: EpgNowNext?, aired: List<EpgProgrammeEntity>, now: Long): List<SideItem> {
    val past = aired.filter { it.stopMs <= now }.sortedBy { it.startMs }.takeLast(AIRED_MAX)
        .map { SideLine(it.startMs, it.stopMs, it.title, it.description, it) }
    val coming = guide?.let { g -> listOfNotNull(g.previous, g.now, g.next) + g.upcoming }.orEmpty()
        .filter { past.isEmpty() || it.stopMs > now }
        .map { SideLine(it.startMs, it.stopMs, it.title, it.description, null) }
    val lines = (past + coming).distinctBy { it.startMs }.sortedBy { it.startMs }
    val out = mutableListOf<SideItem>()
    var day = Long.MIN_VALUE
    lines.forEach { l ->
        val d = dayOf(l.startMs)
        if (d != day) { out += SideItem.Day(d); day = d }
        out += SideItem.Line(l)
    }
    return out
}

/** Local midnight of the day [ms] falls in. */
private fun dayOf(ms: Long): Long = java.util.Calendar.getInstance().run {
    timeInMillis = ms
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    timeInMillis
}

/** "Today", "Yesterday", "Tomorrow", or the day itself. */
@Composable
private fun dayName(day: Long, now: Long, formatDay: (Long) -> String): String {
    val today = dayOf(now)
    return when (day) {
        today -> stringResource(R.string.content_epg_today)
        dayOf(today - HALF_DAY_MS) -> stringResource(R.string.content_epg_yesterday)
        dayOf(today + DAY_MS + HALF_DAY_MS) -> stringResource(R.string.content_epg_tomorrow)
        else -> formatDay(day)
    }
}

private const val CLOCK_STEP_MS = 30_000L
private const val REMINDER_NOTICE_MS = 2_500L
private const val DAY_MS = 86_400_000L
private const val HALF_DAY_MS = DAY_MS / 2
private const val AIRED_MAX = 3000
private const val SIDE_INSET = 28
private const val DAY_TEXT = 20

/** The focused line has opened by then (its size runs for about this long). */
private const val OPEN_MS = 350L

private const val LINE_H = 56

/** The channel over its programme: from the screen's top, its own height and the gap under it. */
private const val HEAD_TOP = 36
private const val HEAD_H = 54
private const val HEAD_GAP = 18

/** How far from the top of its programme the line on air stands: in a [room] this high, with every [row] alike. */
internal fun onAirPlace(room: Int, row: Int): Int = ((room / row - 1) / 2).coerceAtLeast(0) * row

private const val LINE_TEXT = 22
private const val TIME_W = 96
private const val LIVE_TEXT = 14
private const val ABOUT_TEXT = 18
private const val ABOUT_LINES = 8
private const val POSTER_W = 84
private const val POSTER_SETTLE_MS = 400L
private const val DAYS_W = 150
private const val DAYS_TOP = 130
private const val DAY_CELL_H = 70
private const val DAYS_FADE = 36
private const val EMPTY_ICON = 84
private const val EMPTY_LIFT = 80
private const val FOCUS_TRIES = 12
private const val FOCUS_RETRY_MS = 50L

/** A weekday that would not fit the column: its first letters and a dot ("Понед."). Capitalised. */
private fun shortDay(name: String): String {
    val n = name.replaceFirstChar { it.titlecase() }
    return if (n.length > DAY_NAME_MAX) n.take(DAY_NAME_CUT) + "." else n
}

private const val DAY_NAME_MAX = 8
private const val DAY_NAME_CUT = 5
private const val DAY_NAME_TEXT = 19
private const val DAY_DATE_TEXT = 15
