package tv.own.owntv.core.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity

class CinemaTest {
    private var nextId = 1L
    private fun ch(name: String, group: String, logo: String? = null) =
        CinemaChannel(ChannelEntity(id = nextId++, sourceId = 1, name = name, logoUrl = logo, streamUrl = "http://x/$name"), group)

    private fun answer(name: String, poster: String = "/p.jpg", year: Int? = 2000, series: Boolean = true, animation: Boolean = false) =
        CinemaAnswer(at = 1, series = series, poster = poster, year = year, plot = null, name = name, animation = animation)

    @Test
    fun `takes the brand and the quality marks off a name`() {
        assertEquals("Друзья", Cinema.title("VF Друзья HD"))
        assertEquals("Универ", Cinema.title("StrahTV Универ ТВ"))
        assertEquals("Сваты", Cinema.title("Триколор Сваты"))
        assertEquals("Kino", Cinema.title("Kino AM"))
        assertEquals("Блиндаж", Cinema.title("Блиндаж (2024)"))
    }

    @Test
    fun `puts each channel under a genre, cartoons first, and keeps news and sport out`() {
        val items = Cinema.items(
            listOf(
                ch("Liberty Мульт ENG 4K", "Кинозалы"), ch("MM Ужасы HD", "Кинозалы"), ch("MM USSR Комедия HD", "Кинозалы"),
                ch("Дом Кино", "Кино"), ch("Зал 12", "Кинозалы"), ch("Первый канал", "Эфирные"), ch("Матч ТВ", "Спорт"),
            ),
        ) { null }
        assertEquals(
            listOf(CinemaGenre.CARTOONS, CinemaGenre.HORROR, CinemaGenre.SOVIET, CinemaGenre.CHANNELS, CinemaGenre.HALLS),
            items.map { it.genre },
        )
        assertEquals(setOf(CinemaKind.MOVIE), items.map { it.kind }.toSet())
    }

    @Test
    fun `shows one channel from several sources once`() {
        assertEquals(1, Cinema.items(listOf(ch("Дом Кино", "Кино"), ch("Дом Кино HD", "Кино"), ch("Дом Кино", "Кино"))) { null }.size)
    }

    @Test
    fun `moves a hall to Series once TMDB knows its title as a show, with the show's poster`() {
        val a = answer("Друзья", "/friends.jpg", 1994)
        val known = { t: String -> if (t == "Друзья") a else null }
        val items = Cinema.items(listOf(ch("VF Друзья", "Кинозалы", "http://x/logo.png")), known)
        assertEquals(CinemaKind.SERIES, items.single().kind)
        assertEquals(CinemaGenre.SERIES, items.single().genre)
        val card = Cinema.cards(items, known, "https://image.tmdb.org/t/p/w342").single()
        assertEquals("https://image.tmdb.org/t/p/w342/friends.jpg", card.posterUrl)
        assertEquals(1994, card.year)
        assertEquals("Друзья", card.name)
        assertEquals("VF Друзья", card.channelName)
        assertEquals("http://x/logo.png", card.channelLogo)
        // Without an answer there is no card: a channel without a poster is not a film to pick.
        assertEquals(0, Cinema.cards(items, { null }, "").size)
    }

    @Test
    fun `shows one show running on several halls once`() {
        val a = answer("Сваты", "/s.jpg", 2008)
        assertEquals(1, Cinema.items(listOf(ch("Триколор Сваты", "Кинозалы"), ch("VF Сваты", "Кинозалы"))) { if (it == "Сваты") a else null }.size)
    }

    @Test
    fun `puts an animated show under the cartoon series`() {
        val a = answer("Смешарики", animation = true)
        val item = Cinema.items(listOf(ch("Триколор Смешарики", "Кинозалы"))) { if (it == "Смешарики") a else null }.single()
        assertEquals(CinemaKind.SERIES, item.kind)
        assertEquals(CinemaGenre.CARTOON_SERIES, item.genre)
    }

    @Test
    fun `asks TMDB only about names of a show or a film in a round-the-clock hall`() {
        fun of(name: String, group: String = "Кинозалы") = Cinema.lookupTitle(Cinema.items(listOf(ch(name, group))) { null }.single())
        assertEquals("Друзья", of("VF Друзья"))
        assertEquals("Блиндаж", of("Блиндаж (2024)", "Кино"))
        assertNull(of("Дом Кино", "Кино")) // a TV film channel never runs one show
        assertNull(of("MM Ужасы HD")) // a genre
        assertNull(of("BCU Zombie")) // one English word is a genre hall
        assertNull(of("Кинохит")) // a brand
        assertNull(of("Зал 12"))
    }

    @Test
    fun `lists own films first, genres by size, halls last`() {
        val a = answer("x", series = false)
        val items = Cinema.items(
            listOf(ch("Блиндаж (2024)", "Кино"), ch("Сваты", "Кинозалы")),
        ) { a }.map { it.copy(kind = CinemaKind.MOVIE) }
        val cards = Cinema.cards(items, { a }, "") +
            Cinema.cards(items, { a }, "").map { it.copy(id = it.id + "h", genre = CinemaGenre.HALLS) } +
            List(2) { i -> Cinema.cards(items, { a }, "").first().copy(id = "c$i", genre = CinemaGenre.COMEDY) } +
            List(3) { i -> Cinema.cards(items, { a }, "").first().copy(id = "u$i", genre = CinemaGenre.HORROR) }
        assertEquals(
            listOf(CinemaGenre.FILMS, CinemaGenre.HORROR, CinemaGenre.COMEDY, CinemaGenre.HALLS),
            Cinema.categories(cards, CinemaKind.MOVIE).map { it.first },
        )
    }
}
