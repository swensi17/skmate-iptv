@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.Neighbour
import tv.own.owntv.features.mobile.kit.SwipePages
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.StageColors

/** A channel's guide by days: the archive behind, what is on, what comes. */
@Composable
internal fun MobileProgramme(channel: ChannelEntity, playback: MobilePlayback, modifier: Modifier = Modifier) {
    val epg: EpgViewModel = koinViewModel()
    val zone = remember { ZoneId.systemDefault() }
    val days by produceState<List<ProgrammeDay>?>(null, channel.id) {
        value = null
        val archive = playback.models.live.catchupProgrammes(channel)
        if (archive.isNotEmpty()) value = programmeDays(archive, emptyList(), zone)
        // The guide's window is set by its first load; asked earlier, it answers for no time at all.
        if (epg.state.value.windowEnd == 0L) epg.load()
        epg.state.first { it.windowEnd > 0L || !it.loading }
        value = programmeDays(archive, epg.programmesFor(channel), zone)
    }
    val loaded = days
    val edges = LocalSwipeEdges.current
    when {
        loaded.isNullOrEmpty() -> SwipePages(edges.before, edges.after, modifier) {
            if (loaded == null) MobileLoading() else MobileEmpty(stringResource(R.string.content_no_guide), MobileArt.GUIDE)
        }
        else -> ProgrammeList(channel, loaded, epg, playback, zone, modifier)
    }
}

@Composable
private fun ProgrammeList(
    channel: ChannelEntity,
    days: List<ProgrammeDay>,
    epg: EpgViewModel,
    playback: MobilePlayback,
    zone: ZoneId,
    modifier: Modifier,
) {
    val now = rememberMinute()
    val today = remember(now) { LocalDate.now(zone) }
    var date by remember(channel.id) { mutableStateOf(days[days.openingDay(today)].date) }
    val day = days.firstOrNull { it.date == date } ?: days[days.openingDay(today)]
    var details by remember { mutableStateOf<EpgProgrammeEntity?>(null) }
    Column(modifier.fillMaxSize()) {
        if (days.size > 1) DayStrip(days, day.date, today, zone) { date = it }
        val at = days.indexOf(day)
        val edges = LocalSwipeEdges.current
        SwipePages(
            days.getOrNull(at - 1)?.let { Neighbour(dayLabel(it.date, today, zone)) { date = it.date } } ?: edges.before,
            days.getOrNull(at + 1)?.let { Neighbour(dayLabel(it.date, today, zone)) { date = it.date } } ?: edges.after,
            Modifier.weight(1f),
        ) { ProgrammeRows(channel, day, now, epg) { details = it } }
    }
    details?.let { MobileProgrammeSheet(channel, it, epg, playback, onDismiss = { details = null }) }
}

@Composable
private fun dayLabel(date: LocalDate, today: LocalDate, zone: ZoneId): String {
    val format = rememberBestDateFormatter("EEEd")
    return when (date) {
        today -> stringResource(R.string.content_epg_today)
        today.minusDays(1) -> stringResource(R.string.content_epg_yesterday)
        today.plusDays(1) -> stringResource(R.string.content_epg_tomorrow)
        else -> format(date.atStartOfDay(zone).toInstant().toEpochMilli())
    }
}

@Composable
private fun DayStrip(days: List<ProgrammeDay>, chosen: LocalDate, today: LocalDate, zone: ZoneId, onPick: (LocalDate) -> Unit) {
    val at = days.indexOfFirst { it.date == chosen }.coerceAtLeast(0)
    val row = rememberLazyListState((at - 1).coerceAtLeast(0))
    // A day reached by a swipe is brought into sight, one picked by its chip already is.
    LaunchedEffect(at) { if (row.layoutInfo.visibleItemsInfo.isNotEmpty()) row.animateScrollToItem((at - 1).coerceAtLeast(0)) }
    MobileStrip(
        state = row,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(days, key = { it.date.toEpochDay() }) { day ->
            MobileChip(dayLabel(day.date, today, zone), day.date == chosen, { onPick(day.date) })
        }
    }
}

@Composable
private fun ProgrammeRows(channel: ChannelEntity, day: ProgrammeDay, now: Long, epg: EpgViewModel, onOpen: (EpgProgrammeEntity) -> Unit) {
    val start = remember(day.date, day.programmes.size) { mutableIntStateOf(day.programmes.openingRow(System.currentTimeMillis())) }
    val state = remember(day.date, day.programmes.size) { androidx.compose.foundation.lazy.LazyListState((start.intValue - 1).coerceAtLeast(0)) }
    val time = rememberSystemTimeFormatter()
    // Read so that a reminder or a recording set in the sheet shows on its row at once.
    val reminders by epg.reminderRows.collectAsStateWithLifecycle()
    val recordings by epg.recordingRows.collectAsStateWithLifecycle()
    MobileList(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        itemsIndexed(day.programmes, key = { _, p -> p.startMs }) { _, p ->
            val marks = remember(p, reminders, recordings) {
                (epg.reminderFor(channel, p) != null) to (epg.recordingFor(channel, p) != null)
            }
            ProgrammeRow(p, time(p.startMs), now, archive = epg.canCatchup(channel, p, now), marks.first, marks.second) { onOpen(p) }
        }
    }
}

@Composable
private fun ProgrammeRow(
    programme: EpgProgrammeEntity,
    time: String,
    now: Long,
    archive: Boolean,
    reminded: Boolean,
    recorded: Boolean,
    onClick: () -> Unit,
) {
    val onAir = programme.startMs <= now && programme.stopMs > now
    val past = programme.stopMs <= now
    val accent = mobileAccent
    val ink = when {
        onAir -> accent
        past && !archive -> StageColors.Dim
        else -> StageColors.Text
    }
    Row(
        Modifier.wholeRow().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
            .then(if (onAir) Modifier.background(accent.copy(alpha = 0.12f)) else Modifier)
            .clickable(onClick = felt(action = onClick)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, style = MobileType.Line, color = if (onAir) accent else StageColors.Muted, modifier = Modifier.widthIn(min = 52.dp).padding(end = 8.dp))
        Column(Modifier.weight(1f)) {
            Text(programme.title, style = MobileType.Body, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (onAir) MobileProgress(programmeShare(programme.startMs, programme.stopMs, now), Modifier.padding(top = 6.dp))
        }
        if (reminded) OwnTVIcon(OwnTVIcon.BELL, accent, Modifier.padding(start = 8.dp).size(18.dp))
        if (recorded) OwnTVIcon(OwnTVIcon.REC, StageColors.Danger, Modifier.padding(start = 8.dp).size(18.dp), filled = true)
        if (archive) OwnTVIcon(OwnTVIcon.CATCHUP, StageColors.Muted, Modifier.padding(start = 8.dp).size(18.dp))
    }
}
