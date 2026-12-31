package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.player.StandingBuffer.Verdict

class StandingBufferTest {
    private val standing = StandingBuffer()
    private var second = 0
    private var bytes = 0L
    private var shown = 0

    /** Looks once a second; what was said, and at which second from the start of this. */
    private fun watch(seconds: Int, loading: Boolean = true, rate: Long = USUAL, buffered: (Int) -> Long = { 0L }): List<Pair<Int, Verdict>> =
        (1..seconds).mapNotNull { n ->
            second++
            bytes += rate
            if (!loading) shown += 25
            val said = standing.look(second * 1_000L, loading, buffered(n), shown, bytes)
            (n to said).takeIf { said != Verdict.WAIT }
        }

    private fun plays(seconds: Int = 30) = assertEquals(emptyList<Any>(), watch(seconds, loading = false, buffered = { 2_000L + it }))

    @Test
    fun `data that cannot be played has the stream read anew in seconds`() {
        plays()
        assertEquals(listOf(4 to Verdict.READ_ANEW), watch(5))
    }

    @Test
    fun `when that does not help the channel is opened again`() {
        plays()
        assertEquals(listOf(4 to Verdict.READ_ANEW, 13 to Verdict.REOPEN), watch(13))
    }

    @Test
    fun `a slow connection is left alone`() {
        plays()
        // A little is added at every look.
        assertEquals(emptyList<Any>(), watch(120, rate = USUAL / 3) { it * 30L })
        // Or nothing whole has come yet, for so little arrives.
        plays()
        assertEquals(emptyList<Any>(), watch(120, rate = USUAL / 10))
    }

    @Test
    fun `a broken connection is not its concern`() {
        plays()
        assertEquals(emptyList<Any>(), watch(120, rate = 0L))
    }

    @Test
    fun `a playlist asked for over and over is not data`() {
        plays()
        assertEquals(emptyList<Any>(), watch(15, rate = 3_000L))
    }

    @Test
    fun `a long start is left alone`() {
        // No picture yet: the watchdog does not take that for loading.
        assertEquals(emptyList<Any>(), watch(60, loading = false, buffered = { 0L }))
    }

    @Test
    fun `a channel that will not go is tried less and less often`() {
        plays()
        val waits = mutableListOf<Int>()
        repeat(4) {
            waits += watch(60).first().first
            standing.opened()
            // Shown for a moment, and it stands again.
            watch(3, loading = false)
        }
        assertEquals(listOf(4, 7, 13, 21), waits)
        plays()
        assertEquals("well for a while, and it is as at first", 4, watch(60).first().first)
    }

    @Test
    fun `each jump of a channel that plays between them is helped at once`() {
        repeat(5) {
            plays()
            assertEquals(4, watch(4).single().first)
        }
    }

    @Test
    fun `another channel does not answer for the one before`() {
        plays()
        repeat(3) { watch(60) }
        standing.forget()
        plays(6)
        assertEquals(4, watch(10).first().first)
    }

    private companion object {
        /** 2.5 Mbit a second. */
        const val USUAL = 312_000L
    }
}
