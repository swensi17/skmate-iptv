package tv.own.owntv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class JankJudgeTest {
    private fun JankJudge.feed(gap: Long, times: Int, hz: Float = 60f): JankJudge.Verdict {
        var last = JankJudge.Verdict.NONE
        repeat(times) { last = onFrameGap(gap, JankJudge.limitFor(hz)) }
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

    @Test fun aFewMissedFramesAreNeither() {
        val j = JankJudge()
        j.feed(60, 3)
        assertEquals(JankJudge.Verdict.NEITHER, j.feed(16, JankJudge.WINDOW - 3))
    }

    @Test fun aFilmsRateOfTheScreenIsNotSlow() {
        assertEquals(34L, JankJudge.limitFor(60f))
        assertEquals("a steady 60 on a screen of 120", 34L, JankJudge.limitFor(120f))
        assertEquals("the rate is not known", 34L, JankJudge.limitFor(0f))
        for ((hz, gap) in listOf(24f to 42L, 25f to 40L)) {
            assertEquals("$hz Hz", JankJudge.Verdict.SMOOTH, JankJudge().feed(gap, JankJudge.WINDOW, hz))
        }
        assertEquals("slow at 24 Hz too", JankJudge.Verdict.SLOW, JankJudge().feed(125, JankJudge.WINDOW, 24f))
    }
}
