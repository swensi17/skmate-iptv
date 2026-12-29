package tv.own.owntv.features.title

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

class TitleNameTest {
    private fun film(name: String, year: Int? = null, parsed: Int? = null) =
        MovieEntity(sourceId = 1, name = name, year = year, parsedYear = parsed, streamUrl = "")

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

    @Test
    fun `the year is the playlist's or the one read from the name`() {
        assertEquals("Интерстеллар", film("Интерстеллар (2014)", year = 2014).shownName)
        val parsed = film("Интерстеллар (2014)", parsed = 2014)
        assertEquals("Интерстеллар", parsed.shownName)
        assertEquals(2014, parsed.shownYear)
        assertEquals("Интерстеллар (2014)", parsed.name)
        val show = SeriesEntity(sourceId = 1, name = "Чернобыль (2019)", parsedYear = 2019)
        assertEquals("Чернобыль", show.shownName)
    }

    @Test
    fun `without a year to show the name is whole`() {
        assertEquals("Интерстеллар (2014)", film("Интерстеллар (2014)").shownName)
        assertNull(film("Интерстеллар (2014)", year = 0).shownYear)
        assertEquals("Интерстеллар (2014)", nameOver("Интерстеллар (2014)", null))
    }
}
