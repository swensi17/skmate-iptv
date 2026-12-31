package tv.own.owntv.features.epg

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import kotlin.math.ceil
import kotlin.math.roundToInt
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.ui.components.LogoPicture
import tv.own.owntv.ui.components.PageView
import tv.own.owntv.ui.components.firstAfter

/** The cursor of a row the focus is not in. */
internal const val NO_CURSOR = -1L

/** A place on screen with nothing in it. */
internal const val NO_ROW = -1

/**
 * One of the few places for a row on screen. A step of the list gives the place that went out at one end the row that
 * comes in at the other; the rest keep theirs and are not drawn anew, only moved.
 */
@Stable
internal class GuideSlot {
    var row by mutableIntStateOf(NO_ROW)
    var channel by mutableStateOf<ChannelEntity?>(null, referentialEqualityPolicy())
    var name by mutableStateOf("")

    /** The time under the cursor, [NO_CURSOR] while the focus is in another row. */
    var cursor by mutableLongStateOf(NO_CURSOR)

    /** Null while they are read. */
    var cells by mutableStateOf<GuideCells?>(null, referentialEqualityPolicy())

    /** Null while it is on its way. */
    var logo by mutableStateOf<LogoPicture?>(null, referentialEqualityPolicy())

    /** What a screen reader says of the row; follows the list only where it stops. */
    var spoken by mutableStateOf("")
}

/** What the grid shows, as the screen gives it. */
internal class GuideRows(
    val channels: List<ChannelEntity> = emptyList(),
    val windowStart: Long = 0L,
    val windowEnd: Long = 0L,
    val name: (ChannelEntity) -> String = { it.name },
    val programmes: (ChannelEntity) -> List<EpgProgrammeEntity>? = { null },
    val logo: (ChannelEntity) -> LogoPicture? = { null },
)

/** The rows on screen and which way the list goes; [asked] grows when the same ones are to be read again. */
internal data class GuideNeed(
    val first: Int = 0,
    val last: Int = NO_ROW,
    val isDown: Boolean = true,
    val isHeld: Boolean = false,
    val asked: Int = 0,
)

/**
 * The rows of the guide: which are on screen, where the cursor is and what each place shows. The whole grid is one
 * focus target, so the focus cannot be lost while the rows go by, and a step costs a few numbers and the drawing of the
 * two or three rows it changes: nothing is composed or laid out for it.
 */
@Suppress("TooManyFunctions")
@Stable
internal class GuideGridState {
    var rows by mutableStateOf(GuideRows(), referentialEqualityPolicy())
        private set
    var slots by mutableStateOf<List<GuideSlot>>(emptyList(), referentialEqualityPolicy())
        private set
    private var measure by mutableStateOf(GuideMeasure())
    private var focusedId: Long? = null

    var focused by mutableIntStateOf(0)
        private set
    var cursor by mutableLongStateOf(0L)
    var hasFocus by mutableStateOf(false)

    /** How far the rows are scrolled, in pixels. */
    var top by mutableFloatStateOf(0f)
        private set
    var need by mutableStateOf(GuideNeed())
        private set

    /** The row under the cursor in words: the grid has the focus, so a screen reader says it for the grid. */
    var spoken by mutableStateOf("")
        private set

    val stride: Int get() = measure.stride

    val channel: ChannelEntity? get() = rows.channels.getOrNull(focused)

    /** Programmes of the row with the cursor, as far as they are read. */
    val programmes: List<EpgProgrammeEntity>? get() = slotOf(focused)?.cells?.programmes

    fun slotOf(row: Int): GuideSlot? =
        slots.getOrNull(if (slots.isEmpty()) 0 else row.mod(slots.size))?.takeIf { it.row == row }

    /** A new list or new hours: the cursor stays on its channel, and that at its height. */
    fun show(rows: GuideRows) {
        val was = this.rows
        if (rows === was) return
        this.rows = rows
        if (rows.channels !== was.channels) {
            val at = focusedId?.let { id -> rows.channels.indexOfFirst { it.id == id } } ?: NO_ROW
            val to = if (at >= 0) at else focused.coerceIn(0, rows.channels.lastIndex.coerceAtLeast(0))
            top = measure.topFor(to, top + (to - focused) * stride, rows.channels.size)
            focused = to
        }
        fillAnew()
        val isElsewhen = rows.windowStart != was.windowStart || rows.windowEnd != was.windowEnd
        if (rows.channels !== was.channels || isElsewhen) askAgain()
    }

    /** The places the grid has room for, and how large they are. */
    fun place(slots: List<GuideSlot>, measure: GuideMeasure) {
        if (slots === this.slots && measure == this.measure) return
        this.slots = slots
        this.measure = measure
        top = measure.topFor(focused, top, rows.channels.size)
        fillAnew()
    }

    /** The cursor goes to [row], and the list as far as needed for it. */
    fun move(row: Int, isHeld: Boolean = false) {
        if (rows.channels.isEmpty()) return
        val to = row.coerceIn(0, rows.channels.lastIndex)
        val from = top
        focused = to
        focusedId = rows.channels[to].id
        top = measure.topFor(to, top, rows.channels.size)
        fill()
        need = need.copy(isHeld = isHeld, isDown = if (top == from) need.isDown else top > from)
    }

    /** A page on: the cursor stays at the same height of the screen. */
    fun page(row: Int) {
        top = view().firstAfter(focused, row) * stride.toFloat()
        move(row)
    }

    /** From the first row on. */
    fun toStart() {
        top = 0f
        move(0)
    }

    /** By a finger or a wheel. Says how much of [by] the list could go. */
    fun drag(by: Float): Float {
        val was = top
        top = (top + by).coerceIn(0f, measure.last(rows.channels.size))
        if (top != was) {
            fill()
            need = need.copy(isHeld = true, isDown = top > was)
        }
        return top - was
    }

    /** Let go: rows stand whole. */
    fun settle() {
        val whole = if (stride > 0) (top / stride).roundToInt() * stride.toFloat() else top
        if (whole != top) {
            top = whole.coerceAtMost(measure.last(rows.channels.size))
            fill()
        }
        rest()
    }

    /** The key is let go or the finger stands: what was put off is read now. */
    fun rest() {
        need = need.copy(isHeld = false)
    }

    fun setTime(time: Long) {
        cursor = time
        mark()
    }

    /** A held key goes along the row: the rows are the same, and nothing more is read or shown than on the way down. */
    fun hold() {
        need = need.copy(isHeld = true)
    }

    fun onFocus(has: Boolean) {
        hasFocus = has
        mark()
        if (!has) rest()
    }

    /** Programmes or logos have come. What is shown stays until there is something in its place. */
    fun refresh() {
        slots.forEach { slot ->
            val channel = slot.channel?.takeIf { slot.row != NO_ROW } ?: return@forEach
            val read = rows.programmes(channel)
            if (read != null && read !== slot.cells?.programmes) slot.cells = cellsOf(read)
            if (slot.logo == null) slot.logo = rows.logo(channel)
        }
    }

    fun askAgain() {
        need = need.copy(asked = need.asked + 1)
    }

    /** What the list shows now, for the keys that page it. */
    fun view(): PageView = PageView(measure.firstWhole(top), measure.fit)

    fun rowAt(y: Float): Int? {
        if (stride <= 0) return null
        return ((top + y) / stride).toInt().takeIf { it in rows.channels.indices }
    }

    /** What the running lines start anew from. */
    fun resting(): GuideRest = GuideRest(hasFocus, focused, cursor, slotOf(focused)?.cells)

    /** The rows on screen in words: the channel and what is on there under the cursor, or [none]. */
    fun speak(none: String) {
        slots.forEach { slot ->
            val on = slot.cells?.let { programmeAt(it.programmes, cursor)?.title ?: none }
            slot.spoken = if (slot.row == NO_ROW) "" else listOfNotNull(slot.name, on).joinToString()
        }
        spoken = slotOf(focused)?.spoken.orEmpty()
    }

    /** The channel under the cursor and what is on there at the cursor's time, or [now] before there is one. */
    fun picked(now: Long): Pair<ChannelEntity, EpgProgrammeEntity?>? = channel?.let { channel ->
        val at = cursor.takeIf { it in rows.windowStart until rows.windowEnd } ?: now
        channel to programmeAt(programmes ?: rows.programmes(channel), at)
    }

    private fun cellsOf(read: List<EpgProgrammeEntity>) = GuideCells(read, rows.windowStart, rows.windowEnd)

    private fun fillAnew() {
        slots.forEach { it.row = NO_ROW }
        fill()
    }

    private fun fill() {
        if (stride <= 0 || slots.isEmpty()) return
        val first = (top / stride).toInt()
        val seen = minOf(ceil((top + measure.view) / stride).toInt(), first + slots.size)
        val last = minOf(seen, rows.channels.size) - 1
        slots.forEach { if (it.row !in first..last) it.row = NO_ROW }
        for (row in first..last) {
            val slot = slots[row % slots.size]
            if (slot.row != row) slot.show(row, rows.channels[row])
        }
        mark()
        need = need.copy(first = first, last = last)
    }

    private fun GuideSlot.show(row: Int, channel: ChannelEntity) {
        val isSame = this.channel?.id == channel.id
        this.row = row
        this.channel = channel
        name = rows.name(channel)
        val read = rows.programmes(channel)
        when {
            read != null -> if (read !== cells?.programmes || !isSame) cells = cellsOf(read)
            // Read anew: what it had stays meanwhile, unless it lies at other hours.
            else -> if (!isSame || cells?.windowStart != rows.windowStart) cells = null
        }
        logo = rows.logo(channel) ?: logo.takeIf { isSame }
    }

    private fun mark() {
        slots.forEach { it.cursor = if (hasFocus && it.row == focused && it.row != NO_ROW) cursor else NO_CURSOR }
    }
}

internal data class GuideRest(val hasFocus: Boolean, val row: Int, val time: Long, val cells: GuideCells?)

/** The grid in pixels: its height, that of a row, and the gap between two. */
internal data class GuideMeasure(val view: Int = 0, val row: Int = 0, val gap: Int = 0) {
    val stride: Int get() = row + gap

    /** How many whole rows are on screen. */
    val fit: Int get() = if (stride <= 0) 1 else ((view + gap) / stride).coerceAtLeast(1)

    fun last(count: Int): Float = (count - fit).coerceAtLeast(0) * stride.toFloat()

    fun firstWhole(top: Float): Int = if (stride <= 0) 0 else ceil(top / stride - NEAR).toInt().coerceAtLeast(0)

    /**
     * The place of the list with [row] in sight, as near to [top] as can be, and with one row more kept past it where
     * three fit: always on a whole row.
     */
    fun topFor(row: Int, top: Float, count: Int): Float {
        val room = if (fit >= ROOMY) 1 else 0
        val first = firstWhole(top).coerceIn(row + room - fit + 1, row - room)
        return (first.coerceAtLeast(0) * stride.toFloat()).coerceAtMost(last(count))
    }

    /** Enough places for a list stopped half way between two rows. */
    val places: Int get() = if (stride <= 0) 0 else view / stride + 2

    private companion object {
        const val ROOMY = 3
        const val NEAR = 0.01f
    }
}
