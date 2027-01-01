@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.LocalPlatformContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.epg.EpgUiState
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.epg.GuideActions
import tv.own.owntv.features.epg.GuideChannelPainter
import tv.own.owntv.features.epg.GuideClock
import tv.own.owntv.features.epg.GuideColumns
import tv.own.owntv.features.epg.GuideGrid
import tv.own.owntv.features.epg.GuideGridState
import tv.own.owntv.features.epg.GuideHours
import tv.own.owntv.features.epg.GuideKeys
import tv.own.owntv.features.epg.GuideLogos
import tv.own.owntv.features.epg.GuideNowLine
import tv.own.owntv.features.epg.GuideReading
import tv.own.owntv.features.epg.GuideRowPainter
import tv.own.owntv.features.epg.GuideRows
import tv.own.owntv.features.epg.GuideRuler
import tv.own.owntv.features.epg.GuideRunningLines
import tv.own.owntv.features.epg.GuideSpeech
import tv.own.owntv.features.epg.GuideTilePainter
import tv.own.owntv.features.epg.guideMarks
import tv.own.owntv.features.epg.rememberGuideLook
import tv.own.owntv.features.epg.rememberGuidePlaces
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.roomFor
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.fontGrowth
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp

/** The grid is drawn for a TV: this much larger, its rows are as high as a finger needs. */
private const val FINGER = 1.3f
private const val NAMES_FROM = 600f
private const val MS_PER_MIN = 60_000f
private const val BEFORE_NOW_MS = 30 * 60_000L
private val PerMinute = 4.2.mpx
private val LogoColumn = 72.dp

/** The day stands over the logos on one line, in large type too. */
private const val WIDEST_DAY = 1.6f
private val NameColumn = 216.dp

/** The hours on screen: kept as a time, so a guide read anew for other days stays where it was. */
@Stable
internal class PhoneHours(now: Long) {
    var from by mutableLongStateOf(now - BEFORE_NOW_MS)
        private set
    private var start = 0L
    private var end = Long.MAX_VALUE
    private var perMs = 1f

    fun measure(start: Long, end: Long, width: Float, perMin: Float) {
        perMs = perMin / MS_PER_MIN
        this.start = start
        this.end = (end - (width / perMs).toLong()).coerceAtLeast(start)
        goTo(from)
    }

    fun goTo(time: Long) {
        from = time.coerceIn(start, end)
    }

    /** By a finger: says how much of [by] the hours could go. */
    fun drag(by: Float): Float {
        val was = from
        goTo(was - (by / perMs).toLong())
        return if (from == was) 0f else by
    }

    fun px(time: Long): Float = (time - from) * perMs
}

/** The channels by the hours: the TV's grid under a finger. */
@Composable
internal fun MobileGuide(playback: MobilePlayback, onProgramme: (ChannelEntity) -> Unit, modifier: Modifier = Modifier) {
    val epg: EpgViewModel = koinViewModel()
    val key by playback.models.live.selectedKey.collectAsStateWithLifecycle()
    val state by epg.state.collectAsStateWithLifecycle()
    LaunchedEffect(epg, key) { epg.setCategoryFilter(key) }
    LaunchedEffect(epg) { epg.load() }
    when {
        state.channels.isNotEmpty() -> GuidePage(state, epg, playback, onProgramme, modifier)
        state.loading -> MobileLoading(modifier)
        else -> MobileEmpty(stringResource(R.string.content_epg_no_guide), MobileArt.GUIDE, modifier)
    }
}

@Composable
private fun GuidePage(
    state: EpgUiState,
    epg: EpgViewModel,
    playback: MobilePlayback,
    onProgramme: (ChannelEntity) -> Unit,
    modifier: Modifier,
) = BoxWithConstraints(modifier.fillMaxSize()) {
    val isNamed = maxWidth.value >= NAMES_FROM
    val label = if (isNamed) NameColumn else LogoColumn * LocalDensity.current.fontScale.coerceIn(1f, WIDEST_DAY)
    val now = rememberMinute()
    val hours = remember { PhoneHours(now) }
    var details by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null) }
    var menuFor by remember { mutableStateOf<ChannelEntity?>(null) }
    val timeline = maxWidth - label
    val usual = LocalDensity.current
    val density = remember(usual) { Density(usual.density * FINGER, usual.fontScale) }
    val perMin = with(density) { PerMinute.toPx() }
    val wide = with(usual) { timeline.toPx() }
    SideEffect { hours.measure(state.windowStart, state.windowEnd, wide, perMin) }
    val sideways = rememberScrollableState(hours::drag)
    Column(Modifier.fillMaxSize().scrollable(sideways, Orientation.Horizontal)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DayButton(state, hours, now, Modifier.width(label))
            CompositionLocalProvider(LocalDensity provides density) {
                GuideRuler(
                    state.windowStart, state.windowEnd, now, { -hours.px(state.windowStart).toInt() },
                    Modifier.width(timeline / FINGER).height(roomFor(32.mpx, 17.mpxSp)), PerMinute, isOverDay = false,
                )
            }
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalDensity provides density) {
                val columns = GuideColumns(label / FINGER, timeline / FINGER, 0.dp, fontGrowth(), isLogoOnly = !isNamed)
                GuideRowsHere(
                    state, epg, columns, hours, now, perMin,
                    GuideTaps(
                        playing = { playback.models.live.previewChannel.value?.id },
                        onChannel = { playback.channel(it, state.channels) },
                        onProgramme = { channel, programme -> details = channel to programme },
                        onMenu = { menuFor = it },
                    ),
                )
                if (now in state.windowStart..state.windowEnd) {
                    GuideNowLine({ hours.px(now) }, Modifier.padding(start = columns.label).width(columns.hours))
                }
            }
        }
    }
    details?.let { (channel, programme) -> MobileProgrammeSheet(channel, programme, epg, playback) { details = null } }
    menuFor?.let { MobileChannelMenu(it, playback, onProgramme) { menuFor = null } }
}

private class GuideTaps(
    val playing: () -> Long?,
    val onChannel: (ChannelEntity) -> Unit,
    val onProgramme: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    val onMenu: (ChannelEntity) -> Unit,
)

@Suppress("LongParameterList")
@Composable
private fun GuideRowsHere(
    state: EpgUiState,
    epg: EpgViewModel,
    columns: GuideColumns,
    hours: PhoneHours,
    now: Long,
    perMin: Float,
    taps: GuideTaps,
) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val grid = remember { GuideGridState().also { it.setTime(now) } }
    val logos = remember(context) { GuideLogos(context, scope) { grid.refresh() } }
    val rows = remember(state.channels, state.windowStart, state.windowEnd, logos) {
        GuideRows(
            state.channels, state.windowStart, state.windowEnd,
            programmes = epg::guideRow, logo = { logos.of(it.displayLogoUrl) },
        )
    }
    SideEffect { grid.show(rows) }
    // Opened at the channel that plays.
    LaunchedEffect(Unit) {
        val playing = taps.playing() ?: return@LaunchedEffect
        state.channels.indexOfFirst { it.id == playing }.takeIf { it > 0 }?.let { grid.move(it) }
    }
    val reminders by epg.reminderRows.collectAsStateWithLifecycle()
    val recordings by epg.recordingRows.collectAsStateWithLifecycle()
    val marks = remember(reminders, recordings) { guideMarks(recordings, reminders) }
    val look = rememberGuideLook(columns)
    val places = rememberGuidePlaces(columns)
    val drawn = remember(state.windowStart, state.windowEnd, now, perMin) {
        GuideHours(state.windowStart, state.windowEnd, now, perMin) { -hours.px(state.windowStart).toInt() }
    }
    val clock = remember { GuideClock() }
    val painter = remember(look, places, drawn, marks) {
        val channels = GuideChannelPainter(look, places, { _, _ -> "" }, clock)
        GuideRowPainter(places, channels, GuideTilePainter(look, drawn, marks, clock), clock)
    }
    val keys = remember { GuideKeys(grid) }
    SideEffect {
        keys.places = places
        keys.hours = drawn
        keys.actions = GuideActions(
            isInside = { true }, onEnter = {}, onRow = {}, onTime = grid::setTime,
            onOk = { channel, programme ->
                if (programme == null) taps.onChannel(channel) else taps.onProgramme(channel, programme)
            },
            onMenu = { channel, _ -> taps.onMenu(channel) },
            onChannel = { channel, isHeld -> if (isHeld) taps.onMenu(channel) else taps.onChannel(channel) },
        )
    }
    GuideReading(grid, epg, logos)
    GuideRunningLines(grid, clock)
    GuideSpeech(grid)
    GuideGrid(grid, painter, keys, remember { FocusRequester() }, Modifier.fillMaxSize())
}

/** The day on screen; its list goes to another one at the same hour, or back to what is on now. */
@Composable
private fun DayButton(state: EpgUiState, hours: PhoneHours, now: Long, modifier: Modifier) {
    val zone = remember { ZoneId.systemDefault() }
    val today = remember(now) { dayOf(now, zone) }
    val day by remember(zone) { derivedStateOf { dayOf(hours.from, zone) } }
    var open by remember { mutableStateOf(false) }
    Row(
        modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = felt { open = true }).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            dayLabel(day, today, zone), Modifier.weight(1f, fill = false), StageColors.Text, style = MobileType.Label,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        OwnTVIcon(OwnTVIcon.CHEVRON_DOWN, StageColors.Muted, Modifier.padding(start = 2.dp).size(14.dp))
    }
    if (!open) return
    val days = remember(state.windowStart, state.windowEnd, zone) { daysOf(state.windowStart, state.windowEnd, zone) }
    MobileChoiceSheet(
        stringResource(R.string.content_epg_title), days.map { it to dayLabel(it, today, zone) }, day,
        onPick = { hours.goTo(if (it == today) now - BEFORE_NOW_MS else sameHour(hours.from, it, zone)) },
        onDismiss = { open = false },
    )
}

private fun dayOf(time: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

/** Every day the guide has hours of. */
internal fun daysOf(start: Long, end: Long, zone: ZoneId): List<LocalDate> {
    val last = dayOf((end - 1).coerceAtLeast(start), zone)
    return generateSequence(dayOf(start, zone)) { it.plusDays(1) }.takeWhile { it <= last }.toList()
}

internal fun sameHour(time: Long, day: LocalDate, zone: ZoneId): Long =
    Instant.ofEpochMilli(time).atZone(zone).with(day).toInstant().toEpochMilli()
