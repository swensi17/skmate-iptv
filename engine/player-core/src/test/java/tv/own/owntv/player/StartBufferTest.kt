package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartBufferTest {
    private var t = 1_800_000_000_000L
    private var saved = ""
    private fun open() = StartBuffer(saved, { t }) { saved = it }
    private val one = "http://user:secret@tv.example:8080/live/1.ts"
    private val two = "http://TV.example:8080/live/2.ts?token=1"

    @Test fun anUnknownServerGetsTheFullBuffer() {
        assertEquals(0, open().step(one))
        assertEquals(2_000, StartBuffer.of(2_000, 0))
        assertEquals(1_500, StartBuffer.of(2_000, 1))
        assertEquals(1_000, StartBuffer.of(2_000, 2))
    }

    @Test fun cleanPlayingEarnsAShorterStartForTheWholeServer() {
        val b = open()
        b.onPlaying(one, StartBuffer.FIRST_STEP_MS - 1)
        assertEquals(0, b.step(two))
        b.onPlaying(two, 1)
        assertEquals(1, b.step(one))
        b.onPlaying(one, StartBuffer.SECOND_STEP_MS)
        assertEquals(2, b.step(two))
        assertEquals(0, b.step("http://other.example/1.ts"))
    }

    @Test fun aStallTakesItBackAndThatStepIsLeftAloneForDays() {
        val b = open()
        b.onPlaying(one, StartBuffer.SECOND_STEP_MS)
        b.onStall(one)
        assertEquals(0, b.step(two))
        b.onPlaying(one, StartBuffer.SECOND_STEP_MS)
        assertEquals(1, b.step(one))
        b.onStall(one)
        b.onPlaying(one, StartBuffer.SECOND_STEP_MS)
        assertEquals(0, b.step(one))
        t += StartBuffer.CAP_MS
        assertEquals(2, b.step(one))
    }

    @Test fun aPictureWellAfterTheSoundIsLate() {
        assertFalse(StartBuffer.pictureLate(200))
        assertTrue(StartBuffer.pictureLate(1_000))
    }

    @Test fun itIsKeptAcrossLaunchesWithoutAddresses() {
        open().onPlaying(one, StartBuffer.SECOND_STEP_MS)
        assertEquals(2, open().step(one))
        open().onStall(one)
        assertEquals(0, open().step(one))
        assertFalse(saved.contains("example") || saved.contains("secret"))
    }

    @Test fun brokenRecordsAreSkipped() {
        saved = "x,,a:b:c:d,1:2"
        assertEquals(0, open().step(one))
    }
}
