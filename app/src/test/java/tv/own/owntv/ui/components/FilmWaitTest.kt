package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FilmWaitTest {
    @Test
    fun `a drawn name is as large as its place lets it be`() {
        assertEquals(640f to 160f, markSize(500f, 125f, 640f, 280f))
        assertEquals(140f to 280f, markSize(100f, 200f, 640f, 280f))
        assertEquals("one that does not tell its size", 640f to 280f, markSize(Float.NaN, Float.NaN, 640f, 280f))
    }
}
