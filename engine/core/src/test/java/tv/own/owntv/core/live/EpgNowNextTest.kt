package tv.own.owntv.core.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.parser.XtEpgEntry

class EpgNowNextTest {
    private val news = XtEpgEntry("news", null, 100L, 200L)

    @Test
    fun anAnswerEndsWithItsProgramme() {
        val guide = EpgNowNext(news, null)
        assertTrue(guide.holdsAt(199L))
        assertFalse(guide.holdsAt(200L))
    }

    @Test
    fun aGapEndsWhenTheNextOneBegins() {
        val guide = EpgNowNext(null, news)
        assertTrue(guide.holdsAt(99L))
        assertFalse(guide.holdsAt(100L))
    }
}
