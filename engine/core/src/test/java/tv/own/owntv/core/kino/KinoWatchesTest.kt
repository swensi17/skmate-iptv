package tv.own.owntv.core.kino

import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity

/** A film is told to be watched once a day, and nobody notices when that fails. */
class KinoWatchesTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private var day = "2026-12-30"
    private var saved = ""
    private val sent = mutableListOf<String>()
    private var send: suspend (String) -> Unit = { sent += it }
    private val clock = AtomicLong()

    private fun watches() = KinoWatches(
        send = { send(it) },
        saved = { saved },
        save = { saved = it },
        today = { day },
        now = { clock.addAndGet(minute) },
        stepMs = 1,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    private fun moment(at: Long, isPlaying: Boolean = true) = WatchMoment(at, 2 * hour, isPlaying)

    @Test
    fun `five minutes in all, of a short film its half`() {
        val watches = watches()
        repeat(4) { watches.add("m1", minute, hour) }
        assertTrue(sent.isEmpty())
        watches.add("m1", minute, hour)
        assertEquals(listOf("m1"), sent)
        assertEquals(2 * minute, KinoWatches.enough(4 * minute))
        assertEquals(5 * minute, KinoWatches.enough(10 * minute))
        assertEquals("the length is not known", 5 * minute, KinoWatches.enough(0))
    }

    @Test
    fun `once a day, over a restart too`() {
        val watches = watches()
        repeat(3) { watches.add("m1", 5 * minute, hour) }
        watches.add("t2", 5 * minute, hour)
        watches().add("m1", 5 * minute, hour)
        assertEquals(listOf("m1", "t2"), sent)
        assertEquals("2026-12-30 m1 t2", saved)
        day = "2026-12-31"
        assertFalse(watches.isTold("m1"))
        watches.add("m1", 5 * minute, hour)
        assertEquals(listOf("m1", "t2", "m1"), sent)
        assertEquals("yesterday is forgotten", "2026-12-31 m1", saved)
    }

    @Test
    fun `a pause, a wait for the network and a jump are not watching`() {
        fun played(from: WatchMoment, to: WatchMoment) = KinoWatches.playedBetween(from, to, 5_000)
        assertEquals(5_000, played(moment(0), moment(5_000)))
        assertEquals("a pause", 0, played(moment(5_000), moment(5_000, isPlaying = false)))
        assertEquals("a jump in a pause", 0, played(moment(5_000), moment(90_000, isPlaying = false)))
        assertEquals("no picture comes", 0, played(moment(5_000), moment(5_000)))
        assertEquals("a jump ahead", 5_000, played(moment(5_000), moment(hour)))
        assertEquals("a jump back", 0, played(moment(hour), moment(0)))
    }

    @Test
    fun `a film is followed till it is told, a standing one never is`() = runBlocking {
        val watches = watches()
        var at = 0L
        withTimeout(5_000) { watches.follow("m1") { moment(at.also { at += minute }) } }
        assertEquals(listOf("m1"), sent)
        withTimeout(5_000) { watches.follow("not a key/..") { moment(0) } }
        assertNull(withTimeoutOrNull(100) { watches.follow("m2") { moment(0) } })
        assertEquals(listOf("m1"), sent)
    }

    @Test
    fun `a failure is not seen and not tried again`() {
        for (word in listOf<suspend (String) -> Unit>({ throw IOException("down") }, { awaitCancellation() })) {
            saved = ""
            var tries = 0
            send = {
                tries++
                word(it)
            }
            val watches = watches()
            repeat(3) { watches.add("m1", 5 * minute, hour) }
            assertEquals(1, tries)
        }
    }

    @Test
    fun `only a film of the hall has a key, a playlist's has none`() {
        val hall = KinoReader.hallOf(
            """{"films":[{"id":"t5","k":"s","n":"Сериал","y":1980,"p":"/q.jpg","s":"studios","u":["https://a/1.mp4","https://a/2.mp4"]}]}""",
        )
        val film: MovieEntity = hall.films.single().asMovie(1)
        assertEquals("the series, not its episode", "t5", film.hallKey)
        assertNull(film.copy(sourceId = 3).hallKey)
    }
}
