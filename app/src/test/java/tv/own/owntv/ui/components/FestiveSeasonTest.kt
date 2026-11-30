package tv.own.owntv.ui.components

import java.util.Calendar
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FestiveSeasonTest {
    @Test
    fun `snow falls from 25 November to 14 January`() {
        assertTrue(inFestiveSeason(Calendar.NOVEMBER, 25))
        assertTrue(inFestiveSeason(Calendar.DECEMBER, 31))
        assertTrue(inFestiveSeason(Calendar.JANUARY, 14))
        assertFalse(inFestiveSeason(Calendar.NOVEMBER, 24))
        assertFalse(inFestiveSeason(Calendar.JANUARY, 15))
    }
}
