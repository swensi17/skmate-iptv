package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.parser.XtEpgEntry

class NowPlayingAnswersTest {
    private fun entry(title: String, start: Long, stop: Long) = XtEpgEntry(title, null, start, stop)

    @Test fun `what was found replaces what was known`() {
        val found = mapOf(1L to entry("new", 50, 90))
        val answers = nowPlayingAnswers(listOf(1L), found, mapOf(1L to entry("old", 0, 50)), 60)
        assertEquals("new", answers[1L]?.title)
    }

    @Test fun `a programme still on is kept when the stored guide does not have it`() {
        val answers = nowPlayingAnswers(listOf(1L), emptyMap(), mapOf(1L to entry("short guide", 0, 100)), 60)
        assertEquals("short guide", answers[1L]?.title)
    }

    @Test fun `a programme that ended is not kept, and only the channels asked about are answered`() {
        val known = mapOf(1L to entry("over", 0, 60), 2L to entry("other", 0, 100))
        assertEquals(mapOf(1L to null, 3L to null), nowPlayingAnswers(listOf(1L, 3L), emptyMap(), known, 60))
    }
}
