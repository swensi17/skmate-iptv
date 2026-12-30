package tv.own.owntv.core.kino

import java.io.File
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The catalogue where a provider closes one of its two servers. */
class KinoWaysTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val main = "nutrokstore.xyz"
    private val copy = "skmate.uz"
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var saved = KinoWays.MAIN
    private var answer: suspend (host: String, name: String) -> String = { host, name -> page(host, name) }

    private fun ways() = KinoWays(
        get = { url ->
            val host = url.substringAfter("://").substringBefore('/')
            asked += host
            answer(host, url.substringAfterLast('/'))
        },
        saved = { saved },
        save = { saved = it },
        waitMs = 200,
    )

    private fun page(host: String, name: String) = if (name == "version") """{"v":"a"}""" else hall(host)

    private fun hall(name: String) =
        """{"films":[{"id":"m1","n":"$name","p":"/p.jpg","yt":["x"]}],"studios":[],"sets":[]}"""

    private fun only(host: String, other: suspend () -> String) {
        answer = { its, name -> if (its == host) page(its, name) else other() }
    }

    private suspend fun KinoWays.film() = KinoReader.hallOf(text("v1.json")).films.single().name

    @Test
    fun `while the first server answers nobody else is asked`() = runBlocking {
        assertEquals(main, ways().film())
        assertEquals(listOf(main), asked)
    }

    @Test
    fun `a silent server gives way in moments, and the next start begins with the one that answered`() = runBlocking {
        only(copy) { awaitCancellation() }
        assertEquals(copy, ways().film())
        asked.clear()
        assertEquals(copy, ways().film())
        assertEquals(listOf(copy), asked)
    }

    @Test(timeout = 5_000)
    fun `nobody waits for a connection that cannot be broken off`() = runBlocking {
        only(copy) {
            Thread.sleep(20_000)
            ""
        }
        assertEquals(copy, ways().film())
    }

    @Test
    fun `a page of the provider, half a list and an empty one are no catalogue`() = runBlocking {
        for (junk in listOf("<html>closed</html>", hall("x").dropLast(9), """{"films":[]}""", "{}", "")) {
            saved = KinoWays.MAIN
            only(copy) { junk }
            assertEquals(junk, copy, ways().film())
        }
    }

    @Test
    fun `the first whole answer is taken, a slow one too`() = runBlocking {
        answer = { host, name ->
            delay(if (host == main) 500 else 5_000)
            page(host, name)
        }
        assertEquals(main, ways().film())
        assertEquals(listOf(main, copy), asked)
        assertEquals(KinoWays.MAIN, saved)
    }

    @Test
    fun `junk that comes first does not win over the slow whole one`() = runBlocking {
        answer = { host, name ->
            delay(if (host == main) 600 else 1)
            if (host == main) page(host, name) else "<html>"
        }
        assertEquals(main, ways().film())
    }

    @Test
    fun `the copy that no longer answers gives way back`() = runBlocking {
        saved = 1
        only(main) { throw IOException("closed") }
        assertEquals(main, ways().film())
        assertEquals(listOf(copy, main), asked)
        assertEquals(KinoWays.MAIN, saved)
    }

    @Test
    fun `when neither answers the kept catalogue stays`() = runBlocking {
        val file = File(folder.root, "hall")
        val ways = ways()
        fun keep() = KinoKeep(file, ways::last, ways::text)
        keep().hall()
        for (word in listOf<suspend () -> String>({ throw IOException("closed") }, { "<html>" }, { awaitCancellation() })) {
            answer = { _, name -> if (name == "version") """{"v":"b"}""" else word() }
            val keep = keep()
            val news = withTimeoutOrNull(1_500) { runCatching { keep.news() }.getOrNull() }
            assertNull(news)
            assertEquals(main, keep.hall().films.single().name)
        }
        answer = { _, _ -> awaitCancellation() }
        assertTrue("told soon", runCatching { ways.text("version") }.exceptionOrNull() is IOException)
        assertEquals(main, keep().hall().films.single().name)
    }

    @Test
    fun `a list of the other server is not kept under this one's mark`() = runBlocking {
        val file = File(folder.root, "hall")
        val ways = ways()
        answer = { host, name -> if (host == main && name != "version") throw IOException("closed") else page(host, name) }
        assertEquals(copy, KinoKeep(file, ways::last, ways::text).hall().films.single().name)
        assertEquals("", file.readText().substringBefore('\n'))
        answer = { host, name -> page(host, name) }
        assertEquals("asked for again", copy, KinoKeep(file, ways::last, ways::text).news()?.films?.single()?.name)
        assertEquals("a", file.readText().substringBefore('\n'))
    }

    @Test
    fun `what is whole is told by the page`() {
        assertTrue(KinoWays.isWhole("tube-UC1-0.json", """{"v":[]}"""))
        assertFalse(KinoWays.isWhole("tube-UC1-0.json", """{"error":1}"""))
        assertTrue(KinoWays.isWhole("known.json", """{"films": [["m","a"]]}"""))
        assertTrue(KinoWays.isWhole("about-yt-x.json", "{}"))
    }
}
