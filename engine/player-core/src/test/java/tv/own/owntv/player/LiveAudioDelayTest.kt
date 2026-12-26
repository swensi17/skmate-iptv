package tv.own.owntv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveAudioDelayTest {

    private val base = MutableStateFlow(0)
    private val output = MutableStateFlow(0)
    private val saved = HashMap<String, Int>()
    private var changes = 0

    private fun TestScope.delay() = LiveAudioDelay(
        scope = backgroundScope,
        base = base,
        output = output,
        remembered = { saved[it] },
        remember = { key, ms -> if (ms == null) saved.remove(key) else saved[key] = ms },
        onChange = { changes++ },
    )

    @Test
    fun `the settings value and the output's extra add up`() = runTest(UnconfinedTestDispatcher()) {
        base.value = 100
        output.value = 40
        val delay = delay()
        assertEquals(100, delay.ms.value)
        assertEquals(140_000L, delay.totalUs)
    }

    @Test
    fun `a nudge lasts until the next channel`() = runTest(UnconfinedTestDispatcher()) {
        base.value = 50
        val delay = delay()
        delay.open("a")
        delay.adjust(-75)
        assertEquals(-25, delay.ms.value)
        delay.open("b")
        assertEquals(50, delay.ms.value)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `the same channel opened again keeps its nudge`() = runTest(UnconfinedTestDispatcher()) {
        val delay = delay()
        delay.open("a")
        delay.adjust(200)
        delay.open("a")
        assertEquals(200, delay.ms.value)
    }

    @Test
    fun `a remembered shift comes back and follows later nudges`() = runTest(UnconfinedTestDispatcher()) {
        val delay = delay()
        delay.open("a")
        delay.adjust(150)
        delay.toggleRemember()
        delay.open("b")
        assertFalse(delay.isRemembered.value)
        delay.open("a")
        assertTrue(delay.isRemembered.value)
        assertEquals(150, delay.ms.value)
        delay.adjust(25)
        assertEquals(175, saved["a"])
    }

    @Test
    fun `forgetting goes back to the settings value`() = runTest(UnconfinedTestDispatcher()) {
        base.value = 25
        saved["a"] = 300
        val delay = delay()
        delay.open("a")
        assertEquals(300, delay.ms.value)
        delay.toggleRemember()
        assertEquals(25, delay.ms.value)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `a change in the settings does not touch a remembered channel`() = runTest(UnconfinedTestDispatcher()) {
        saved["a"] = 300
        val delay = delay()
        delay.open("a")
        base.value = 75
        assertEquals(300, delay.ms.value)
        delay.open("b")
        assertEquals(75, delay.ms.value)
    }

    @Test
    fun `it stops at five seconds and tells the player only about a change`() = runTest(UnconfinedTestDispatcher()) {
        val delay = delay()
        delay.open("a")
        delay.adjust(9_000)
        assertEquals(LiveAudioDelay.LIMIT_MS, delay.ms.value)
        val before = changes
        delay.adjust(25)
        assertEquals(before, changes)
    }
}
