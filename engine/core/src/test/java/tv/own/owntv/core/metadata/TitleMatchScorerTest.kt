package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleMatchScorerTest {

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
