package tv.own.owntv.core.kino

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.model.MediaType
import java.io.IOException
import java.util.GregorianCalendar

/** The channels of YouTube: read with the catalogue, by pages, and where their rows stand. */
class KinoTubeTest {
    private val asked = mutableListOf<String>()
    private var isDown = false

    private fun rows(ids: IntRange) = ids.joinToString(",") { """["key$it","Ролик $it",${it * 60},"2026-12"]""" }

    private fun hall(tubes: String, films: String = "") = KinoReader.hallOf("""{"films":[$films]$tubes}""")

    private fun tube(id: String, count: Int, clips: IntRange) =
        """{"id":"$id","n":"Канал $id","p":"https://a/$id.jpg","c":$count,"v":[${rows(clips)}]}"""

    /** A channel of [count] clips, by pages of 60. */
    private fun pages(count: Int) = KinoTubePages { name ->
        asked += name
        if (isDown) throw IOException("down")
        val from = name.removeSuffix(".json").substringAfterLast('-').toInt() * 60 + 1
        """{"c":$count,"v":[${if (from > count) "" else rows(from..minOf(from + 59, count))}]}"""
    }

    @Test
    fun `a channel is read with its clips, and a catalogue without channels as before`() {
        assertTrue(hall("").tubes.isEmpty())
        val tube = hall(""","tubes":[${tube("a", 130, 1..20)},{"id":"b","n":"Пустой","c":0}]""").tubes.single()
        assertEquals("Канал a", tube.name)
        assertTrue(tube.hasMore)
        val clip = tube.clips.first()
        assertTrue(clip.isClip)
        assertEquals("key1", clipOf(clip.links.single()))
        assertEquals(2026, clip.year)
        assertEquals(60, clip.seconds)
        assertEquals("https://i.ytimg.com/vi/key1/hqdefault.jpg", clip.wide)
        assertNull("nothing is asked of TMDB", clip.tmdbId)
    }

    @Test
    fun `an old clip has the year alone or no date`() {
        val text = """{"v":[["a","Старый",5,"2019"],["b","Без даты",5,0],["","Без ключа",5,0],7]}"""
        val clips = KinoReader.clipsOf(text)
        assertEquals(listOf(2019, 0), clips.map { it.year })
        assertEquals(listOf("2019", ""), clips.map { it.cameOut })
    }

    @Test
    fun `pages come one after another without repeats, to the last clip`() = runBlocking {
        val tube = hall(""","tubes":[${tube("a", 130, 1..20)}]""").tubes.single()
        val pages = pages(130)
        assertEquals(20, pages.had.value.clipsOf(tube).size)
        val sizes = List(4) {
            pages.more(tube)
            pages.had.value.clipsOf(tube).size
        }
        assertEquals(listOf(60, 120, 130, 130), sizes)
        assertEquals(listOf("tube-a-0.json", "tube-a-1.json", "tube-a-2.json"), asked)
        assertEquals(130, pages.had.value.clipsOf(tube).distinctBy { it.key }.size)
    }

    @Test
    fun `a page that did not come is asked for again`() = runBlocking {
        val tube = hall(""","tubes":[${tube("a", 130, 1..20)}]""").tubes.single()
        val pages = pages(130)
        isDown = true
        assertTrue(runCatching { pages.more(tube) }.exceptionOrNull() is IOException)
        assertEquals(20, pages.had.value.clipsOf(tube).size)
        isDown = false
        pages.more(tube)
        assertEquals(60, pages.had.value.clipsOf(tube).size)
        assertEquals(listOf("tube-a-0.json", "tube-a-0.json"), asked)
    }

    @Test
    fun `an empty page ends the channel, another number of clips begins it anew`() = runBlocking {
        val pages = pages(60)
        val tube = hall(""","tubes":[${tube("a", 70, 1..20)}]""").tubes.single()
        repeat(3) { pages.more(tube) }
        assertEquals(2, asked.size)
        assertTrue(pages.had.value.of(tube)!!.isWhole)
        val now = hall(""","tubes":[${tube("a", 71, 1..20)}]""").tubes.single()
        assertNull(pages.had.value.of(now))
        assertEquals(20, pages.had.value.clipsOf(now).size)
    }

    @Test
    fun `the first channel stands after the ten, the others after the studios, and added has no clip twice`() {
        val films = (1..12).joinToString(",") {
            """{"id":"m$it","k":"m","n":"Фильм $it","y":2000,"g":[],"c":[],"r":8.0,"v":900,"p":"/p.jpg","b":"/b.jpg","d":"","s":"studios","o":["x","y","z"],"yt":["f$it"]}"""
        }
        val mine = listOf("key1", "own").joinToString(",") {
            """{"id":"x$it","k":"m","n":"$it","y":2026,"g":[],"c":[],"p":"/p.jpg","b":null,"d":"","s":"studios","w":"mine","yt":["$it"]}"""
        }
        val marks = ""","studios":[["x","X","",""],["y","Y","",""],["z","Z","",""]]"""
        val hall = hall("""$marks,"tubes":[${tube("a", 130, 1..20)},${tube("b", 20, 21..40)}]""", "$mine,$films")
        val rows = kinoRows(hall.films, hall, GregorianCalendar(2026, 5, 1))
        assertEquals(listOf("TOP", "TUBE|a", "ADDED", "STUDIOS", "TUBE|b"), rows.map { it.key }.take(5))
        assertEquals(listOf("own"), (rows[2] as KinoFilms).items.map { it.name })
        assertFalse(kinoRows(hall.films, hall.withoutTubes()).any { it.id == KinoRowId.TUBE })
    }

    @Test
    fun `a clip left half way is found by its number`() {
        val clips = KinoReader.clipsOf("""{"v":[${rows(1..200)}]}""")
        assertEquals("every clip has a number of its own", 200, clips.map { it.playId(0) }.distinct().size)
        assertNotEquals(clips[0].playId(0), clips[0].playId(1))
        val place = PlaybackProgressEntity(
            profileId = 1, mediaType = MediaType.MOVIE, itemId = clips[4].playId(0), positionMs = 10_000, durationMs = 100_000,
        )
        assertEquals(listOf(clips[4].key), goingOn(clips, listOf(place)).map { it.item.key })
    }

    @Test
    fun `a search in a channel keeps the order of the channel`() {
        val clips = KinoReader.clipsOf("""{"v":[["a","Ёлки",5,0],["b","Другое",5,0],["c","елка",5,0]]}""")
        assertEquals(listOf("tube-a", "tube-c"), named(clips, " ЕЛК ").map { it.key })
        assertEquals(3, named(clips, " ").size)
        assertTrue(KinoPick(tube = "a").isInside)
    }
}
