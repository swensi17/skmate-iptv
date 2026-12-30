package tv.own.owntv.core.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.content.CinemaGenre
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.model.MediaType
import java.util.Calendar
import java.util.GregorianCalendar

class KinoTest {
    private data class Film(
        val n: Int,
        val genres: List<String> = listOf("комедия"),
        val series: Boolean = false,
        val countries: List<String> = listOf("SU"),
        val links: List<String> = listOf("yt:key$n"),
        val studios: List<String> = emptyList(),
        val sets: List<String> = emptyList(),
        val poster: String = "/p.jpg",
        val still: String = "/b.jpg",
        val heat: Int = 0,
        val from: String = KINO_STUDIOS,
    ) {
        fun item() = KinoItem(
            key = "m$n", isSeries = series, name = "Фильм $n", year = 1950 + n, genres = genres, countries = countries,
            minutes = 90, mark = 7.0, votes = 100 - n, heat = heat, poster = poster, stillPath = still, plot = "",
            from = from, studios = studios, sets = sets, links = links,
        )
    }

    private fun day(year: Int, month: Int, day: Int): Calendar = GregorianCalendar(year, month, day)
    private fun keys(items: List<KinoItem>) = items.map { it.key }

    @Test
    fun `the catalogue is read, a film with nothing to play is left out`() {
        val hall = KinoReader.hallOf(
            """{"films":[
              {"id":"m19","k":"m","n":"Метрополис","y":1927,"g":["драма"],"c":["DE"],"m":null,"r":8.1,"v":3000,"p":"/p.jpg","b":null,"d":"","s":"world","u":["https://archive.org/a.mp4"]},
              {"id":"t5","k":"s","n":"Сериал","y":1980,"g":[],"c":[],"m":60,"r":null,"v":0,"h":3,"p":"/q.jpg","b":"/b.jpg","d":"О нём","s":"studios","o":["a"],"x":["k"],"yt":["one","two"]},
              {"id":"m20","k":"m","n":"Пустой","y":1980,"g":[],"c":[],"p":"/q.jpg","b":null,"d":"","s":"studios","yt":[]}],
              "studios":[["a","Студия","/x.png","ru"],["b","Без знака","",""]],"sets":[["k","Подборка","theme"]]}""",
        )
        assertEquals(listOf("m19", "t5"), keys(hall.films))
        val (film, show) = hall.films
        assertFalse(film.isParted)
        assertNull(clipOf(film.links.single()))
        assertNull(film.minutes)
        assertNull(film.still())
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", film.poster)
        assertTrue(show.isParted && show.isSeries)
        assertEquals(listOf("one", "two"), show.links.map(::clipOf))
        assertEquals("https://image.tmdb.org/t/p/w780/b.jpg", show.still())
        assertNull(show.mark)
        assertEquals("https://nutrokstore.xyz/skmate/tv/logo/kn-a.png", hall.studios[0].pic)
        assertNull(hall.studios[1].pic)
    }

    @Test
    fun `filters go together, the order is applied last`() {
        val all = listOf(
            Film(1), Film(2, listOf("драма")), Film(12, countries = listOf("BY")), Film(3, series = true),
            Film(4, listOf("комедия", "мультфильм")),
        ).map { it.item() }
        assertEquals(listOf("m1", "m12"), keys(picked(all, KinoPick(KinoType.MOVIES, genre = "комедия"))))
        assertEquals(listOf("m12"), keys(picked(all, KinoPick(decade = 1960))))
        assertEquals(listOf("m4"), keys(picked(all, KinoPick(KinoType.TOONS))))
        assertEquals("m12", picked(all, KinoPick(order = KinoOrder.NEW)).first().key)
        assertEquals(listOf("m12"), keys(picked(all, KinoPick.None, " фильм 12 ")))
        assertFalse(KinoPick.None.isPicked)
        assertTrue(KinoPick(order = KinoOrder.AZ).isPicked)
        assertEquals(listOf("SU"), choices(all, 2) { it.countries })
    }

    @Test
    fun `a film stands in one row, a short row is left out`() {
        val all = List(40) { Film(it, if (it > 30) listOf("драма") else listOf("комедия")) } + Film(50, listOf("военный"))
        val rows = kinoRows(all.map { it.item() }, KinoHall.None, day(2027, Calendar.MAY, 3))
        val top = rows.first() as KinoFilms
        assertEquals(KinoRowId.TOP to KinoLook.TOP, top.id to top.look)
        assertEquals(10, top.items.size)
        assertFalse(rows.any { it.id == KinoRowId.WAR })
        val shown = rows.filterIsInstance<KinoFilms>().flatMap { keys(it.items) }
        assertEquals(shown.toSet().size, shown.size)
    }

    @Test
    fun `studios and collections are cards, New Year films come forward in the holidays only`() {
        val all = List(40) {
            Film(
                it, studios = if (it < 5) listOf("a") else listOf("b", "c"),
                sets = if (it > 30) listOf("k-new") else emptyList(), still = "/b$it.jpg",
            ).item()
        }
        val hall = KinoHall(emptyList(), listOf("a", "b", "c", "d").map { KinoStudio(it, it, null) }, listOf(KinoSet("k-new", "Новогоднее", "theme")))
        val january = kinoRows(all, hall, day(2027, Calendar.JANUARY, 3))
        val studios = january.first { it.id == KinoRowId.STUDIOS } as KinoTiles
        assertEquals(listOf("b", "c", "a"), studios.tiles.map { it.id })
        assertTrue(january.any { it.id == KinoRowId.HOLIDAY })
        assertFalse(kinoRows(all, hall, day(2027, Calendar.MAY, 3)).any { it.id == KinoRowId.HOLIDAY })
        assertEquals(5, picked(all, KinoPick(studio = "a")).size)
        assertEquals(9, picked(all, KinoPick(set = "k-new")).size)
    }

    @Test
    fun `a film of the viewer's library gets what is known of it and keeps its own number`() {
        fun dune(year: Int, mark: Double, poster: String, studios: List<String>) =
            KnownTitle(false, "Дюна", "Dune", year, listOf("фантастика"), listOf("US"), mark, 3000, poster, null, studios, emptyList())
        val known = KnownTitles(listOf(dune(2021, 7.8, "/d.jpg", listOf("warner")), dune(1984, 6.2, "/o.jpg", emptyList())))
        fun own(name: String) = ownItem(OwnTitle(7, 3, null, null, name, null, null, null, null), false, known)
        val film = own("Дюна (2021) 4K")
        assertEquals("Дюна", film.name)
        assertEquals(2021, film.year)
        assertEquals(listOf("warner"), film.studios)
        assertEquals(7.8, film.mark!!, 0.0)
        assertEquals("3" to 7L, film.from to film.own)
        assertEquals("https://image.tmdb.org/t/p/w342/d.jpg", film.poster)
        assertEquals(1984, own("Dune 1984").year)
        val video = own("Домашнее видео")
        assertEquals(emptyList<String>(), video.genres)
        assertEquals(0, video.votes)
        assertNull(video.mark)
    }

    @Test
    fun `the list of known films is read by rows`() {
        val known = KinoReader.knownOf("""{"films":[["m","Дюна","Dune",2021,["фантастика"],["US"],7.8,12000,"/d.jpg",0,[],[],5],["s","Тьма",0,2017,[],["DE"],8.4,1,"/t.jpg","/s.jpg",["n"],[]]]}""")
        assertEquals(5, known.find(false, "DUNE", 2020)?.heat)
        assertNull(known.find(false, "Dune", 2021)?.still)
        assertNull("a series is not a film", known.find(false, "Тьма", 0))
        assertEquals("/s.jpg", known.find(true, "тьма", 0)?.still)
        assertNull(known.find(false, "Дюна", 1984))
    }

    @Test
    fun `a year is not taken from a name that has it`() {
        fun asked(name: String) = askedTitles(name, null, 2026).let { it.titles to it.year }
        assertEquals(listOf("Дюна", "Dune") to 2021, asked("Дюна / Dune (2021) 4K"))
        assertEquals(listOf("Blade Runner 2049") to null, asked("Blade Runner 2049"))
        assertEquals(listOf("Брат") to 1997, asked("RU | Брат 1997"))
        assertEquals(listOf("1917") to null, asked("1917"))
    }

    @Test
    fun `collections stand by kind, the most looked for first, each in one row`() {
        fun made(from: Int, film: Film) = List(4) { film.copy(n = from + it, poster = "/${from + it}.jpg", links = listOf("yt:k")).item() }
        val toon = listOf("мультфильм")
        val items = made(1, Film(0, studios = listOf("mosfilm"), heat = 1)) + made(11, Film(0, studios = listOf("ctb"), heat = 50)) +
            made(21, Film(0, studios = listOf("hbo"))) + made(31, Film(0, studios = listOf("a24"))) +
            made(41, Film(0, toon, sets = listOf("s-1"))) + made(51, Film(0, toon, studios = listOf("pixar"))) +
            made(61, Film(0, series = true, sets = listOf("sh-adv"))) + made(71, Film(0, series = true, sets = listOf("sh-med")))
        val hall = KinoHall(
            emptyList(),
            listOf("mosfilm" to "ru", "ctb" to "ru", "hbo" to "", "a24" to "", "pixar" to "kid").map { (id, group) -> KinoStudio(id, id, null, group) },
            listOf(KinoSet("s-1", "Шрек", "set"), KinoSet("sh-adv", "Приключения", "show"), KinoSet("sh-med", "Про врачей", "show")),
        )
        val rows = kinoRows(items, hall, day(2026, Calendar.JUNE, 1)).filterIsInstance<KinoTiles>().associateBy { it.id }
        assertEquals(listOf("ctb", "mosfilm"), rows[KinoRowId.HOME]?.tiles?.map { it.id })
        assertEquals(setOf("a24", "hbo"), rows[KinoRowId.ABROAD]?.tiles?.map { it.id }?.toSet())
        assertEquals(setOf("pixar", "s-1"), rows[KinoRowId.KIDSETS]?.tiles?.map { it.id }?.toSet())
        assertEquals(List(2) { Triple(4, 4, 3) }, rows[KinoRowId.SHOWS]?.tiles?.map { Triple(it.count, it.shows, it.fan.size) })
        assertNull(rows[KinoRowId.PARTS])
    }

    @Test
    fun `the open playlist's films stand by their category, those for adults only when asked for`() {
        fun own(id: Long, name: String, folder: String, isSeries: Boolean = false) = ownItem(
            OwnTitle(id, 3, null, null, name, null, null, null, null), isSeries, KnownTitles.None, folder, isAdult = folder == "XXX",
        )
        val all = (1L..7L).map { own(it, "Фильм $it (2020)", "Кино UZ") } + own(8, "Шоу", "Сериалы UZ", isSeries = true) + own(9, "Ночь", "XXX")
        assertEquals(listOf("Кино UZ"), kinoRows(all, KinoHall.None).map { (it as KinoFilms).folder })
        assertEquals(8, picked(all, KinoPick(from = "3")).size)
        assertEquals(emptyList<String>(), keys(picked(all, KinoPick.None, "ночь")))
        assertEquals(listOf("own:s:8"), keys(picked(all, KinoPick(folder = "Сериалы UZ"))))
        assertEquals(listOf("own:m:9"), keys(picked(all, KinoPick(folder = "XXX"))))
        assertEquals(listOf("own:m:2"), keys(picked(all, KinoPick(folder = KINO_FAVOURITES)) { it.own == 2L }))
        assertTrue(KinoPick(folder = "XXX").isPicked)
        val going = goingOn(all, listOf(place(2, 0.5f, 1), place(9, 0.5f, 3)), listOf(KinoShowPlace(8, 0f, 2)))
        assertEquals(listOf("own:s:8", "own:m:2"), going.map { it.item.key })
    }

    @Test
    fun `a cinema channel's genre is a category told back`() {
        for (genre in CinemaGenre.entries) assertEquals(genre, cinemaOf(folderOf(genre)))
        assertNull(cinemaOf("HORROR"))
    }

    private fun place(id: Long, share: Float, at: Long) = PlaybackProgressEntity(
        profileId = 1, mediaType = MediaType.MOVIE, itemId = id, positionMs = (share * 1000).toLong(), durationMs = 1000,
        updatedAt = at,
    )

    @Test
    fun `a programme from a site opens in the site's player and keeps its own picture`() {
        val item = KinoReader.hallOf(
            """{"films":[{"id":"x00a1b2c3d4","k":"s","n":"Передача","y":2026,"g":["телепередача"],"c":[],"m":null,"r":null,"v":0,"h":0,
              "p":"https://pic.rutube.ru/1.jpg","b":"https://pic.rutube.ru/2.jpg","d":"","s":"studios","w":"mine","yt":["old"],
              "l":["web:https://rutube.ru/play/embed/1","yt:abc","https://a.b/c.mp4"]}]}""",
        ).films.single()
        assertEquals(listOf("https://rutube.ru/play/embed/1", "abc", null), item.links.map(::clipOf))
        assertEquals("https://pic.rutube.ru/1.jpg", item.poster)
        assertEquals("https://pic.rutube.ru/2.jpg", item.still("w1280"))
        assertNull(item.mark)
        assertTrue(item.isMine)
        assertNull("TMDB does not know it", item.tmdbId)
        assertEquals("x00a1b2c3d4" to 2, playedOf(item.playId(2)))
        assertEquals("another one has places of its own", true, item.playId(0) != Film(0).item().playId(0))
    }

    @Test
    fun `what the author added stands after the ten, even one, in the order of the list`() {
        fun mine(n: Int) = KinoItem(
            key = "x$n", isSeries = false, name = "Своё $n", year = 2026, genres = emptyList(), countries = emptyList(),
            minutes = null, mark = null, votes = 0, heat = 0, poster = "/p.jpg", stillPath = null, plot = "", from = KINO_STUDIOS,
            studios = emptyList(), sets = emptyList(), links = listOf("yt:$n"), isMine = true,
        )
        val rest = (1..30).map { Film(it).item() }
        fun added(vararg own: KinoItem) = kinoRows(own.toList() + rest, KinoHall.None, day(2026, 5, 1))
        val rows = added(mine(2), mine(1))
        assertEquals(listOf(KinoRowId.TOP, KinoRowId.ADDED), rows.take(2).map { it.id })
        assertEquals(listOf("x2", "x1"), keys((rows[1] as KinoFilms).items))
        assertEquals(1, (added(mine(1))[1] as KinoFilms).items.size)
        assertTrue(added().none { it.id == KinoRowId.ADDED })
    }

    @Test
    fun `a part's number leads back to its film`() {
        val film = Film(19, links = listOf("yt:a", "yt:b")).item()
        assertTrue(film.playId(0) < 0)
        assertEquals("m19" to 1, playedOf(film.playId(1)))
        assertNull(playedOf(19))
    }

    @Test
    fun `a film goes on with the part left, then the next, then anew`() {
        val film = Film(19, links = listOf("yt:a", "yt:b")).item()
        fun next(vararg places: PlaybackProgressEntity) = nextOf(film, places.associateBy { it.itemId }).let { it.part to it.atMs }
        assertEquals(0 to 0L, next())
        assertEquals(0 to 500L, next(place(film.playId(0), 0.5f, 1)))
        assertEquals(1 to 0L, next(place(film.playId(0), 1f, 1)))
        assertEquals(0 to 0L, next(place(film.playId(0), 1f, 1), place(film.playId(1), 1f, 2)))
    }

    @Test
    fun `what was begun and is not over, the last watched first`() {
        val films = (1..3).map { Film(it).item() }
        val places = films.mapIndexed { i, film -> place(film.playId(0), if (i == 1) 1f else 0.5f, i.toLong()) }
        assertEquals(listOf("m3", "m1"), goingOn(films, places).map { it.item.key })
    }

    @Test
    fun `a film's copies on Rutube go by its parts`() {
        fun film(rt: String) = KinoReader.hallOf(
            """{"films":[{"id":"m1","n":"Фильм","p":"/a.jpg","yt":["a","b","c"]$rt}]}""",
        ).films.single()
        val both = film(""","rt":["web:https://rutube.ru/play/embed/1","",null]""")
        assertEquals("https://rutube.ru/play/embed/1", both.spareOf(0))
        assertNull(both.spareOf(1))
        assertNull(both.spareOf(2))
        assertNull(both.spareOf(3))
        assertNull("of another length", film(""","rt":["web:https://rutube.ru/play/embed/1"]""").spareOf(0))
        assertNull(film("").spareOf(0))
    }
}
