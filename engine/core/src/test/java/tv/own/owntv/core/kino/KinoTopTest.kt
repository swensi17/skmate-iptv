package tv.own.owntv.core.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.model.MediaType
import java.util.GregorianCalendar

/** The ten most watched: the server counts them, the hall shows them as they are. */
class KinoTopTest {
    private val copy = "web:https://rutube.ru/play/embed/1"

    private fun film(n: Int, year: Int = 2000, tail: String = """"u":["https://a/$n.mp4"]""") =
        """{"id":"m$n","k":"m","n":"Фильм $n","y":$year,"g":["драма"],"c":[],"v":${100 - n},"r":5.0,"p":"/p.jpg","b":"/b.jpg",""" +
            """"d":"","s":"studios","o":["st"],$tail}"""

    private fun hall(films: List<String>, top: String = "") =
        KinoReader.hallOf("""{"since":1980,"films":[${films.joinToString(",")}],"studios":[["st","Студия","",""]]$top}""")

    private fun ids(vararg n: Int) = n.joinToString(",", ""","top":[""", "]") { "\"m$it\"" }
    private fun rows(hall: KinoHall) = kinoRows(hall.films, hall, GregorianCalendar(2026, 5, 1))
    private fun top(hall: KinoHall) =
        rows(hall).filterIsInstance<KinoFilms>().firstOrNull { it.id == KinoRowId.TOP }?.items?.map { it.key }

    @Test
    fun `the first ten of the list that are in the catalogue, in its order`() {
        val hall = hall((1..30).map { film(it) }, ids(20, 3, 99, 3, 15, 1, 2, 4, 5, 6, 7, 8, 9, 10))
        assertEquals(listOf(20, 3, 15, 1, 2, 4, 5, 6, 7, 8).map { "m$it" }, top(hall))
        val row = rows(hall).first() as KinoFilms
        assertEquals(KinoRowId.TOP to KinoLook.TOP, row.id to row.look)
        val others = rows(hall).drop(1).filterIsInstance<KinoFilms>().flatMap { it.items }.map { it.key }
        assertFalse("it stands in one row", "m20" in others)
    }

    @Test
    fun `without the list, or with less than four of it, the rule is the old one`() {
        val liked = (1..30).map { film(it).replace(""""r":5.0""", """"r":8.0""") }
        val usual = top(hall(liked))
        assertEquals(10, usual?.size)
        assertEquals(usual, top(hall(liked, ids(30, 29, 28))))
        assertEquals(usual, top(hall(liked, ""","top":null""")))
        assertEquals(listOf("m30", "m29", "m28", "m27"), top(hall(liked, ids(30, 29, 28, 27))))
    }

    @Test
    fun `where YouTube is closed the next ones move up`() {
        val films = (1..12).map {
            val copies = if (it % 2 == 0) ""","rt":["$copy"]""" else ""
            film(it, tail = """"yt":["a$it"]$copies""")
        }
        val hall = hall(films, ids(1, 2, 3, 4, 5, 6, 7, 8))
        assertEquals(8, top(hall)?.size)
        assertEquals(listOf("m2", "m4", "m6", "m8"), top(hall.whereClosed()))
    }

    @Test
    fun `an old film is in the ten and in what is being watched, and nowhere else`() {
        val hall = hall((1..11).map { film(it) } + film(50, year = 1950), ids(50, 1, 2, 3))
        assertEquals(listOf("m50", "m1", "m2", "m3"), top(hall))
        assertFalse(hall.films.any { it.key == "m50" })
        val rest = rows(hall).filter { it.id != KinoRowId.TOP }
        assertFalse(rest.filterIsInstance<KinoFilms>().any { row -> row.items.any { it.key == "m50" } })
        val old = hall.top.first()
        val place = PlaybackProgressEntity(
            profileId = 1, mediaType = MediaType.MOVIE, itemId = old.playId(0), positionMs = 30_000, durationMs = 120_000, updatedAt = 1,
        )
        assertEquals(listOf("m50"), goingOn(hall.films + hall.top, listOf(place)).map { it.item.key })
    }

    @Test
    fun `a place that is switched off has nothing in the ten`() {
        val hall = hall((1..11).map { film(it) }, ids(1, 2, 3, 4))
        assertEquals(4, hall.without(setOf(KINO_WORLD)).top.size)
        assertTrue(hall.without(setOf(KINO_STUDIOS)).top.isEmpty())
    }

    @Test
    fun `where YouTube is closed a film of any year is everywhere, once open the old one is in the ten alone`() {
        fun copied(n: Int, year: Int) = film(n, year, """"yt":["a$n"],"rt":["$copy"]""")
        val old = (50..59).map { copied(it, 1950) }
        val hall = hall(listOf(copied(1, 2000)) + old + film(60, 1950, """"yt":["b"]"""), ids(50, 1, 51, 52))
        val closed = hall.whereClosed()
        assertEquals("in the order of the catalogue", listOf("m1") + (50..59).map { "m$it" }, closed.films.map { it.key })
        assertEquals(listOf("m50", "m1", "m51", "m52"), top(closed))
        assertTrue(rows(closed).filter { it.id != KinoRowId.TOP }.filterIsInstance<KinoFilms>().any { row -> row.items.any { it.key == "m57" } })
        fun found(hall: KinoHall, pick: KinoPick, name: String = "") = picked(hall.films, pick, name).map { it.key }
        assertEquals(listOf("m57"), found(closed, KinoPick.None, "фильм 57"))
        assertEquals(10, found(closed, KinoPick(decade = 1950)).size)
        assertEquals(11, found(closed, KinoPick(studio = "st")).size)
        // Open again it is the same catalogue as before.
        assertEquals(listOf("m1"), hall.films.map { it.key })
        assertTrue(found(hall, KinoPick.None, "фильм 57").isEmpty())
        assertEquals(listOf("m50", "m1", "m51", "m52"), top(hall))
        assertEquals("a place switched off changes nothing in it", 11, hall.without(setOf(KINO_WORLD)).whereClosed().films.size)
    }
}
