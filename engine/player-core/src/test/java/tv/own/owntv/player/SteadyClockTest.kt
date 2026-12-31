package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteadyClockTest {
    private val jumps = mutableListOf<Long>()
    private val clock = SteadyClock { jumps += it }
    private val picture = clock.Track()
    private val sound = clock.Track()

    private fun ms(track: SteadyClock.Track, at: Long): Long = track.steady(at * 1_000) / 1_000

    /** Picture and sound of [from]..[to], the sound sent [behind] later than the picture it belongs to; what came out of each. */
    private fun play(from: Long, to: Long, behind: Long = 0): Pair<List<Long>, List<Long>> {
        val seen = mutableListOf<Long>()
        val heard = mutableListOf<Long>()
        for (at in from until to step FRAME) {
            seen += ms(picture, at)
            if (at - behind >= from) heard += ms(sound, at - behind)
        }
        return seen to heard
    }

    private fun assertGoesOn(times: List<Long>) =
        times.zipWithNext { a, b -> assertTrue("$a then $b", b - a in 1..LONGEST) }

    @Test
    fun `a clock without jumps is left as it is`() {
        val (seen, heard) = play(0, 90_000, behind = 720)
        assertEquals((0L until 90_000L step FRAME).toList(), seen)
        assertEquals(seen.take(heard.size), heard)
        assertEquals(emptyList<Long>(), jumps)
    }

    @Test
    fun `a clock thrown back goes on`() {
        val before = play(0, 60_000)
        val after = play(0, 60_000)
        val again = play(0, 20_000)
        assertGoesOn(before.first + after.first + again.first)
        assertGoesOn(before.second + after.second + again.second)
        assertEquals("told once for a joint", 2, jumps.size)
    }

    @Test
    fun `a clock thrown ahead goes on`() {
        val before = play(0, 10_000)
        val after = play(3_600_000, 3_610_000)
        assertGoesOn(before.first + after.first)
        assertGoesOn(before.second + after.second)
    }

    @Test
    fun `picture and sound stay together past the joint though they reach it apart`() {
        play(0, 60_000)
        // The sound of the old piece still comes after the picture of the new one.
        val seen = ms(picture, 0)
        val old = ms(sound, 60_000)
        val heard = ms(sound, 0)
        assertEquals("the same moment", seen, heard)
        assertTrue("the old goes before: $old, $heard", old <= heard)
        assertEquals(ms(picture, 400), ms(sound, 400))
    }

    @Test
    fun `the sound may come to the joint first`() {
        play(0, 60_000)
        assertEquals(ms(sound, 0), ms(picture, 0))
    }

    @Test
    fun `a joint every few seconds is followed too`() {
        val seen = List(20) { play(0, 8_000).first }.flatten()
        assertGoesOn(seen)
    }

    @Test
    fun `pictures sent out of order are not a jump`() {
        val sent = listOf(0L, 160, 80, 40, 120, 320, 240, 200, 280)
        assertEquals(sent, sent.map { ms(picture, it) })
        assertEquals(emptyList<Long>(), jumps)
    }

    @Test
    fun `a picture that changes once in a while is not a jump`() {
        for (at in 0L..60_000L step FRAME) {
            assertEquals(at, ms(sound, at))
            if (at % 12_000 == 0L) assertEquals(at, ms(picture, at))
        }
        assertEquals(emptyList<Long>(), jumps)
    }

    @Test
    fun `subtitles silent at the joint come back with the picture`() {
        val words = clock.Track()
        play(0, 30_000)
        assertEquals(30_000L, ms(words, 30_000))
        play(30_000, 60_000)
        play(0, 40_000)
        // Later in the piece than they fell silent, and by a little only.
        assertEquals(ms(picture, 40_000), ms(words, 40_000))
        play(40_000, 60_000)
        play(0, 42_000)
        assertEquals(ms(picture, 42_000), ms(words, 42_000))
        assertEquals("the words are no jump", 2, jumps.size)
    }

    @Test
    fun `a stream read from another place starts over`() {
        play(0, 60_000)
        play(0, 1_000)
        clock.reset()
        assertEquals(5_000L, ms(picture, 5_000))
        assertEquals(5_000L, ms(sound, 5_000))
    }

    private companion object {
        const val FRAME = 40L

        /** What the player takes for one picture after another. */
        const val LONGEST = 100L
    }
}
