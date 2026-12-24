package tv.own.owntv.features.live

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun aChannelWithoutAProgrammeIsReadAgainWhileTheGuideArrives() = runBlocking {
        val answers = ArrayDeque(listOf(null, null, on("news", 10L)))
        val arrival = GuideArrival(MutableStateFlow(true), everyMs = 1L)
        val seen = flow { followGuide(7L, arrival = arrival) { answers.removeFirst() } }.take(3).toList()
        assertEquals(listOf(null, null, "news"), seen.map { it.second?.now?.title })
    }

    @Test
    fun withNoGuideComingItIsNotReadAgainUntilOneDoes() = runBlocking {
        val coming = MutableStateFlow(true)
        val arrival = GuideArrival(coming, everyMs = 0L)
        arrival.next()
        coming.value = false
        // Once more after the download, for its last batch.
        arrival.next()
        val waiting = launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) { arrival.next() }
        assertTrue(waiting.isActive)
        coming.value = true
        waiting.join()
        assertFalse(waiting.isActive)
    }

    @Test
    fun aLookupAtLaunchWaitsForTheMatchesButNotForEver() = runBlocking {
        val read = MutableStateFlow<String?>(null)
        launch {
            delay(20)
            read.value = "matches"
        }
        assertEquals("matches", read.loadedWithin(5_000))
        assertEquals(null, MutableStateFlow<String?>(null).loadedWithin(20))
    }
}
