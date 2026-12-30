@file:Suppress("MaxLineLength")

package tv.own.owntv.core.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which parts of a video can be left, and which go by themselves. */
class SkipMarksTest {
    private val clip = SkipMarks.of(
        """{"d":3165,"s":[[0,15.2,"ad"],[847.8,956,"ad"],[1663,1680,"intro"],[3052.7,3165.3,"ad"],[9,3,"ad"],[1,2,"new"]]}""",
    )

    @Test
    fun `a part is found by the place of the film`() {
        assertEquals("what is not understood is left out", 4, clip.parts.size)
        val first = clip.partAt(0.0, 3165.0)!!
        assertEquals(15.2, first.to, 0.0)
        assertTrue(first.isSure)
        assertNull(clip.partAt(500.0, 3165.0))
        assertEquals(SkipKind.INTRO, clip.partAt(1663.0, 3166.0)?.kind)
        assertNull("a second is left of it", clip.partAt(955.0, 3165.0))
    }

    @Test
    fun `the marks of another cut are not taken, nor before the length is known`() {
        assertNull(clip.partAt(0.0, 3100.0))
        assertNull(clip.partAt(0.0, 0.0))
    }

    @Test
    fun `a part to the very end waits for the viewer`() {
        val last = clip.partAt(3060.0, 3165.0)!!
        assertEquals(3165.0, last.to, 0.0)
        assertFalse(last.isSure)
    }

    @Test
    fun `an episode only gets a button`() {
        assertFalse(SkipMarks.of("""{"d":0,"s":[[314.5,331.1,"intro"]]}""").partAt(320.0, 2900.0)!!.isSure)
        assertTrue(SkipMarks.of("{}").parts.isEmpty())
    }

    @Test
    fun `only what the viewer chose is offered`() {
        fun taken(mode: SkipMode) = SkipKind.entries.map(mode::takes)
        assertEquals(listOf(true, true, true, true), taken(SkipMode.AUTO))
        assertEquals(listOf(true, null, null, true), taken(SkipMode.ADS))
        assertEquals(listOf(null, true, true, null), taken(SkipMode.INTROS))
        assertEquals(listOf(false, false, false, false), taken(SkipMode.ASK))
        assertEquals(listOf(null, null, null, null), taken(SkipMode.OFF))
        assertEquals(listOf(SkipMode.ASK, SkipMode.AUTO, SkipMode.AUTO), listOf("ask", "other", null).map(SkipMode::of))
    }

    @Test
    fun `the marks are asked for by a name the server knows`() {
        assertEquals("yt-Wzqhn05SYxw", SkipNames.ofClip("Wzqhn05SYxw"))
        assertNull(SkipNames.ofClip("https://rutube.ru/play/embed/1"))
        assertEquals("tv-1396-1-2", SkipNames.ofEpisode(1396, 1, 2))
        val film = { id: String ->
            val kind = if (id.startsWith("t")) "s" else "m"
            KinoReader.hallOf("""{"films":[{"id":"$id","k":"$kind","n":"Фильм","p":"/a.jpg","u":["https://a/1.mp4"]}]}""").films.single().playId(0)
        }
        assertEquals("movie-278", SkipNames.ofHall(film("m278"), isWhole = true))
        assertNull("one of its parts", SkipNames.ofHall(film("m278"), isWhole = false))
        assertNull("a show", SkipNames.ofHall(film("t1399"), isWhole = true))
        assertNull(SkipNames.ofHall(film("x0123456789"), isWhole = true))
    }
}
