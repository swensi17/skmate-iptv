package tv.own.owntv.core.picks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickSorterTest {

    private val now = 1_767_000_000_000L
    private val day = 86_400_000L

    private fun known(name: String, year: Int?, mark: Double = 0.0, genre: Int = 1, place: Int? = null) =
        KnownFilm(listOf(plainName(name)), year, listOf(genre), mark, "/$year.jpg", place)

    private fun film(id: Long, name: String, year: Int? = null, rating: Double? = null, addedAt: Long? = null) =
        PickSource(id, id % 7, name, name, year, rating, addedAt)

    private fun catalog(vararg films: KnownFilm) = FilmCatalog(now, mapOf(1 to "драма", 2 to "боевик"), films.toList())

    private fun rows(catalog: FilmCatalog?, films: List<PickSource>): List<PickedRow> =
        PickSorter(catalog, now, 2026).also { s -> films.forEach(s::offer) }.rows()

    @Test
    fun `a name is found without its signs`() {
        val dune = known("Дюна: Часть вторая", 2024)
        val swat = known("S.W.A.T.", 2003)
        val catalog = catalog(dune, swat, known("Ёлки", 2010))
        assertEquals(dune, catalog.find("Дюна Часть вторая", 2024))
        assertEquals(dune, catalog.find("Dune Part Two / Дюна. Часть вторая", 2023))
        assertEquals(swat, catalog.find("SWAT", null))
        assertEquals("елки", catalog.find("Елки", null)?.names?.single())
        assertNull(catalog.find("Дюна Часть вторая", 2020))
        assertNull(catalog.find("Дюна", 2024))
    }

    @Test
    fun `one name of two films needs a year`() {
        val old = known("Дюна", 1984)
        val new = known("Дюна", 2021)
        assertNull(catalog(old, new).find("Дюна", null))
        assertEquals(new, catalog(old, new).find("Дюна", 2022))
    }

    @Test
    fun `rows are in their order and one film stands once`() {
        val names = (1..30).map { "Фильм $it" }
        val catalog = catalog(
            *names.mapIndexed { i, n -> known(n, 2000 + i, mark = 5.0 + i / 10.0, place = if (i < 8) 8 - i else null) }.toTypedArray(),
        )
        val films = names.flatMapIndexed { i, n -> listOf(film(i * 2L, n, 2000 + i), film(i * 2L + 1, n, 2000 + i)) }
        val rows = rows(catalog, films)
        assertEquals(listOf(PickKind.NOW, PickKind.GENRE), rows.map { it.kind })
        assertEquals(listOf(14L, 12L, 10L), rows[0].ids.take(3))
        assertEquals("Драма", rows[1].genre)
        assertEquals(58L, rows[1].ids.first())
        assertEquals(30, rows[1].ids.size)
    }

    @Test
    fun `without a catalogue the playlist itself gives rows`() {
        val films = (0L until 60L).map { i ->
            film(
                i, "Имя $i", year = if (i < 10) 2025 + (i % 2).toInt() else 1990,
                rating = if (i in 20..29) 8.0 + i / 100.0 else 40.0,
                addedAt = if (i in 30..39) now - i * day else now - 400 * day,
            )
        }
        val rows = rows(null, films)
        assertEquals(listOf(PickKind.NEW, PickKind.ADDED, PickKind.BEST), rows.map { it.kind })
        assertEquals(1L, rows[0].ids.first())
        assertEquals(30L, rows[1].ids.first())
        assertEquals(29L, rows[2].ids.first())
    }

    @Test
    fun `a small playlist and a library filled in one day`() {
        assertTrue(rows(null, (0L until 23L).map { film(it, "Имя $it", 2026) }).isEmpty())
        val day = (0L until 60L).map { film(it, "Имя $it", 1990, addedAt = now - day) }
        assertTrue(rows(null, day).isEmpty())
    }

    @Test
    fun `a row of fewer than six is not shown`() {
        val films = (0L until 50L).map { film(it, "Имя $it", if (it < 5) 2026 else 1990) }
        assertTrue(rows(null, films).isEmpty())
    }

    @Test
    fun `the pages of TMDB`() {
        val page = """{"results":[
            {"id":1,"title":"Дюна","original_title":"Dune","release_date":"2021-09-15","genre_ids":[1],
             "vote_count":900,"vote_average":7.786,"poster_path":"/d.jpg"},
            {"id":2,"title":"X","adult":true},
            {"id":3,"title":"Малый","original_title":"Малый","release_date":"","vote_count":5,"vote_average":10}]}"""
        val films = FilmCatalog.filmsOf(false, page)
        assertEquals(listOf(listOf("дюна", "dune"), listOf("малый")), films.map { it.names })
        assertEquals(7.8, films[0].mark, 0.0)
        assertEquals(0.0, films[1].mark, 0.0)
        assertNull(films[1].year)

        val whole = FilmCatalog(5, mapOf(1 to "драма"), FilmCatalog.merge(listOf(films, films), weekly = 1))
        val back = FilmCatalog.fromJson(whole.toJson())!!
        assertEquals(listOf(0, 1), back.films.map { it.place })
        assertEquals("/d.jpg", back.find("Dune", 2021)?.poster)
        assertEquals("драма", back.genres[1])
        assertNull(FilmCatalog.fromJson("нет"))
    }

    @Test
    fun `five thousand films are gone through at once`() {
        val catalog = FilmCatalog(now, mapOf(1 to "драма"), (0 until 460).map { known("Известный: фильм $it", 1980 + it % 45, 8.0) })
        val films = (0L until 5_000L).map { film(it, "Известный фильм $it / Known film $it", 1980 + (it % 45).toInt(), addedAt = now) }
        rows(catalog, films) // the machine warms up
        val start = System.nanoTime()
        val rows = rows(catalog, films)
        val ms = (System.nanoTime() - start) / 1_000_000
        println("5000 films against 460: $ms ms")
        assertTrue(rows.isNotEmpty())
        assertTrue("$ms ms", ms < 500)
    }
}
