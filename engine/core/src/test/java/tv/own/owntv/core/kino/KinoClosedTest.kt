package tv.own.owntv.core.kino

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar

/** The hall where YouTube is closed: what plays only there is nowhere. */
class KinoClosedTest {
    private val copy = "web:https://rutube.ru/play/embed/1"
    private val pic = "https://pic.rutube.ru/1.jpg"

    private fun film(id: String, tail: String, poster: String = "/p.jpg") =
        """{"id":"$id","k":"m","n":"Фильм $id","y":2000,"g":["драма"],"c":[],"v":10,"r":7.0,"p":"$poster","b":"/b.jpg","d":"",""" +
            """"s":"studios","o":["st"],"x":["set"],$tail}"""

    private fun hall(films: List<String>, tubes: String = "") = KinoReader.hallOf(
        """{"films":[${films.joinToString(",")}],"studios":[["st","Студия","/s.png",""]],"sets":[["set","Подборка","set"]],"tubes":[$tubes]}""",
    )

    private fun clips(ids: IntRange) = ids.joinToString(",") { """["c$it","Ролик $it",60,"2026-12"]""" }

    /** Every third clip has its copy. */
    private fun beside(ids: IntRange, word: String) = ids.joinToString(",") { if (it % 3 == 0) "\"$word\"" else "\"\"" }

    private fun list(ids: IntRange) = """"v":[${clips(ids)}],"rt":[${beside(ids, copy)}],"rp":[${beside(ids, pic)}]"""

    private fun keys(items: List<KinoItem>) = items.map { it.key }

    @Test
    fun `a film stays by its copy, a file or another site, whole with the parts that are closed`() {
        val hall = hall(
            listOf(
                film("tube", """"yt":["a"]"""), film("none", """"yt":["a"],"rt":[""]"""), film("copy", """"yt":["a"],"rt":["$copy"]"""),
                film("file", """"u":["https://a/1.mp4"]"""), film("site", """"l":["web:https://player.vimeo.com/video/1"]"""),
                film("parts", """"yt":["a","b"],"rt":["","$copy"]"""),
            ),
        )
        val closed = hall.whereClosed()
        assertEquals(listOf("copy", "file", "site", "parts"), keys(closed.films))
        val parts = closed.films.last()
        assertEquals(2, parts.links.size)
        assertNull(parts.spareOf(0))
        assertNotNull(parts.spareOf(1))
        assertSame("what has nothing of YouTube is the same", hall.films[3], closed.films[1])
        assertEquals("open again it is all there", 6, hall.films.size)
    }

    @Test
    fun `rows and tiles are made of what plays`() {
        val shut = hall((1..30).map { film("m$it", """"yt":["a$it"]""") }).whereClosed()
        assertTrue(kinoRows(shut.films, shut, GregorianCalendar(2026, 5, 1)).isEmpty())
        val some = hall((1..30).map { film("m$it", """"yt":["a$it"],"rt":["${if (it <= 8) copy else ""}"]""") })
        val rows = kinoRows(some.whereClosed().films, some.whereClosed(), GregorianCalendar(2026, 5, 1))
        assertEquals(8, rows.filterIsInstance<KinoFilms>().flatMap { it.items }.distinctBy { it.key }.size)
    }

    @Test
    fun `the pictures of YouTube give way to those of the copy`() {
        val tube = "https://i.ytimg.com/vi/a/hqdefault.jpg"
        val hall = hall(
            listOf(film("a", """"yt":["a"],"rt":["$copy"],"rp":["$pic"]""", tube), film("b", """"yt":["a"],"rt":["$copy"]""", tube)),
        )
        val (one, other) = hall.whereClosed().films
        assertEquals(pic, one.poster)
        assertNull(other.poster)
        assertNotNull("the still is not of YouTube", other.still())
        assertEquals(tube, hall.films.first().poster)
    }

    /** The channel of 130 clips, its copies: none of the first twenty clips has one. */
    private fun channel(id: String, copies: String) = """{"id":"$id","n":"Канал","c":130,"v":[${clips(1..20)}]$copies}"""

    private val copies = ""","rn":43,"rv":[${clips(101..120)}],"rvt":[${(101..120).joinToString(",") { "\"$copy\"" }}],""" +
        """"rvp":[${(101..120).joinToString(",") { "\"$pic\"" }}]"""

    @Test
    fun `a channel begins with its copies and tells their number, and without any is not there`() {
        val hall = hall(emptyList(), listOf(channel("a", copies), channel("b", ""), channel("c", ""","rn":0""")).joinToString(","))
        assertEquals("open it is as before", (1..20).map { "tube-c$it" }, keys(hall.tubes.first().clips))
        assertEquals(130, hall.tubes.first().count)
        val tube = hall.whereClosed().tubes.single()
        assertEquals("a", tube.id)
        assertEquals((101..120).map { "tube-c$it" }, keys(tube.clips))
        assertEquals(43, tube.size)
        assertTrue(tube.hasMore)
        assertEquals(pic, tube.clips.first().wide)
        assertNotNull(tube.clips.first().spareOf(0))
    }

    @Test
    fun `a category without copies stays with the author's films`() {
        val films = listOf(film("own", """"yt":["a"],"rt":["$copy"]"""))
        val tube = hall(films, """{"id":"a","n":"Канал","c":130,"v":[${clips(1..20)}],"f":["own"]}""").whereClosed().tubes.single()
        assertEquals(1, tube.size)
        assertFalse(tube.hasMore)
    }

    @Test
    fun `the rest of a channel is read whole, and is all there once open`() = runBlocking {
        val open = hall(emptyList(), channel("a", copies)).tubes.single()
        val tube = hall(emptyList(), channel("a", copies)).whereClosed().tubes.single()
        val asked = mutableListOf<String>()
        val pages = KinoTubePages { name ->
            asked += name
            if (name.endsWith("-0.json")) "{${list(1..60)}}" else "{${list(1..130)}}"
        }
        pages.more(open)
        assertEquals("the first pages say little", keys(tube.clips), keys(pages.had.value.clipsOf(tube)))
        assertFalse(pages.had.value.isWhole(tube))
        pages.more(tube)
        assertEquals(listOf("tube-a-0.json", "tube-a-all.json"), asked)
        assertTrue(pages.had.value.isWhole(tube))
        assertEquals(43, pages.had.value.clipsOf(tube).size)
        assertEquals(130, pages.had.value.clipsOf(open).size)
        assertEquals(43, withClips(emptyList(), listOf(tube), pages.had.value).size)
    }

    @Test
    fun `a viewer's own film is not touched`() {
        val title = OwnTitle(id = 7, sourceId = 1, categoryId = null, remoteId = null, name = "Своё", year = 2000, parsedYear = null, rating = null, posterUrl = null)
        val own = ownItem(title, false, KnownTitles.None)
        assertSame(own, own.whereClosed)
    }
}
