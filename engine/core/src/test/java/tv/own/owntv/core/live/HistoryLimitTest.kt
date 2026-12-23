package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryLimitTest {

    @Test
    fun eachPressTakesTheNextNumberAndComesRound() {
        assertEquals(listOf(10, 20, 30, 50, 0), generateSequence(10) { HistoryLimit.next(it) }.take(5).toList())
    }

    @Test
    fun aNumberNobodyOffersStartsOver() = assertEquals(HistoryLimit.ALL, HistoryLimit.next(7))

    @Test
    fun noLimitReadsWhatTheListAsksFor() {
        assertEquals(30, HistoryLimit.rows(HistoryLimit.ALL, 30))
        assertEquals(50, HistoryLimit.rows(50, 30))
        assertEquals(10, HistoryLimit.rows(10, 2_000))
    }
}
