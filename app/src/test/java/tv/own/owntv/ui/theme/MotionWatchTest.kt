package tv.own.owntv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who loses the animations and who does not: whole days of a television, opening by opening. */
class MotionWatchTest {
    private val load = MotionLoad()
    private var wall = 100 * DAY
    private var up = HOUR
    private var watch = MotionWatch(load = load)

    private fun pass(ms: Long) {
        wall += ms
        up += ms
    }

    private fun clock() = MotionWatch.Clock(up = up, wall = wall)

    /** One opening of the app with [frames] of motion; each opening is a new start of it. Off or on, as seen in it. */
    private fun opening(gapMs: Long, frames: Int = ENOUGH_FRAMES): Boolean {
        watch = MotionWatch(watch.memory, load)
        watch.open(clock())
        val isOff = watch.memory.isOff
        move(gapMs, frames)
        return isOff
    }

    private fun move(gapMs: Long, frames: Int = ENOUGH_FRAMES) = repeat(frames) {
        pass(gapMs)
        watch.onFrameGap(gapMs, JankJudge.JANKY_MS, clock())
    }

    @Test
    fun `reading a playlist takes no animations away`() {
        load.set(MotionLoad.Work.DOWNLOAD, true, up)
        repeat(5) {
            opening(SLOW)
            pass(DAY)
        }
        assertEquals("nothing was counted", MotionMemory(), watch.memory)
        load.set(MotionLoad.Work.DOWNLOAD, false, up)
        opening(SLOW)
        assertEquals("nor while the database is put in order", 0, watch.memory.slow)
        pass(MotionLoad.Work.DOWNLOAD.tailMs)
        opening(SLOW)
        assertEquals("then it is watched", 1, watch.memory.slow)
    }

    @Test
    fun `a channel being opened takes none either`() {
        opening(SLOW, frames = JankJudge.WINDOW)
        load.set(MotionLoad.Work.CHANNEL, true, up)
        move(SLOW)
        load.set(MotionLoad.Work.CHANNEL, false, up)
        move(SLOW, frames = 10)
        assertEquals(0, watch.memory.slow)
        assertFalse(watch.memory.isOff)
    }

    @Test
    fun `nor does the first day of a new version`() {
        watch = MotionWatch(load = load, updatedAt = wall)
        watch.open(clock())
        move(SLOW)
        assertEquals(MotionMemory(), watch.memory)
        pass(DAY)
        move(SLOW)
        assertEquals(1, watch.memory.slow)
        pass(MotionMemory.APART_MS)
        watch = MotionWatch(watch.memory, load, updatedAt = wall + DAY)
        watch.open(clock())
        move(SLOW)
        assertEquals("a clock that is behind does not stop the watch", 2, watch.memory.slow)
    }

    @Test
    fun `a slow box loses them at the next opening and not before`() {
        repeat(MotionMemory.ENOUGH) {
            assertFalse("opening $it", opening(SLOW))
            pass(MotionMemory.APART_MS)
        }
        assertTrue(opening(SLOW))
        assertTrue("remembered after a restart", MotionWatch(watch.memory).memory.isOff)
    }

    @Test
    fun `one evening is one answer`() {
        repeat(10) { opening(SLOW) }
        assertEquals(1, watch.memory.slow)
        move(SLOW, frames = 100 * JankJudge.WINDOW)
        assertEquals(1, watch.memory.slow)
    }

    @Test
    fun `a strong box with a bad day keeps them`() {
        repeat(30) {
            opening(if (it % 3 == 0) SLOW else FINE)
            pass(DAY)
            assertFalse("day $it", watch.memory.isOff)
        }
    }

    @Test
    fun `a slow box is tried seldom and ever more seldom`() {
        val shown = (0 until 100).filter {
            val isOff = opening(SLOW)
            pass(DAY)
            !isOff
        }
        assertEquals("three to decide, then after 3, 6, 12 and 24 days", listOf(0, 1, 2, 5, 11, 23, 47, 71, 95), shown)
    }

    @Test
    fun `a box that has become fast is trusted again`() {
        repeat(MotionMemory.ENOUGH) {
            opening(SLOW)
            pass(DAY)
        }
        pass(MotionMemory.TRY_AGAIN_MS)
        repeat(2) {
            assertFalse(opening(FINE))
            pass(DAY)
        }
        assertEquals(0, watch.memory.slow)
        assertEquals("and the next trial, if ever, is near again", 0, watch.memory.tries)
    }

    @Test
    fun `a trial too short to judge goes on`() {
        repeat(MotionMemory.ENOUGH) {
            opening(SLOW)
            pass(DAY)
        }
        pass(MotionMemory.TRY_AGAIN_MS)
        repeat(4) { assertFalse(opening(SLOW, frames = JankJudge.WINDOW)) }
        assertFalse(opening(SLOW))
        assertTrue(opening(FINE))
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        const val SLOW = 60L
        const val FINE = 16L
        const val ENOUGH_FRAMES = 3 * JankJudge.WINDOW
    }
}
