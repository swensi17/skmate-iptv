package tv.own.owntv.core.metadata

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import tv.own.owntv.core.network.HttpClient

/** Where TMDB is closed its search is closed too: without an answer there is no poster to ask the picture of. */
class TmdbApiTest {
    private val straight = "https://api.themoviedb.org/3/search/movie?query=x&api_key=k"
    private val ours = "https://nutrokstore.xyz/skmate/tmdb/3/search/movie?query=x&api_key=k"
    private val asked = mutableListOf<String>()
    private var answers: (String) -> String = { "{}" }
    private val api = TmdbApi(TmdbWay()) { url -> asked += url; answers(url) }

    private fun ask() = runBlocking { api.text(straight) }

    @Test
    fun straightWhileTmdbAnswers() {
        ask()
        assertEquals(listOf(straight), asked)
    }

    @Test
    fun aClosedSearchIsAskedFromTheServerAndTheNextGoesThereAtOnce() {
        answers = { if (it == straight) throw IOException("closed") else "{\"results\":[]}" }
        assertEquals("{\"results\":[]}", ask())
        ask()
        assertEquals(listOf(straight, ours, ours), asked)
    }

    @Test
    fun aPageInsteadOfAnAnswerIsAClosedDoor() {
        answers = { if (it == straight) "<html>" else "{}" }
        assertEquals("{}", ask())
        answers = { throw HttpClient.HttpStatusException(451, "closed") }
        assertThrows(IOException::class.java) { ask() }
    }

    @Test
    fun tmdbsOwnWordIsNotAskedTwice() {
        answers = { throw HttpClient.HttpStatusException(404, "nothing here") }
        assertThrows(HttpClient.HttpStatusException::class.java) { ask() }
        assertEquals(1, asked.size)
    }
}
