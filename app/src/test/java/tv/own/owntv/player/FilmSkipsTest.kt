package tv.own.owntv.player

import androidx.compose.ui.input.key.Key
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.kino.SkipMarks
import tv.own.owntv.core.kino.SkipMode

/** When the button stands over the film, and when the part goes by itself. */
class FilmSkipsTest {
    private val place = MutableStateFlow(0L)
    private val length = MutableStateFlow(100_000L)
    private val player = Proxy.newProxyInstance(
        PlaybackEngine::class.java.classLoader, arrayOf(PlaybackEngine::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getPosition" -> place
            "getDuration" -> length
            "seekBy" -> null.also { place.value += args[0] as Long }
            else -> null
        }
    } as PlaybackEngine
    private val skips = FilmSkips(player) {}.apply {
        canShow = true
        begin(SkipMarks.of("""{"d":100,"s":[[10,30,"ad"],[90,100,"ad"]]}"""))
    }

    private fun ok() = skips.keys.takes(Key.DirectionCenter, isDown = true, isAnew = true)

    private fun at(second: Double, isPlaying: Boolean = true) {
        place.value = (second * 1_000).toLong()
        skips.look(second, 100.0, isPlaying)
    }

    @Test
    fun `an ad goes by itself once the button has stood`() {
        at(10.0)
        assertNotNull(skips.offer)
        at(13.0)
        assertEquals(3.0, skips.waited!!, 0.0)
        assertEquals(13_000L, place.value)
        at(14.0)
        assertEquals(30_000L, place.value)
        assertNull(skips.offer)
    }

    @Test
    fun `paused it waits`() {
        at(10.0)
        at(14.0, isPlaying = false)
        assertEquals(14_000L, place.value)
    }

    @Test
    fun `come back to, it only has the button`() {
        at(10.0)
        at(14.0)
        at(30.0)
        at(12.0)
        assertNotNull(skips.offer)
        assertNull(skips.waited)
        at(20.0)
        assertEquals(20_000L, place.value)
    }

    @Test
    fun `put away, the part plays on till it is met again`() {
        at(10.0)
        skips.keep()
        at(20.0)
        assertNull(skips.offer)
        at(40.0)
        at(10.0)
        assertNotNull(skips.offer)
    }

    @Test
    fun `a part to the end leaves the last second and never goes by itself`() {
        at(90.0)
        at(96.0)
        assertNull(skips.waited)
        assertEquals(96_000L, place.value)
        assertTrue(ok())
        assertEquals(99_000L, place.value)
    }

    @Test
    fun `a key taken by the buttons is theirs till it is let go, one held since before them is not`() {
        at(10.0)
        assertFalse("wound past", skips.keys.takes(Key.DirectionRight, isDown = true, isAnew = false))
        assertTrue(ok())
        assertNull(skips.offer)
        assertTrue("held on", skips.keys.takes(Key.DirectionCenter, isDown = true, isAnew = false))
        assertTrue("let go", skips.keys.takes(Key.DirectionCenter, isDown = false, isAnew = false))
        assertFalse(ok())
    }

    @Test
    fun `a window closed over the controls does not call the remote back to the buttons`() {
        skips.keys.raise(true)
        at(10.0)
        assertEquals(SkipKey.SKIP, skips.keys.lit)
        assertTrue(skips.keys.takes(Key.DirectionDown, isDown = true, isAnew = true))
        skips.canShow = false
        at(11.0)
        skips.canShow = true
        at(12.0)
        assertNotNull(skips.offer)
        assertNull(skips.keys.lit)
        skips.keys.raise(false)
        assertEquals("nowhere else to be", SkipKey.SKIP, skips.keys.lit)
    }

    @Test
    fun `what was not chosen is not offered`() {
        skips.mode = SkipMode.INTROS
        at(10.0)
        assertNull(skips.offer)
        assertFalse(ok())
        skips.mode = SkipMode.ASK
        at(10.0)
        assertNotNull(skips.offer)
        assertNull(skips.waited)
    }
}
