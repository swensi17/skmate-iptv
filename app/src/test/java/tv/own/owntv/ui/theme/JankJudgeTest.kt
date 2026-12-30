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
        val g = MotionGovernor()
        repeat(JankJudge.WINDOW) { g.onFrameGap(60) }
        assertFalse(g.throttled)
        var changed = false
        repeat(JankJudge.WINDOW) { changed = g.onFrameGap(60) || changed }
        assertTrue(g.throttled && changed)
    }

    @Test fun aSmoothWindowBetweenResetsTheCount() {
        val g = MotionGovernor()
        repeat(JankJudge.WINDOW) { g.onFrameGap(60) }
        repeat(JankJudge.WINDOW) { g.onFrameGap(16) }
        repeat(JankJudge.WINDOW) { g.onFrameGap(60) }
        assertFalse(g.throttled)
    }

    @Test fun onceOffItStaysOff() {
        val g = MotionGovernor()
        repeat(2 * JankJudge.WINDOW) { g.onFrameGap(60) }
        assertTrue(g.throttled)
        repeat(100 * JankJudge.WINDOW) { assertFalse("decided once", g.onFrameGap(16)) }
        assertTrue("no blinking on and off", g.throttled)
        assertTrue("remembered from the last time", MotionGovernor(startThrottled = true).throttled)
    }

    @Test fun aFilmsRateOfTheScreenIsNotSlow() {
        assertEquals(34L, JankJudge.limitFor(60f))
        assertEquals("a steady 60 on a screen of 120", 34L, JankJudge.limitFor(120f))
        assertEquals("the rate is not known", 34L, JankJudge.limitFor(0f))
        for ((hz, gap) in listOf(24f to 42L, 25f to 40L)) {
            val g = MotionGovernor()
            repeat(4 * JankJudge.WINDOW) { g.onFrameGap(gap, JankJudge.limitFor(hz)) }
            assertFalse("$hz Hz", g.throttled)
        }
        val slow = MotionGovernor()
        repeat(2 * JankJudge.WINDOW) { slow.onFrameGap(125, JankJudge.limitFor(24f)) }
        assertTrue("a box that is slow at 24 Hz", slow.throttled)
    }

    @Test fun animationsAreSwitchedOnlyAtRest() {
        var t = 100_000L
        val watch = MotionWatch({ t }, MotionGovernor())
        var told = 0
        // A key is held: it says so on every frame.
        repeat(3 * JankJudge.WINDOW) {
            t += 60
            watch.onInput()
            if (watch.onFrameGap(60)) told++
        }
        assertEquals("decided once", 1, told)
        assertFalse("not while the list moves", watch.throttled)
        assertFalse("what was decided is still to be shown", watch.isQuiet)
        t += MotionWatch.REST_MS
        watch.onFrameGap(16)
        assertTrue(watch.throttled && watch.isQuiet && watch.isDone)
    }

    @Test fun aBoxThatKeepsUpIsWatchedOn() {
        val watch = MotionWatch({ 0L }, MotionGovernor())
        repeat(10 * JankJudge.WINDOW) { assertFalse(watch.onFrameGap(16)) }
        assertTrue(watch.isQuiet)
        assertFalse(watch.isDone)
    }
}
