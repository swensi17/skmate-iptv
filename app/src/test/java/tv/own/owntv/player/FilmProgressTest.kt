package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the dot stands on a film's timeline. */
class FilmProgressTest {
    @Test
    fun halfWayIsTheMiddle() = assertEquals(0.5f, filmProgress(45_000, 90_000), 0f)

    @Test
    fun unknownLengthStaysAtTheStart() = assertEquals(0f, filmProgress(45_000, 0), 0f)

    @Test
    fun neverLeavesTheLine() {
        assertEquals(1f, filmProgress(91_000, 90_000), 0f)
        assertEquals(0f, filmProgress(-5, 90_000), 0f)
    }
}
