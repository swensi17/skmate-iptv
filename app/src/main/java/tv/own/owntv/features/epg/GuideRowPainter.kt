package tv.own.owntv.features.epg

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.database.entity.ReminderEntity
import tv.own.owntv.core.model.RecordingStatus

/** Which programmes are recorded and which the viewer is reminded of: by channel, the times they start. */
internal class GuideMarks(
    private val recordings: Map<Long, Set<Long>> = emptyMap(),
    private val reminders: Map<Long, Set<Long>> = emptyMap(),
) {
    fun isRecorded(channel: Long, start: Long): Boolean = recordings[channel]?.contains(start) == true

    fun isReminded(channel: Long, start: Long): Boolean = reminders[channel]?.contains(start) == true
}

internal fun guideMarks(recordings: List<RecordingEntity>, reminders: List<ReminderEntity>) = GuideMarks(
    recordings = recordings.filter { it.status != RecordingStatus.CANCELLED }
        .groupBy({ it.channelId }, { it.programmeStartMs }).mapValues { it.value.toSet() },
    reminders = reminders.groupBy({ it.channelId }, { it.startMs }).mapValues { it.value.toSet() },
)

/** The time of the lines that run under the cursor. Goes only while one of them [isLong] and the cursor rests. */
@Stable
internal class GuideClock {
    var ms by mutableLongStateOf(0L)

    /** Told by the drawing of the row with the cursor. */
    var isLong = false
}

/** Where on the timeline the rows are. [scroll] is asked for only while drawing. */
internal class GuideHours(
    val windowStart: Long,
    val windowEnd: Long,
    val now: Long,
    val pxPerMin: Float,
    val scroll: () -> Int,
) {
    fun x(time: Long): Float = (time - windowStart) / MS_PER_MIN * pxPerMin - scroll()

    fun time(x: Float): Long = windowStart + guideTime(x + scroll(), pxPerMin)
}

/** Draws one row of the guide: the channel and its programmes, or a quiet bar while they are read. */
internal class GuideRowPainter(
    private val places: GuidePlaces,
    private val channels: GuideChannelPainter,
    private val tiles: GuideTilePainter,
    private val clock: GuideClock,
) {
    fun DrawScope.row(slot: GuideSlot) {
        val channel = slot.channel
        if (slot.row == NO_ROW || channel == null) return
        val isLit = slot.cursor != NO_CURSOR
        if (isLit) clock.isLong = false
        with(channels) { label(slot, channel, isLit) }
        inset(left = places.hours, top = 0f, right = size.width - places.hours - places.hoursWidth, bottom = 0f) {
            val cells = slot.cells
            with(tiles) { if (cells == null) reading() else tiles(cells, channel.id, slot.cursor) }
        }
    }
}

/** How far a title has run at [ms]: it waits first, then goes round and round. */
internal fun titleShift(ms: Long, way: Float, speed: Float): Float =
    (ms - RUN_AFTER_MS).coerceAtLeast(0L) * speed / SECOND_MS % way

/** The same for a name, which waits before every round. */
internal fun nameShift(ms: Long, way: Float, speed: Float): Float {
    val round = RUN_AFTER_MS + way / speed * SECOND_MS
    return ((ms % round) - RUN_AFTER_MS).coerceAtLeast(0f) * speed / SECOND_MS
}

/** A long line under the cursor stands this long before it runs. */
internal const val RUN_AFTER_MS = 900L
private const val SECOND_MS = 1_000f
private const val MS_PER_MIN = 60_000f
