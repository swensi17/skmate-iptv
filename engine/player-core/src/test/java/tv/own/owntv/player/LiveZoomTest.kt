package tv.own.owntv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveZoomTest {

    private val base = MutableStateFlow(ZoomMode.FIT)
    private val saved = HashMap<String, ZoomMode>()

    private fun TestScope.zoom() = LiveZoom(
        scope = backgroundScope,
        base = base,
        remembered = { saved[it] },
        remember = { key, mode -> saved[key] = mode },
    )

    @Test
    fun `a shape chosen on a channel stays with it alone`() = runTest(UnconfinedTestDispatcher()) {
        val zoom = zoom()
        zoom.open("a")
        zoom.choose(ZoomMode.STRETCH)
        assertEquals(ZoomMode.STRETCH, zoom.mode.value)
        zoom.open("b")
        assertEquals(ZoomMode.FIT, zoom.mode.value)
        zoom.open("a")
        assertEquals(ZoomMode.STRETCH, zoom.mode.value)
    }

    @Test
    fun `it is there after the app was closed`() = runTest(UnconfinedTestDispatcher()) {
        zoom().run { open("a"); choose(ZoomMode.FORCE_4_3) }
        val later = zoom()
        later.open("a")
        assertEquals(ZoomMode.FORCE_4_3, later.mode.value)
    }

    @Test
    fun `the settings speak for every other channel`() = runTest(UnconfinedTestDispatcher()) {
        base.value = ZoomMode.FILL
        val zoom = zoom()
        zoom.open("a")
        assertEquals(ZoomMode.FILL, zoom.mode.value)
        zoom.choose(ZoomMode.FIT)
        base.value = ZoomMode.STRETCH
        assertEquals(ZoomMode.FIT, zoom.mode.value)
        zoom.open("b")
        assertEquals(ZoomMode.STRETCH, zoom.mode.value)
    }

    @Test
    fun `a shape shown for now is not kept`() = runTest(UnconfinedTestDispatcher()) {
        val zoom = zoom()
        zoom.open("a")
        zoom.show(ZoomMode.FILL)
        zoom.open("b")
        assertEquals(ZoomMode.FIT, zoom.mode.value)
        assertTrue(saved.isEmpty())
    }
}
