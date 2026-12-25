package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.features.mobile.vod.nameWithoutYear

class PosterNameTest {
    @Test
    fun `the year at the end is left to the line under the name`() {
        assertEquals("Осенний марафон", nameWithoutYear("Осенний марафон (1979)"))
        assertEquals("Dune", nameWithoutYear("Dune [2021] "))
    }

    @Test
    fun `a year that is the name stays`() {
        assertEquals("1917", nameWithoutYear("1917"))
        assertEquals("(2012)", nameWithoutYear("(2012)"))
        assertEquals("Blade Runner 2049", nameWithoutYear("Blade Runner 2049"))
    }
}
