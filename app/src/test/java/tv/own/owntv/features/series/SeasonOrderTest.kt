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
}
