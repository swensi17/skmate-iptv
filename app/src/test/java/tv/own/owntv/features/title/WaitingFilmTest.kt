package tv.own.owntv.features.title

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The film under its own page: its button always starts it, Back leaves it as the viewer had it. */
class WaitingFilmTest {
    private val playing = MutableStateFlow(false)
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private fun page(wasOn: Boolean): WaitingFilm {
        val film = WaitingFilm(wasOn, playing) { playing.value = !playing.value }
        scope.launch { film.hold() }
        return film
    }

    @After
    fun close() = scope.cancel()

    @Test
    fun `it stands under the page and goes on after Back`() {
        playing.value = true
        val film = page(wasOn = true)
        assertFalse(playing.value)
        film.leave { }
        assertTrue(playing.value)
    }

    @Test
    fun `paused by the viewer, it starts by the button only`() {
        page(wasOn = false).leave { }
        assertFalse(playing.value)
        page(wasOn = false).goOn { }
        assertTrue(playing.value)
    }

    @Test
    fun `a film still opening does not start under the page`() {
        val film = page(wasOn = true)
        playing.value = true
        assertFalse(playing.value)
        film.goOn { }
        assertTrue(playing.value)
    }
}
