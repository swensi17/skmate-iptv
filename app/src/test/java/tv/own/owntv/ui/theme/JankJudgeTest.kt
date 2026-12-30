package tv.own.owntv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JankJudgeTest {
    private fun JankJudge.feed(gap: Long, times: Int): JankJudge.Verdict {
        var last = JankJudge.Verdict.NONE
        repeat(times) { last = onFrameGap(gap) }
        return last
    }

    @Test fun steadyFramesAreSmooth() {
        assertEquals(JankJudge.Verdict.SMOOTH, JankJudge().feed(16, JankJudge.WINDOW))
    }

    @Test fun mostlyMissedFramesAreSlow() {
        assertEquals(JankJudge.Verdict.SLOW, JankJudge().feed(60, JankJudge.WINDOW))
    }

    @Test fun idleGapsAreNotSlowFrames() {
        val j = JankJudge()
        repeat(100) { assertEquals(JankJudge.Verdict.NONE, j.onFrameGap(2_000)) }
        assertEquals(JankJudge.Verdict.SMOOTH, j.feed(16, JankJudge.WINDOW))
    }

    @Test fun governorNeedsTwoSlowWindowsInARow() {
        var t = 0L
        val g = MotionGovernor({ t })
        repeat(JankJudge.WINDOW) { g.onFrameGap(60) }
        assertFalse(g.throttled)
        var changed = false
        repeat(JankJudge.WINDOW) { changed = g.onFrameGap(60) || changed }
        assertTrue(g.throttled && changed)
    }

    @Test fun aSmoothWindowBetweenResetsTheCount() {
        val g = MotionGovernor({ 0L })
        repeat(JankJudge.WINDOW) { g.onFrameGap(60) }
        repeat(JankJudge.WINDOW) { g.onFrameGap(16) }
        repeat(JankJudge.WINDOW) { g.onFrameGap(60) }
        assertFalse(g.throttled)
    }

    @Test fun triesAgainAfterTheProbeTime() {
        var t = 0L
        val g = MotionGovernor({ t })
        repeat(2 * JankJudge.WINDOW) { g.onFrameGap(60) }
        assertTrue(g.throttled)
        t += MotionGovernor.PROBE_MS + 1
        assertTrue(g.onFrameGap(16))
        assertFalse(g.throttled)
    }

    @Test fun givesUpAfterThreeThrottles() {
        var t = 0L
        val g = MotionGovernor({ t })
        repeat(MotionGovernor.MAX_THROTTLES) {
            repeat(2 * JankJudge.WINDOW) { g.onFrameGap(60) }
            assertTrue(g.throttled)
            t += MotionGovernor.PROBE_MS * 10
            g.onFrameGap(16)
        }
        repeat(2 * JankJudge.WINDOW) { g.onFrameGap(60) }
        t += MotionGovernor.PROBE_MS * 100
        g.onFrameGap(16)
        assertTrue(g.throttled)
    }

    @Test fun aFilmsRateOfTheScreenIsNotSlow() {
        assertEquals(34L, JankJudge.limitFor(60f))
        assertEquals("a steady 60 on a screen of 120", 34L, JankJudge.limitFor(120f))
        assertEquals("the rate is not known", 34L, JankJudge.limitFor(0f))
        for ((hz, gap) in listOf(24f to 42L, 25f to 40L)) {
            val g = MotionGovernor({ 0L })
            repeat(4 * JankJudge.WINDOW) { g.onFrameGap(gap, JankJudge.limitFor(hz)) }
            assertFalse("$hz Hz", g.throttled)
        }
        val slow = MotionGovernor({ 0L })
        repeat(2 * JankJudge.WINDOW) { slow.onFrameGap(125, JankJudge.limitFor(24f)) }
        assertTrue("a box that is slow at 24 Hz", slow.throttled)
    }

    @Test fun animationsAreSwitchedOnlyAtRest() {
        var t = 100_000L
        val watch = MotionWatch({ t }, MotionGovernor({ t }))
        val told = mutableListOf<Boolean>()
        // A key is held: it says so on every frame.
        repeat(3 * JankJudge.WINDOW) {
            t += 60
            watch.onInput()
            watch.onFrameGap(60)?.let(told::add)
        }
        assertEquals("decided once", listOf(true), told)
        assertFalse("not while the list moves", watch.throttled)
        t += MotionWatch.REST_MS
        watch.onFrameGap(16)
        assertTrue(watch.throttled)
        // Tried again after the probe time, at rest as well.
        t += MotionGovernor.PROBE_MS + 1
        watch.onInput()
        assertEquals(false, watch.onFrameGap(16))
        watch.onFrameGap(16)
        assertTrue(watch.throttled)
        t += MotionWatch.REST_MS
        watch.onFrameGap(16)
        assertFalse(watch.throttled)
    }

    @Test fun theWatchIsQuietSoonAfterTheLastKey() {
        var t = 0L
        val watch = MotionWatch({ t }, MotionGovernor({ t }))
        watch.onInput()
        assertFalse(watch.isQuiet)
        t += MotionWatch.QUIET_MS
        assertTrue(watch.isQuiet)
        watch.onInput()
        repeat(2 * JankJudge.WINDOW) { watch.onFrameGap(60) }
        t += MotionWatch.QUIET_MS
        assertFalse("what was decided is still to be shown", watch.isQuiet)
        watch.onFrameGap(16)
        assertTrue(watch.throttled && watch.isQuiet)
    }

    @Test fun theLastSwitchEndsTheWatch() {
        var t = 0L
        val watch = MotionWatch({ t }, MotionGovernor({ t }))
        repeat(MotionGovernor.MAX_THROTTLES) { time ->
            repeat(2 * JankJudge.WINDOW) { watch.onFrameGap(60) }
            assertFalse("the last word is still to be shown", watch.isDone)
            watch.onFrameGap(16)
            assertTrue(watch.throttled)
            assertEquals(time == MotionGovernor.MAX_THROTTLES - 1, watch.isDone)
            t += MotionGovernor.PROBE_MS * 10
            repeat(2) { watch.onFrameGap(16) }
        }
        assertTrue(watch.throttled)
    }
}
