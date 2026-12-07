package tv.own.owntv.features.live

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry

class GuideFollowTest {
    private fun on(title: String, stopMs: Long) = EpgNowNext(XtEpgEntry(title, null, 0L, stopMs), null)

    @Test
    fun theGuideIsReadAgainWhenTheProgrammeEnds() = runBlocking {
        val answers = ArrayDeque(listOf(on("news", 10L), on("film", 20L), null))
        val seen = flow { followGuide(7L, now = { 100L }, minWaitMs = 1L) { answers.removeFirst() } }.toList()
        assertEquals(listOf("news", "film", null), seen.map { it.second?.now?.title })
        assertEquals(listOf(7L, 7L, 7L), seen.map { it.first })
    }
}
