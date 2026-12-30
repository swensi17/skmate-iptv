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
        val page = name.removeSuffix(".json").substringAfterLast('-')
        if (page == "all") return@KinoTubePages """{"c":$count,"v":[${rows(1..count)}]}"""
        val from = page.toInt() * 60 + 1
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
    }

    @Test
    fun `a clip that came out stands first, those read before stay under it`() = runBlocking {
        val pages = pages(130)
        repeat(2) { pages.more(hall(""","tubes":[${tube("a", 130, 1..20)}]""").tubes.single()) }
        val now = hall(""","tubes":[${tube("a", 131, 0..19)}]""").tubes.single()
        val clips = pages.had.value.clipsOf(now)
        assertEquals((0..120).map { "tube-key$it" }, clips.map { it.key })
        pages.more(now)
        assertEquals(clips.map { it.key }, pages.had.value.clipsOf(now).map { it.key })
    }

    @Test
    fun `a channel is read whole by one request`() = runBlocking {
        val tube = hall(""","tubes":[${tube("a", 130, 1..20)}]""").tubes.single()
        val pages = pages(130)
        pages.more(tube)
        pages.all(tube)
        assertEquals(130, pages.had.value.clipsOf(tube).size)
        assertTrue(pages.had.value.of(tube)!!.isWhole)
        pages.all(tube)
        pages.more(tube)
        assertEquals(listOf("tube-a-0.json", "tube-a-all.json"), asked)
    }

    @Test
    fun `clips have the genres of their channel and are found by them beside films`() {
        val film = """{"id":"m1","k":"m","n":"Фильм","y":2000,"g":["наука"],"c":[],"p":"/p.jpg","b":null,"d":"","s":"studios","yt":["f"]}"""
        val mine = """{"id":"x1","k":"m","n":"Ролик 1","y":2026,"g":[],"c":[],"p":"/p.jpg","b":null,"d":"","s":"studios","w":"mine","yt":["key1"]}"""
        val about = """{"id":"a","n":"А","c":2,"g":["наука","мультфильм"],"v":[${rows(1..2)}]}"""
        val hall = hall(""","tubes":[$about]""", "$film,$mine")
        assertEquals(listOf("наука", "мультфильм"), hall.tubes.single().genres)
        val all = withClips(hall.films, hall.tubes, emptyMap())
        fun found(pick: KinoPick) = picked(all, pick).map { it.key }.toSet()
        val clips = setOf("tube-key1", "tube-key2")
        assertEquals("the clip added by hand is the channel's", clips + "m1", all.map { it.key }.toSet())
        assertEquals(clips + "m1", found(KinoPick(genre = "наука")))
        assertEquals(clips, found(KinoPick(type = KinoType.TOONS)))
        assertEquals(clips, found(KinoPick(type = KinoType.CLIPS)))
        assertEquals(setOf("m1"), found(KinoPick(type = KinoType.MOVIES)))
        assertTrue(areMostlyClips(all))
        assertFalse(areMostlyClips(hall.films))
    }

    @Test
    fun `a film older than the server allows is left out`() {
        fun film(n: Int, year: Int) =
            """{"id":"m$n","k":"m","n":"Фильм $n","y":$year,"g":[],"c":[],"p":"/p.jpg","b":null,"d":"","s":"studios","yt":["f$n"]}"""
        val films = listOf(film(1, 1989), film(2, 1990)).joinToString(",")
        assertEquals(listOf("m2"), hall(""","since":1990""", films).films.map { it.key })
        assertEquals(2, hall("", films).films.size)
    }

    @Test
    fun `a clip begun by its channel and by hand is shown once, the last watched`() {
        val mine = """{"id":"x1","k":"m","n":"Ролик","y":2026,"g":[],"c":[],"p":"/p.jpg","b":null,"d":"","s":"studios","w":"mine","yt":["key1"]}"""
        val hall = hall(""","tubes":[${tube("a", 1, 1..1)}]""", mine)
        val both = hall.films + hall.tubes.single().clips
        val places = both.mapIndexed { i, item ->
            PlaybackProgressEntity(
                profileId = 1, mediaType = MediaType.MOVIE, itemId = item.playId(0), positionMs = 10_000, durationMs = 100_000,
                updatedAt = i.toLong(),
            )
        }
        assertEquals(listOf("tube-key1"), goingOn(both, places).map { it.item.key })
    }

    @Test
    fun `the first channel stands after the ten, the others between the rows, and added has no clip twice`() {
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
        assertFalse(kinoRows(hall.films, hall.without(setOf(KINO_STUDIOS))).any { it.id == KinoRowId.TUBE })
    }

    @Test
    fun `the categories stand as the author set them`() {
        val films = (0 until 30).joinToString(",") {
            val genre = if (it % 2 == 1) "комедия" else "драма"
            """{"id":"m$it","k":"m","n":"Фильм $it","y":${if (it == 0) 1927 else 2000 + it % 20},"g":["$genre"],"c":[],""" +
                """"p":"/p.jpg","b":"/b.jpg","v":${100 - it},"r":5,"d":"","s":"studios","yt":["f$it"]}"""
        }
        val tubes = """{"id":"UC1","n":"Топлес","c":2,"v":[${rows(1..2)}]},""" +
            """{"id":"c-0000aaaa","n":"Вечер","c":1,"f":["m0","m1"],"v":[["key3","Ролик 3",60,"2026-12","юмор"]]},""" +
            """{"id":"c-0000bbbb","n":"Только фильмы","c":0,"f":["m3"],"v":[]},""" +
            """{"id":"comedy","n":"Смешное","c":2,"f":[],"v":[${rows(4..5)}]}"""
        val plan = ""","rows":["c-0000bbbb","drama","comedy","c-0000aaaa","UC1","rest"],"hid":["rest"],"names":{"drama":"Драма"}"""
        val hall = hall(""","since":1990,"tubes":[$tubes]$plan""", films)
        val made = kinoRows(hall.films, hall, GregorianCalendar(2026, 5, 1)).map { it as KinoFilms }
        assertEquals(listOf("c-0000bbbb", "drama", "comedy", "c-0000aaaa", "UC1"), made.map { it.planId })
        assertEquals(listOf("POSTER", "POSTER", "WIDE", "WIDE", "WIDE"), made.map { it.look.name })
        assertEquals("Драма", made[1].title)
        assertEquals("a film chosen by hand is shown whatever its year", listOf("Фильм 0", "Фильм 1", "Ролик 3"), made[3].items.map { it.name })
        assertEquals(listOf("Ролик 4", "Ролик 5"), made[2].items.map { it.name }.take(2))
        assertFalse("it stands in its own category", made[2].items.any { it.name == "Фильм 1" })
        assertFalse(made[3].hasMore)
        assertEquals(listOf("юмор"), hall.tubes[1].clips.single().genres)
        assertEquals(3, emptyMap<String, KinoTubePages.Had>().shelfOf(hall.tubes[1]).size)
    }

    @Test
    fun `clips of another time are not mixed with those the author put instead`() = runBlocking {
        val pages = pages(130)
        pages.more(hall(""","tubes":[${tube("a", 130, 1..20)}]""").tubes.single())
        val now = hall(""","tubes":[${tube("a", 130, 300..319)}]""").tubes.single()
        assertEquals(now.clips.map { it.key }, pages.had.value.clipsOf(now).map { it.key })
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

    private fun rutube(id: Int) = "https://rutube.ru/play/embed/$id"

    /** Clips of [ids], every even one with its copy on Rutube. */
    private fun paired(ids: IntRange) =
        """"v":[${rows(ids)}],"rt":[${ids.joinToString(",") { if (it % 2 == 0) "\"web:${rutube(it)}\"" else "\"\"" }}]"""

    private fun spares(clips: List<KinoItem>) = clips.associate { it.key to it.spareOf(0) }

    @Test
    fun `the copies on Rutube come with the catalogue, a page and the whole channel`() = runBlocking {
        val tube = hall(""","tubes":[{"id":"a","n":"Канал","c":130,${paired(1..20)}}]""").tubes.single()
        assertEquals(rutube(2), tube.clips[1].spareOf(0))
        assertNull(tube.clips[0].spareOf(0))
        val pages = KinoTubePages { name -> if (name.endsWith("-0.json")) "{${paired(1..60)}}" else "{${paired(1..130)}}" }
        val want = (1..130).associate { "tube-key$it" to if (it % 2 == 0) rutube(it) else null }
        pages.more(tube)
        assertEquals(want.filterKeys { it.removePrefix("tube-key").toInt() <= 60 }, spares(pages.had.value.clipsOf(tube)))
        pages.all(tube)
        assertEquals(want, spares(pages.had.value.clipsOf(tube)))
    }

    @Test
    fun `a copy stays with its clip beside a broken row, and a list of another length is none`() {
        fun clips(rt: String) = KinoReader.clipsOf("""{"v":[["","Без ключа",5,0],7,["a","Первый",5,0],["b","Второй",5,0]]$rt}""")
        val (first, second) = clips(""","rt":["web:${rutube(1)}","","web:${rutube(3)}",null]""")
        assertEquals(rutube(3), first.spareOf(0))
        assertNull(second.spareOf(0))
        for (rt in listOf("", ""","rt":["web:${rutube(3)}","web:${rutube(4)}"]""", ""","rt":"web"""")) {
            assertTrue(rt, clips(rt).all { it.spareOf(0) == null })
        }
    }

    @Test
    fun `a clip gone on with keeps its copy`() {
        val tube = hall(""","tubes":[{"id":"a","n":"Канал","c":130,${paired(1..20)}}]""").tubes.single()
        val clip = tube.clips[1]
        val place = PlaybackProgressEntity(
            profileId = 1, mediaType = MediaType.MOVIE, itemId = clip.playId(0),
            positionMs = 30_000, durationMs = 120_000, updatedAt = 1,
        )
        val going = goingOn(tube.clips, listOf(place)).single()
        assertEquals(rutube(2), going.item.spareOf(going.part))
    }
}
