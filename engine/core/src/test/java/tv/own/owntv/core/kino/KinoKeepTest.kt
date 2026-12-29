package tv.own.owntv.core.kino

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** The author adds and removes films: the viewer has them at once, and the kept list without the network. */
class KinoKeepTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "hall") }
    private var films = listOf(1, 2)
    private var mark = "a"
    private var isDown = false
    private val asked = mutableListOf<String>()

    private fun keep() = KinoKeep(file) { page ->
        asked += page
        if (isDown) throw IOException("down")
        if (page == "version") """{"v":"$mark"}""" else list()
    }

    private fun list() = films.joinToString(",", """{"films":[""", """],"studios":[],"sets":[]}""") {
        """{"id":"m$it","k":"m","n":"Фильм $it","y":2000,"g":[],"c":[],"p":"/p.jpg","b":null,"d":"","s":"studios","yt":["x$it"]}"""
    }

    private fun names(hall: KinoHall?) = hall?.films?.map { it.name }

    @Test
    fun `only another mark brings the list`() = runBlocking {
        val keep = keep()
        assertEquals(listOf("Фильм 1", "Фильм 2"), names(keep.hall()))
        assertEquals(listOf("version", "v1.json?v=a"), asked)
        asked.clear()
        assertNull(keep.news())
        assertEquals(listOf("version"), asked)
        films = listOf(2)
        mark = "b"
        assertEquals(listOf("Фильм 2"), names(keep.news()))
        assertEquals("v1.json?v=b", asked.last())
        assertEquals(listOf("Фильм 2"), names(keep.hall()))
    }

    @Test
    fun `the next start shows the kept list without asking`() = runBlocking {
        keep().hall()
        asked.clear()
        isDown = true
        val next = keep()
        assertEquals(listOf("Фильм 1", "Фильм 2"), names(next.hall()))
        assertTrue(asked.isEmpty())
        assertTrue(runCatching { next.news() }.exceptionOrNull() is IOException)
        assertEquals("the kept one stays", listOf("Фильм 1", "Фильм 2"), names(next.hall()))
        isDown = false
        assertNull(next.news())
    }

    @Test
    fun `without a kept list or the network there is none till it comes`() = runBlocking {
        isDown = true
        val keep = keep()
        assertTrue(runCatching { keep.hall() }.exceptionOrNull() is IOException)
        isDown = false
        assertEquals(listOf("Фильм 1", "Фильм 2"), names(keep.news()))
    }

    @Test
    fun `a broken file is asked for again`() = runBlocking {
        file.writeText("a")
        assertEquals(listOf("Фильм 1", "Фильм 2"), names(keep().hall()))
    }
}
