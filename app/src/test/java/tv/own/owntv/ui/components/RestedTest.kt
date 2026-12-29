package tv.own.owntv.ui.components

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RestedTest {

    @Test
    fun aSinglePressShowsAtOnce() {
        val gate = RestGate()
        assertEquals(0L, gate.waitMs(1_000))
        assertEquals(0L, gate.waitMs(1_000 + REST_MS))
    }

    @Test
    fun aHeldKeyWaitsForItsLastRow() {
        val gate = RestGate()
        gate.waitMs(1_000)
        repeat(20) { assertEquals(REST_MS, gate.waitMs(1_050L + it * 50)) }
    }

    /** Forty rows passed without a pause: the first one and the last are told, not the thirty eight between. */
    @Test
    fun theRowsAHeldKeyPassesAreNotTold() = runBlocking {
        var clock = 1_000L
        val rows = flow {
            repeat(40) {
                emit(it)
                delay(2)
                clock += 40
            }
        }
        assertEquals(listOf(0, 39), rows.rested { clock }.toList())
    }
}
