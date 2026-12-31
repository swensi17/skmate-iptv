package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideWindowTest {
    @Test
    fun `it starts two hours back from the half hour and ends with the last day kept`() {
        val window = GuideWindow.at(NOON + 17 * MINUTE, catchupDays = 0, daysAhead = 7)
        assertEquals(NOON - 2 * HOUR, window.start)
        assertEquals(NOON + 7 * DAY, window.end)
    }

    @Test
    fun `an archive takes it further back, a week at most`() {
        assertEquals(NOON - 3 * DAY, GuideWindow.at(NOON, catchupDays = 3, daysAhead = 1).start)
        assertEquals(NOON - 7 * DAY, GuideWindow.at(NOON, catchupDays = 30, daysAhead = 1).start)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
        const val NOON = 1_000 * DAY + 12 * HOUR
    }
}
