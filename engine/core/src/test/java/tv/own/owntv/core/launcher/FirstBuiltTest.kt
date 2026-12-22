package tv.own.owntv.core.launcher

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class FirstBuiltTest {

    @Test
    fun `looks no further than the places it fills`() = runBlocking {
        val looked = ArrayList<Int>()
        val out = firstBuilt((1..1_000).toList(), 3) { n ->
            looked += n
            suspend { "item $n" }
        }
        assertEquals(listOf("item 1", "item 2", "item 3"), out)
        assertEquals(listOf(1, 2, 3), looked)
    }

    @Test
    fun `entries that come to nothing are made up for by the next ones, in order`() = runBlocking {
        val out = firstBuilt((1..10).toList(), 3) { n ->
            // 1 is not listed at all, 2 and 3 turn out empty once read.
            if (n == 1) null else suspend { n.takeIf { it > 3 } }
        }
        assertEquals(listOf(4, 5, 6), out)
    }

    @Test
    fun `a short history gives what it has`() = runBlocking {
        assertEquals(listOf(1, 2), firstBuilt(listOf(1, 2), 10) { n -> suspend { n } })
    }
}
