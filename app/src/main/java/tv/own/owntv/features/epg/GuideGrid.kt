package tv.own.owntv.features.epg

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.shownByList

/** What the keys and the finger do in the grid, beside moving its cursor from row to row. */
@Suppress("LongParameterList")
internal class GuideActions(
    /** Inside a row ◀ ▶ go through its programmes; outside ▶ and OK go in. */
    val isInside: () -> Boolean,
    val onEnter: () -> Unit,
    /** The cursor came to a row. */
    val onRow: () -> Unit,
    val onTime: (Long) -> Unit,
    val onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    val onMenu: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    /** A finger on the channel itself, and whether it was held. */
    val onChannel: (ChannelEntity, Boolean) -> Unit = { _, _ -> },
)

/**
 * The rows of the guide: the channels and their programmes. A row is a place that is drawn, not a tree of parts: on a
 * weak box composing a new row for every step of a held key took longer than the step itself. There are as many places
 * as fit on screen, each a layer of its own, so a step moves layers and draws anew only the rows it changes.
 */
@Suppress("FunctionNaming")
@Composable
internal fun GuideGrid(
    state: GuideGridState,
    painter: GuideRowPainter,
    keys: GuideKeys,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollableState { -state.drag(-it) }
    LaunchedEffect(state) {
        // Counted from the last step, not from the last new row: on a slow box steps come a few hundred ms apart.
        snapshotFlow { Triple(state.focused, state.cursor, state.top).takeIf { state.need.isHeld } }.collectLatest {
            if (it == null) return@collectLatest
            delay(HOLD_OVER_MS)
            state.rest()
        }
    }
    LaunchedEffect(scroll, state) {
        snapshotFlow { scroll.isScrollInProgress }.drop(1).collect { if (!it) state.settle() }
    }
    BoxWithConstraints(
        modifier
            .shownByList()
            .focusRequester(focus)
            .onFocusChanged { state.onFocus(it.isFocused); if (it.isFocused) keys.actions.onRow() }
            .onPreviewKeyEvent(keys::on)
            .focusable()
            // After the focus: it brings a focus part of its own, which never has the cursor.
            .scrollable(scroll, Orientation.Vertical)
            .semantics {
                contentDescription = state.spoken
                liveRegion = LiveRegionMode.Polite
                onClick { keys.press(isHeld = false) }
                onLongClick { keys.press(isHeld = true) }
            }
            .guidePointer(
                onPick = { keys.onPress(it, focus, isHeld = false) },
                onHold = { keys.onPress(it, focus, isHeld = true) },
            )
            // Between two rows, held by a finger, nothing stands out above or below; to the sides nothing is cut.
            .drawWithContent {
                clipRect(-size.width, 0f, size.width * 2, size.height) { this@drawWithContent.drawContent() }
            },
    ) {
        val usual = guideRowHeight()
        val measure = with(LocalDensity.current) {
            val view = constraints.maxHeight
            val gap = GuideGridDefaults.RowGap.roundToPx()
            GuideMeasure(view, fittedRow(view, usual.roundToPx(), gap, fewest = 1), gap)
        }
        val slots = remember(measure.places) { List(measure.places) { GuideSlot() } }
        SideEffect { state.place(slots, measure) }
        val height = with(LocalDensity.current) { measure.row.toDp() }
        slots.forEach { GuidePlace(it, state, painter, height) }
    }
    DisposableEffect(state) { onDispose { state.onFocus(false) } }
}

@Suppress("FunctionNaming")
@Composable
private fun GuidePlace(slot: GuideSlot, state: GuideGridState, painter: GuideRowPainter, height: Dp) {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                alpha = if (slot.row == NO_ROW) 0f else 1f
                translationY = slot.row * state.stride - state.top
            }
            .drawBehind { with(painter) { row(slot) } }
            .semantics { if (slot.spoken.isNotEmpty()) contentDescription = slot.spoken },
    )
}

/**
 * The remote in the grid. ▲ ▼ go from channel to channel; ◀ ▶ through the programmes once inside the row; OK
 * watches or goes in, held or ☰ opens the menu. The timeline runs left to right in every language.
 */
internal class GuideKeys(private val state: GuideGridState) {
    lateinit var places: GuidePlaces
    lateinit var hours: GuideHours
    lateinit var actions: GuideActions
    private var isOkDown = false

    private val picked: EpgProgrammeEntity? get() = programmeAt(state.programmes, state.cursor)

    fun on(event: KeyEvent): Boolean {
        val isDown = event.type == KeyEventType.KeyDown
        return when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                ok(isDown, event.nativeKeyEvent.repeatCount)
                true
            }
            Key.Menu -> {
                if (isDown) state.channel?.let { actions.onMenu(it, picked) }
                true
            }
            // Outside a row the side of the menu is the groups' ([groupsKey]), the other goes in.
            Key.DirectionLeft, Key.DirectionRight -> {
                val isOurs = actions.isInside() || event.sideKey == Key.DirectionRight
                if (isOurs) sideways(event, isDown)
                isOurs
            }
            Key.DirectionUp -> upOrDown(event, isDown, by = -1)
            Key.DirectionDown -> upOrDown(event, isDown, by = 1)
            else -> false
        }
    }

    private fun ok(isDown: Boolean, repeat: Int) {
        val channel = state.channel ?: return
        when {
            isDown && repeat == 0 -> isOkDown = true
            !isOkDown -> Unit
            isDown -> actions.onMenu(channel, picked)
            actions.isInside() -> actions.onOk(channel, picked)
            else -> actions.onEnter()
        }
        if (!isDown || repeat > 0) isOkDown = false
    }

    private fun sideways(event: KeyEvent, isDown: Boolean) {
        when {
            !isDown -> state.rest()
            !actions.isInside() -> actions.onEnter()
            else -> {
                val dir = if (event.key == Key.DirectionLeft) -1 else 1
                val rows = state.rows
                val programmes = state.programmes.orEmpty()
                val was = state.cursor
                actions.onTime(cursorStep(programmes, was, dir, rows.windowStart, rows.windowEnd))
                if (event.nativeKeyEvent.repeatCount > 0 && state.cursor != was) state.hold()
            }
        }
    }

    /** False from the first row up: the focus goes to what stands over the grid. */
    private fun upOrDown(event: KeyEvent, isDown: Boolean, by: Int): Boolean {
        val to = state.focused + by
        if (isDown && to < 0) return false
        if (!isDown) {
            state.rest()
        } else if (to < state.rows.channels.size) {
            state.move(to, isHeld = event.nativeKeyEvent.repeatCount > 0)
            actions.onRow()
        }
        return true
    }

    /** A mouse, an air remote or a finger: the programme under it as OK on it does, held as its menu. */
    fun onPress(at: Offset, focus: FocusRequester, isHeld: Boolean) {
        val x = at.x - places.hours
        val row = state.rowAt(at.y)
        if (row == null) return
        if (x < 0f || x > places.hoursWidth) {
            actions.onChannel(state.rows.channels[row], isHeld)
            return
        }
        focus.requestFocus()
        state.move(row)
        actions.onRow()
        actions.onTime(hours.time(x))
        press(isHeld)
    }

    /** The programme under the cursor. */
    fun press(isHeld: Boolean): Boolean {
        val channel = state.channel ?: return false
        if (isHeld) actions.onMenu(channel, picked) else actions.onOk(channel, picked)
        return true
    }
}

/**
 * Reads what the rows on screen need, the nearest first and then a screen further on. Under a held key one row is read
 * at a time and no logos; the rest comes at once where the list stops.
 */
@Suppress("FunctionNaming")
@Composable
internal fun GuideReading(state: GuideGridState, vm: EpgViewModel, logos: GuideLogos) {
    LaunchedEffect(state, vm) { vm.rowsRead.collect { state.refresh() } }
    LaunchedEffect(state, vm) { vm.cacheRevision.drop(1).collect { state.askAgain() } }
    LaunchedEffect(state, vm, logos) {
        snapshotFlow { state.need }.collectLatest { need ->
            val rows = state.rows.channels.needed(need)
            vm.wantRows(rows, if (need.isHeld) 1 else READ_AT_ONCE)
            logos.want(if (need.isHeld) emptyList() else rows.mapNotNull { it.displayLogoUrl })
        }
    }
}

/** The rows on screen, from the end the list goes to, and [READ_AHEAD] more that way. */
internal fun <T> List<T>.needed(need: GuideNeed): List<T> {
    fun part(from: Int, to: Int) = if (from > to) emptyList() else subList(from, to + 1)
    val first = need.first.coerceAtLeast(0)
    val last = need.last.coerceAtMost(lastIndex)
    return if (need.isDown) {
        part(first, last).asReversed() + part(last + 1, (last + READ_AHEAD).coerceAtMost(lastIndex))
    } else {
        part(first, last) + part((first - READ_AHEAD).coerceAtLeast(0), first - 1).asReversed()
    }
}

/** Tells a screen reader where the cursor is once it rests, and not every row a held key passes. */
@Suppress("FunctionNaming")
@Composable
internal fun GuideSpeech(state: GuideGridState) {
    val none = stringResource(R.string.content_epg_no_programme)
    LaunchedEffect(state, none) {
        snapshotFlow { state.resting() to state.need }.collectLatest { (_, need) ->
            if (need.isHeld) return@collectLatest
            delay(SPEAK_AFTER_MS)
            state.speak(none)
        }
    }
}

/** Runs the long lines under the cursor while it rests; with none of them no frame is asked for. */
@Suppress("FunctionNaming")
@Composable
internal fun GuideRunningLines(state: GuideGridState, clock: GuideClock) {
    LaunchedEffect(state, clock) {
        snapshotFlow { state.resting() }.collectLatest { rest ->
            clock.ms = 0L
            if (!rest.hasFocus) return@collectLatest
            delay(RUN_AFTER_MS)
            val start = withFrameMillis { it }
            while (clock.isLong) withFrameMillis { clock.ms = RUN_AFTER_MS + it - start }
        }
    }
}

/** A key is taken for let go this long after its last repeat, should its release go to another window. */
private const val HOLD_OVER_MS = 600L
private const val READ_AT_ONCE = 4
private const val SPEAK_AFTER_MS = 200L

/** Roughly a screen's worth on a television. */
private const val READ_AHEAD = 10
