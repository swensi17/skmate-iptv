package tv.own.owntv.features.title

import kotlinx.coroutines.flow.StateFlow

/** A film under its own page: held while the page is open, and [wasOn] is how the viewer left it. */
internal class WaitingFilm(
    private val wasOn: Boolean,
    private val isPlaying: StateFlow<Boolean>,
    private val toggle: () -> Unit,
) {
    private var isLeft = false

    /** Each time it plays under the page, it is stopped: a film still opening starts by itself. */
    suspend fun hold(): Nothing = isPlaying.collect { if (it && !isLeft) toggle() }

    /** The button of the page: the film goes on, one the viewer had paused too. */
    fun goOn(close: () -> Unit) = end(close, on = true)

    /** Back: the film is as it was. */
    fun leave(close: () -> Unit) = end(close, on = wasOn)

    private fun end(close: () -> Unit, on: Boolean) {
        isLeft = true
        close()
        if (on && !isPlaying.value) toggle()
    }
}
