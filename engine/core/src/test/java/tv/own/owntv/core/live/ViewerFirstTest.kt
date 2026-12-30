package tv.own.owntv.core.live

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.sync.work.TAG_AUTOMATIC
import tv.own.owntv.core.sync.work.showsAsSyncing

@OptIn(ExperimentalCoroutinesApi::class)
class ViewerFirstTest {
    private val watch = WatchSession()

    private fun TestScope.viewerFirst() = ViewerFirst(watch) { currentTime }

    @Test
    fun `a refresh starts two and a half minutes after the app opened`() = runTest {
        val first = viewerFirst()
        assertTrue(first.awaitTurn("guide", hasData = true))
        assertEquals(150_000L, currentTime)
    }

    @Test
    fun `coming back to the app counts as opening it`() = runTest {
        val first = viewerFirst()
        advanceTimeBy(3_600_000)
        first.opened()
        assertTrue(first.awaitTurn("guide", hasData = true))
        assertEquals(3_750_000L, currentTime)
    }

    @Test
    fun `a source with nothing stored does not wait`() = runTest {
        assertTrue(viewerFirst().awaitTurn("playlist", hasData = false))
        assertEquals(0L, currentTime)
    }

    @Test
    fun `it begins as soon as the channel is closed`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        launch { kotlinx.coroutines.delay(200_000); watch.close(1) }
        assertTrue(first.awaitTurn("guide", hasData = true))
        assertEquals(200_000L, currentTime)
    }

    @Test
    fun `under endless playback it is put off, but not for ever`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        var runs = 0
        while (!first.awaitTurn("guide", hasData = true)) {
            assertTrue("one run must end before the system stops it", currentTime <= ++runs * 540_000L)
            advanceTimeBy(300_000)
        }
        assertTrue("${currentTime / 60_000} min", currentTime in 40 * 60_000L..50 * 60_000L)
    }

    @Test
    fun `between portions it gives way to the picture for a while`() = runTest {
        val pauses = viewerFirst().pauses()
        withContext(pauses) {
            yieldToViewer()
            assertEquals("nothing plays", 0L, currentTime)
            watch.open(1)
            yieldToViewer()
            assertEquals(15_000L, currentTime)
            repeat(1_000) { yieldToViewer() }
        }
        assertEquals("the pauses have an end", 240_000L, currentTime)
    }

    @Test
    fun `a refresh asked for by hand has no pauses`() = runTest {
        watch.open(1)
        yieldToViewer()
        assertEquals(0L, currentTime)
    }

    @Test
    fun `whoever pressed the button does not wait for the pause to end`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        val automatic = async { withContext(first.pauses()) { yieldToViewer(); currentTime } }
        advanceTimeBy(1_000)
        launch { first.asked { automatic.await() } }
        runCurrent()
        assertEquals(1_000L, automatic.await())
    }

    @Test
    fun `a refresh waiting for its turn is not shown as running`() {
        assertFalse(showsAsSyncing(setOf(TAG_AUTOMATIC), noProgress = true))
        assertTrue(showsAsSyncing(setOf(TAG_AUTOMATIC), noProgress = false))
        assertTrue(showsAsSyncing(setOf("epg-sync"), noProgress = true))
    }
}
