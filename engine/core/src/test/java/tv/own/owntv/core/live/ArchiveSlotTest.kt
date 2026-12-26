package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.GuidePriority

/** What the player says is on while an archive plays: the programme its own guide list shows at that moment. */
class ArchiveSlotTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val now = 1_800_000_000_000L
    private val top = -1L
    private val lower = -2L
    private val priority = GuidePriority.of(listOf(top, lower))

    private fun row(source: Long, start: Long, stop: Long, title: String) = EpgProgrammeEntity(
        id = start / minute, sourceId = source, epgChannelId = "muztv", startMs = start, stopMs = stop, title = title,
    )

    /** The top guide: a programme every 20 minutes, from yesterday to tomorrow. */
    private val short = (-72 until 72).map {
        row(top, now + it * 20 * minute, now + (it + 1) * 20 * minute, "short $it")
    }

    /** A lower guide of the same channel with long programmes and a hole eight to seven hours ago. */
    private val long = listOf(
        row(lower, now - 12 * hour, now - 8 * hour, "long before"),
        row(lower, now - 7 * hour, now + hour, "long after"),
    )

    private val table = (short + long).sortedBy { it.startMs }

    /** The guide database, as its query answers. */
    private fun read(from: Long, to: Long) = table.filter { it.stopMs > from && it.startMs < to }

    private val watched = now - 8 * hour + 5 * minute

    @Test
    fun `an archive hours old is told by the guide its list is drawn from`() {
        val slot = ArchiveSlot.of(read(watched, ArchiveSlot.readUntil(now)), priority, watched, now)
        assertEquals("short -24", slot.playing?.title)
        assertEquals("short -23", slot.then?.title)
    }

    @Test
    fun `the first rows after the moment alone name the other guide`() {
        val slot = ArchiveSlot.of(table.filter { it.stopMs > watched }.take(18), priority, watched, now)
        assertNull("no programme, though one was on", slot.playing)
        assertEquals("long after", slot.then?.title)
    }

    @Test
    fun `an archive days old is told by the guide that still goes on`() {
        val ended = row(top, now - 72 * hour, now - 70 * hour, "ended guide")
        val going = listOf(
            row(lower, now - 72 * hour, now - 71 * hour, "going guide"),
            row(lower, now - hour, now + hour, "on now"),
        )
        val slot = ArchiveSlot.of(listOf(ended) + going, priority, now - 72 * hour + minute, now)
        assertEquals("going guide", slot.playing?.title)
        assertEquals("on now", slot.then?.title)
    }

    @Test
    fun `a hole in the guide names only what follows it`() {
        val slot = ArchiveSlot.of(long, priority, now - 8 * hour + minute, now)
        assertNull(slot.playing)
        assertEquals("long after", slot.then?.title)
    }
}
