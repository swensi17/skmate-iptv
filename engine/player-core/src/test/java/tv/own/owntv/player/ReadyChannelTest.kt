package tv.own.owntv.player

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long the second connection of a channel held ready lasts. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadyChannelTest {
    private val over = CountDownLatch(1)
    private val asked = AtomicInteger()

    /** A server that takes the request and says nothing yet. */
    private val client = OkHttpClient.Builder().addInterceptor {
        asked.incrementAndGet()
        over.await(WAIT_S, TimeUnit.SECONDS)
        throw IOException("over")
    }.build()

    @After fun letGo() = over.countDown()

    @Test fun aChannelNotOpenedIsLetGo() = runTest {
        val ready = ready()
        ready.soon(TARGET, KEEP_MS, ReadyChannel.REST_MS) { true }
        advanceTimeBy(ReadyChannel.REST_MS + 1)
        assertTrue(ready.holding)
        advanceTimeBy(ReadyChannel.HOLD_MS + 1)
        assertFalse(ready.holding)
    }

    @Test fun askedForAgainItIsStillLetGoInTheEnd() = runTest {
        val ready = ready()
        ready.soon(TARGET, KEEP_MS, ReadyChannel.REST_MS) { true }
        advanceTimeBy(ReadyChannel.REST_MS + 1)
        ready.soon(TARGET, KEEP_MS, ReadyChannel.REST_MS) { true }
        advanceTimeBy(ReadyChannel.HOLD_MS - 1)
        assertTrue("its time started anew", ready.holding)
        advanceTimeBy(2)
        assertFalse(ready.holding)
    }

    @Test fun nothingIsAskedForBesideAPictureThatStalls() = runTest {
        val ready = ready()
        ready.soon(TARGET, KEEP_MS, ReadyChannel.REST_MS) { false }
        advanceTimeBy(ReadyChannel.REST_MS + 1)
        assertFalse(ready.holding)
        assertEquals(0, asked.get())
    }

    @Test fun letGoBeforeItsTimeItNeverStarts() = runTest {
        val ready = ready()
        ready.soon(TARGET, KEEP_MS, ReadyChannel.REST_MS) { true }
        ready.cancel()
        advanceTimeBy(ReadyChannel.HOLD_MS)
        assertFalse(ready.holding)
        assertEquals(0, asked.get())
    }

    private fun TestScope.ready() = ReadyChannel(backgroundScope, { client }, { "agent" })

    private companion object {
        val TARGET = ReadyChannel.Target("http://tv.example/live/7.ts", null, emptyMap())
        const val KEEP_MS = 1_000L
        const val WAIT_S = 5L
    }
}
