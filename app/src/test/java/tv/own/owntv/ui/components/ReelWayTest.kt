package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.TmdbWay

/** A film of YouTube where YouTube is closed. */
class ReelWayTest {
    private val rutube = "https://rutube.ru/play/embed/1"
    private var clock = 1_000L
    private val tube = TmdbWay({ clock })

    private fun way(main: String = "a", spare: String? = rutube, from: Float = 90f) = ReelWay(main, spare, from, tube)

    /** The site did not come in time. */
    private fun silent(key: String = "a", from: Float = 90f) = TrailerReel(listOf(key), from).also { it.late() }

    @Test
    fun `where YouTube is silent the copy goes on from the same place, first for a day`() {
        val way = way()
        assertEquals("a", way.key)
        assertTrue(way.canTurn)
        way.turn(silent())
        assertEquals(rutube, way.key)
        assertEquals(90f, way.from)
        assertFalse(way.canTurn)
        assertFalse("not till the copy plays", tube.serverFirst)
        way.begun()
        assertEquals(rutube, way().key)
        clock += 25 * 3_600_000L
        assertEquals("a", way().key)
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
        tube.came(server = true)
        val way = way()
        assertEquals(rutube, way.key)
        way.turn(silent(rutube))
        assertEquals("a", way.key)
        way.begun()
        assertFalse(tube.serverFirst)
    }

    @Test
    fun `without a copy there is one way`() {
        tube.came(server = true)
        assertEquals("a", way(spare = null).key)
        assertFalse(way(spare = null).canTurn)
        val site = "https://player.vimeo.com/video/1"
        assertEquals("not a film of YouTube", site, way(main = site).key)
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
