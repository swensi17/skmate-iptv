package tv.own.owntv.core.live

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveRevivalTest {
    private val picture = MutableStateFlow(playing(1))
    private val online = MutableStateFlow(true)
    private var retries = 0

    private fun playing(id: Long) = LiveRevival.Picture(id, playing = true, failed = false)
    private fun failed(id: Long) = LiveRevival.Picture(id, playing = false, failed = true)

    private fun TestScope.start(maxTries: Int = 10) {
        backgroundScope.launch { LiveRevival(EVERY, maxTries) { retries++ }.watch(picture, online) }
        settle()
    }

    private fun TestScope.settle() = advanceTimeBy(LiveRevival.PLAYED_AFTER_MS + 1)

    @Test
    fun `a dropped channel comes back when the network returns`() = runTest {
        start()
        online.value = false
        picture.value = failed(1)
        advanceTimeBy(EVERY * 5)
        assertEquals("nothing to open without a network", 0, retries)
        online.value = true
        runCurrent()
        assertEquals(1, retries)
    }

    @Test
    fun `an outage the box cannot see is tried once a minute`() = runTest {
        start()
        picture.value = failed(1)
        advanceTimeBy(EVERY - 1)
        assertEquals(0, retries)
        advanceTimeBy(2)
        assertEquals(1, retries)
        advanceTimeBy(EVERY)
        assertEquals(2, retries)
    }

    @Test
    fun `a channel that never played is left alone`() = runTest {
        start()
        picture.value = failed(2)
        advanceTimeBy(EVERY * 3)
        assertEquals(0, retries)
    }

    @Test
    fun `the last channel's picture does not count for the next one`() = runTest {
        start()
        picture.value = playing(2)
        advanceTimeBy(500)
        picture.value = failed(2)
        advanceTimeBy(EVERY * 3)
        assertEquals(0, retries)
    }

    @Test
    fun `moving to another channel ends the tries`() = runTest {
        start()
        picture.value = failed(1)
        runCurrent()
        picture.value = playing(2)
        advanceTimeBy(EVERY * 3)
        assertEquals(0, retries)
    }

    @Test
    fun `the tries run out and are earned back by playing`() = runTest {
        start(maxTries = 2)
        picture.value = failed(1)
        advanceTimeBy(EVERY * 9)
        assertEquals(2, retries)
        picture.value = playing(1)
        settle()
        picture.value = failed(1)
        advanceTimeBy(EVERY * 9)
        assertEquals(4, retries)
    }

    private companion object {
        const val EVERY = 60_000L
    }
}
