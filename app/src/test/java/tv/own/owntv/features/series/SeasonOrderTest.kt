package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonOrderTest {
    @Test
    fun `specials stand last in both orders`() {
        assertEquals(listOf(1, 2, 10, 0), seasonsInOrder(listOf(10, 0, 2, 1), descending = false))
        assertEquals(listOf(10, 2, 1, 0), seasonsInOrder(listOf(10, 0, 2, 1), descending = true))
    }

    @Test
    fun `a show of specials only keeps them`() = assertEquals(listOf(0), seasonsInOrder(listOf(0), descending = true))

    @Test
    fun `the cursor of a hidden episode goes to the one in its place`() {
        val season = listOf(1L, 2L, 3L)
        assertEquals(1, placeOfHidden(season, listOf(1L, 3L), 2L))
        assertEquals("the last one leaves it to the one before", 1, placeOfHidden(season, listOf(1L, 2L), 3L))
        assertEquals("nothing is left", -1, placeOfHidden(listOf(1L), emptyList(), 1L))
        assertEquals("it is still there", null, placeOfHidden(season, season, 2L))
        assertEquals("the cursor was in another season", null, placeOfHidden(season, listOf(7L), 9L))
    }
}
