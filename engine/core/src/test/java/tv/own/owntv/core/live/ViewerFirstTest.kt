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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.sync.work.TAG_AUTOMATIC
import tv.own.owntv.core.sync.work.showsAsSyncing

@OptIn(ExperimentalCoroutinesApi::class)
class ViewerFirstTest {
    private val watch = WatchSession()

    private val notes = object : WaitNotes {
        val kept = HashMap<String, Wait>()

        override fun of(job: String): Wait? = kept[job]

        override fun put(job: String, wait: Wait) {
            kept[job] = wait
        }
    }

    /** A new one is a new launch of the app: only [notes] outlive it. */
    private fun TestScope.viewerFirst() = ViewerFirst(watch, notes, wallClock = { currentTime }) { currentTime }

    private suspend fun ViewerFirst.turn(attempt: Int = 0, lastSyncAt: Long? = LONG_AGO) = awaitTurn("guide", lastSyncAt, attempt)

    @Test
    fun `a refresh starts two and a half minutes after the app opened`() = runTest {
        val first = viewerFirst()
        assertNotNull(first.turn())
        assertEquals(150_000L, currentTime)
    }

    @Test
    fun `coming back to the app counts as opening it`() = runTest {
        val first = viewerFirst()
        advanceTimeBy(3_600_000)
        first.opened()
        assertNotNull(first.turn())
        assertEquals(3_750_000L, currentTime)
    }

    @Test
    fun `a source with nothing stored does not wait`() = runTest {
        assertNotNull(viewerFirst().turn(lastSyncAt = null))
        assertEquals(0L, currentTime)
    }

    @Test
    fun `it begins as soon as the channel is closed`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        launch { kotlinx.coroutines.delay(200_000); watch.close(1) }
        assertNotNull(first.turn())
        assertEquals(200_000L, currentTime)
    }

    @Test
    fun `it begins when the app is left with the player open`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        launch { kotlinx.coroutines.delay(200_000); first.left() }
        assertNotNull(first.turn())
        assertEquals(200_000L, currentTime)
    }

    @Test
    fun `back on the screen the open player counts again`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        first.left()
        first.returned()
        assertNull(first.turn())
    }

    @Test
    fun `under endless playback it is put off, but not for ever`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        var runs = 0
        while (first.turn(attempt = runs) == null) {
            assertTrue("one run must end before the system stops it", currentTime <= ++runs * 540_000L)
            advanceTimeBy(300_000)
        }
        assertTrue("${currentTime / 60_000} min", currentTime in 40 * 60_000L..50 * 60_000L)
    }

    @Test
    fun `between portions it gives way to the picture for a while`() = runTest {
        val pauses = viewerFirst().pauses(ViewerFirst.PAUSES_MS)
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
    fun `a download beside a playing channel keeps to its pace`() = runTest {
        val first = viewerFirst()
        withContext(first.pauses(0L)) {
            paceUnderViewer(1024 * 1024)
            assertEquals("nothing plays", 0L, currentTime)
            watch.open(1)
            repeat(10) { paceUnderViewer(160 * 1024) }
            assertEquals(10_000L, currentTime)
            first.left()
            paceUnderViewer(1024 * 1024)
            assertEquals("nobody watches", 10_000L, currentTime)
        }
        first.returned()
        paceUnderViewer(1024 * 1024)
        assertEquals("asked for by hand", 10_000L, currentTime)
    }

    @Test
    fun `two downloads share one pace`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        repeat(2) { launch(first.pauses(0L)) { repeat(5) { paceUnderViewer(160 * 1024) } } }
        testScheduler.advanceUntilIdle()
        assertEquals(10_000L, currentTime)
    }

    @Test
    fun `runs spent waiting are not failures`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        repeat(3) { assertNull(first.turn(attempt = it)) }
        watch.close(1)
        assertEquals(0, first.turn(attempt = 3)?.failures)
        assertEquals(1, first.turn(attempt = 4)?.failures)
    }

    @Test
    fun `a new job does not inherit the waits of the last one`() = runTest {
        val first = viewerFirst()
        watch.open(1)
        repeat(3) { assertNull(first.turn(attempt = it)) }
        watch.close(1)
        assertEquals(0, first.turn(attempt = 0)?.failures)
        assertEquals(2, first.turn(attempt = 2)?.failures)
    }

    @Test
    fun `short evenings in front of the TV add up`() = runTest {
        watch.open(1)
        assertNull(viewerFirst().turn())
        advanceTimeBy(24 * 3_600_000L)
        val nextDay = currentTime
        assertNotNull(viewerFirst().turn())
        assertEquals("only the opening is waited out", 150_000L, currentTime - nextDay)
    }

    @Test
    fun `a wait is over once the source was refreshed`() = runTest {
        watch.open(1)
        assertNull(viewerFirst().turn())
        advanceTimeBy(24 * 3_600_000L)
        assertNull(viewerFirst().turn(lastSyncAt = currentTime - 3_600_000L))
    }

    @Test
    fun `the wait and the pauses together leave a run time to work`() = runTest {
        watch.open(1)
        launch { kotlinx.coroutines.delay(200_000); watch.close(1) }
        val turn = checkNotNull(viewerFirst().turn())
        watch.open(1)
        withContext(turn.pauses) { repeat(1_000) { yieldToViewer() } }
        assertEquals(240_000L, currentTime)
    }

    @Test
    fun `a refresh that broke off goes on without pauses`() = runTest {
        val turn = checkNotNull(viewerFirst().turn(attempt = 1))
        watch.open(1)
        withContext(turn.pauses) { yieldToViewer() }
        assertEquals(150_000L, currentTime)
    }

    @Test
    fun `a pressed key puts the next portion off until the remote is left alone`() = runTest {
        val first = viewerFirst()
        withContext(first.pauses(ViewerFirst.PAUSES_MS)) {
            yieldToViewer()
            assertEquals(0L, currentTime)
            first.touched()
            launch { kotlinx.coroutines.delay(3_000); first.touched() }
            yieldToViewer()
            assertEquals(7_000L, currentTime)
        }
    }

    @Test
    fun `endless pressing does not stop the refresh for good`() = runTest {
        val first = viewerFirst()
        val fingers = launch { while (true) { first.touched(); kotlinx.coroutines.delay(1_000) } }
        withContext(first.pauses(ViewerFirst.PAUSES_MS)) { repeat(1_000) { runCurrent(); yieldToViewer() } }
        fingers.cancel()
        assertEquals(240_000L, currentTime)
    }

    @Test
    fun `a refresh does not begin under the fingers`() = runTest {
        val first = viewerFirst()
        launch { repeat(100) { first.touched(); kotlinx.coroutines.delay(2_000) } }
        assertNotNull(first.turn())
        assertEquals(202_000L, currentTime)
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
        val automatic = async { withContext(first.pauses(ViewerFirst.PAUSES_MS)) { yieldToViewer(); currentTime } }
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

    private companion object {
        const val LONG_AGO = -1_000_000_000L
    }
}
