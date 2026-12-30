package tv.own.owntv.ui.components

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.kino.TubeGate

/** A film of YouTube where YouTube is closed. */
class ReelWayTest {
    private val rutube = "https://rutube.ru/play/embed/1"
    private var isOnline = true
    private val gate = TubeGate({ true }, { isOnline }, scope = CoroutineScope(Dispatchers.Unconfined))

    private fun way(main: String = "a", spare: String? = rutube, from: Float = 90f) = ReelWay(main, spare, from, gate)

    /** The site did not come in time. */
    private fun silent(key: String = "a", from: Float = 90f) = TrailerReel(listOf(key), from).also { it.late() }

    @Test
    fun `where YouTube is silent the copy goes on from the same place, and is first from then on`() {
        val way = way()
        assertEquals("a", way.key)
        val reel = silent()
        assertFalse(way.isOver(reel))
        way.turn(reel)
        assertEquals(rutube, way.key)
        assertEquals(90f, way.from)
        assertFalse(way.canTurn)
        assertTrue(gate.isClosed.value)
        assertEquals("no waiting for YouTube", rutube, way().key)
        gate.played()
        assertEquals("a", way().key)
    }

    @Test
    fun `without the network YouTube is not taken for closed`() {
        isOnline = false
        way().turn(silent())
        assertFalse(gate.isClosed.value)
    }

    @Test
    fun `a clip that has been playing goes on from where it stopped`() {
        val reel = TrailerReel(listOf("a"), 90f)
        reel.jump(200f)
        reel.next()
        val way = way()
        way.turn(reel)
        assertEquals(200f, way.from)
    }

    @Test
    fun `the copy that does not play gives way to YouTube, and then YouTube is open`() {
        gate.silent()
        val way = way()
        assertEquals(rutube, way.key)
        way.turn(silent(rutube))
        assertEquals("a", way.key)
        way.begun()
        assertFalse(gate.isClosed.value)
    }

    @Test
    fun `a part without a copy is over at once where YouTube is closed`() {
        assertFalse(way(spare = null).isShut)
        gate.silent()
        val way = way(spare = null)
        assertTrue(way.isShut)
        assertTrue(way.isOver(TrailerReel(listOf("a"))))
        assertFalse(way().isShut)
        val site = way(main = "https://player.vimeo.com/video/1", spare = null)
        assertFalse("not a film of YouTube", site.isShut)
        site.begun()
        assertTrue("another site says nothing of it", gate.isClosed.value)
    }

    @Test
    fun `YouTube that did not come at all is closed, another site is not`() {
        val reel = TrailerReel(listOf("a", "b"))
        reel.late()
        assertTrue("the other clips are not tried", reel.failed)
        assertTrue(reel.isClosed)
        assertFalse(silent(rutube).isClosed)
        assertFalse(TrailerReel(listOf("a")).isClosed)
    }
}
