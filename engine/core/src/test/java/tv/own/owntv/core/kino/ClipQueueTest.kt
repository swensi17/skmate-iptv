package tv.own.owntv.core.kino

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

/** What stands before and after a clip in its category, and how much is read to know it. */
class ClipQueueTest {
    private val asked = mutableListOf<String>()
    private var isDown = false

    /** The channel "b" goes on from its fiftieth clip. */
    private val pages = KinoTubePages { name ->
        asked += name
        if (isDown) throw IOException("down")
        if ("tube-b" in name) page(50..58) else page(0..3)
    }

    private fun page(ids: IntRange) = ids.joinToString(",", """{"v":[""", "]}") { """["key$it","Ролик $it",60,"2026-12"]""" }

    private fun clips(ids: IntRange) = KinoReader.clipsOf(page(ids))

    private fun around(n: Int, vararg tubes: KinoTube): Pair<String?, String?> = runBlocking {
        val read: suspend (KinoTube) -> Unit = { tube -> runCatching { pages.all(tube) } }
        ClipQueue(pages).around(clips(n..n).single(), tubes.toList(), read) { "b" }.let { it.prev?.name to it.next?.name }
    }

    @Test
    fun `a list that is here is not read again, its ends have one neighbour`() {
        val tube = KinoTube("a", "А", 3, clips(0..2))
        assertEquals("Ролик 0" to "Ролик 2", around(1, tube))
        assertEquals(null to "Ролик 1", around(0, tube))
        assertEquals("Ролик 1" to null, around(2, tube))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `a list is read whole, without the network what is here serves`() {
        val tube = KinoTube("a", "А", 4, clips(0..1))
        isDown = true
        assertEquals("Ролик 0" to null, around(1, tube))
        isDown = false
        assertEquals("Ролик 0" to "Ролик 2", around(1, tube))
    }

    @Test
    fun `a clip begun long ago is looked for in its own channel first`() {
        val tubes = arrayOf(KinoTube("a", "А", 9, clips(0..1)), KinoTube("b", "Б", 9, clips(50..51)))
        assertEquals("Ролик 54" to "Ролик 56", around(55, *tubes))
        assertEquals(listOf("tube-b-all.json"), asked)
        assertEquals(null to null, around(55))
    }
}
