package tv.own.owntv.features.kino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** What keeps the hall light: pictures no larger than their cards, and nothing made twice. */
class KinoLightTest {
    private val tmdb = "https://image.tmdb.org/t/p/"

    @Test
    fun `a picture is asked for in the least size that covers its card`() {
        assertEquals("${tmdb}w185/a.jpg", pictureFor("${tmdb}w342/a.jpg", 138))
        assertEquals("${tmdb}w342/a.jpg", pictureFor("${tmdb}w342/a.jpg", 196))
        assertEquals("${tmdb}w500/a.jpg", pictureFor("${tmdb}w780/a.jpg", 396))
        assertEquals("${tmdb}w780/a.jpg", pictureFor("${tmdb}w780/a.jpg", 600))
        assertEquals("never larger", "${tmdb}w780/a.jpg", pictureFor("${tmdb}w780/a.jpg", 4_000))
    }

    @Test
    fun `any other address stays as it is`() {
        val others = listOf("https://i.ytimg.com/vi/a/0.jpg", "${tmdb}original/a.jpg", "https://a.uz/w342/a.jpg")
        for (url in others) {
            assertEquals(url, pictureFor(url, 100))
        }
    }

    @Test
    fun `the same parts give what was made of them`() {
        val last = LastMade<List<Int>>()
        val first = last.of("hall", setOf("a")) { listOf(1) }
        assertSame(first, last.of("hall", setOf("a")) { listOf(1) })
        assertNotSame(first, last.of("hall", setOf("b")) { listOf(1) })
    }
}
