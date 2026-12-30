package tv.own.owntv.core.picks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreRulesTest {
    private fun film(name: String, year: Int, votes: Int = 0, type: String = "movie") =
        """{"id":$year,"media_type":"$type","title":"$name","original_title":"$name","release_date":"$year-01-01","vote_count":$votes}"""

    private fun own(id: Long, name: String, year: Int? = null) = PickSource(id, 1, name, name, year, null, null)

    private val library = listOf(
        own(1, "Матрица", 1999), own(2, "Матрица Перезагрузка", 2003), own(3, "Матрица: Перезагрузка", 2003),
        own(4, "Джон Уик", 2014), own(5, "Дюна", 1984), own(6, "Константин"),
    )

    private fun found(films: List<KnownFilm>) = LibraryMatch(films).also { library.forEach(it::offer) }.found().map { it.second }

    @Test
    fun `an actor's films are the library's own, the best known first and once each`() {
        val body = """{"cast":[${film("Константин", 2005, 1)},${film("Дюна", 2021, 7)},${film("Матрица: Перезагрузка", 2003, 8)},""" +
            """${film("Матрица", 1999, 9)},${film("Джон Уик", 2014, 5)},{"id":7,"media_type":"tv","name":"Матрица"}]}"""
        val credits = MoreRules.creditsOf(series = false, body)
        assertEquals(listOf(1999, 2003, 2021, 2014, 2005), credits.map { it.year })
        assertEquals("another film of the name and the page's own are left out", listOf(2L, 4L, 6L), found(MoreRules.without(credits, "Матрица", 1999)))
        assertEquals(1, MoreRules.creditsOf(series = true, body).size)
    }

    @Test
    fun `a film named by two lists is still found without a year`() {
        val twice = FilmCatalog.filmsOf(false, """{"results":[${film("Константин", 2005)},${film("Константин", 2005)}]}""")
        assertEquals(listOf(6L), found(twice))
    }

    @Test
    fun `the parts go by year and the rest is read from one answer`() {
        assertEquals(listOf(1999, 2003), MoreRules.partsOf("""{"parts":[${film("Б", 2003)},${film("А", 1999)}]}""").map { it.year })
        val links = MoreRules.linksOf(
            false,
            """{"belongs_to_collection":{"id":9},"genres":[{"id":28,"name":"боевик"}],"recommendations":{"results":[${film("Б", 2003)}]},""" +
                """"similar":{"results":[${film("А", 1999)}]}}""",
        )
        assertEquals(9, links.collection)
        assertEquals(listOf(28), links.genres)
        assertEquals(listOf(2003, 1999), links.like.map { it.year })
        val bare = MoreRules.linksOf(false, """{"belongs_to_collection":null}""")
        assertNull(bare.collection)
        assertTrue(bare.like.isEmpty())
    }

    @Test
    fun `a cast without numbers is found by its names`() {
        val body = """{"cast":[{"id":5,"name":"Киану Ривз"},{"id":6,"name":"Керри-Энн Мосс"}]}"""
        assertEquals(6, MoreRules.personIn(body, "Керри-Энн Мосс"))
        assertNull(MoreRules.personIn(body, "Другой"))
    }
}
