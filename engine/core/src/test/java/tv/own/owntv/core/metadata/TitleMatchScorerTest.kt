package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleMatchScorerTest {
    @Test
    fun `a Russian name answered in other letters is told by its year`() {
        fun hit(id: Int, title: String, year: Int, popularity: Double) = MetadataSearchResult(
            tmdbId = id, type = MetadataType.MOVIE, title = title, originalTitle = title, year = year, overview = null, posterPath = null, popularity = popularity,
        )
        val hits = listOf(hit(1, "Interstellar Wars", 2016, 9.0), hit(2, "Interstellar: Making of", 2014, 1.0), hit(3, "Interstellar", 2014, 50.0))
        assertEquals(3, TitleMatchScorer.byYear("Интерстеллар", 2014, hits)?.tmdbId)
        assertNull(TitleMatchScorer.byYear("Интерстеллар", null, hits))
        assertNull(TitleMatchScorer.byYear("Interstellar", 2014, hits))
        assertNull(TitleMatchScorer.byYear("Интерстеллар", 2014, listOf(hit(4, "Другое кино", 2014, 5.0))))
    }


    private fun score(query: String, title: String) = TitleMatchScorer.score(query, null, title, null, null)

    @Test
    fun spellingAndSignsDoNotLowerAMatch() {
        assertEquals(1.0, score("Елки 3", "Ёлки 3"), 0.0)
        assertEquals(1.0, score("Mr Robot", "Mr. Robot"), 0.0)
        assertEquals(1.0, score("SWAT", "S.W.A.T."), 0.0)
        assertEquals(1.0, score("Spider Man", "Spider-Man"), 0.0)
    }

    @Test
    fun anotherTitleIsStillAnotherTitle() {
        assertTrue(score("Mr Robot", "Mr. Bean") < 0.5)
        assertEquals(0.0, score("Дюна", "Титаник"), 0.0)
    }
}
