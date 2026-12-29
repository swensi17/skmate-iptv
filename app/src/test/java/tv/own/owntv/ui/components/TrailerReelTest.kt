package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerReelTest {
    @Test
    fun `a clip that does not play gives way to the next, and after the last there is nothing`() {
        val reel = TrailerReel(listOf("a", "b"))
        assertEquals(0, reel.at)
        reel.next()
        assertEquals(1, reel.at)
        assertFalse(reel.failed)
        reel.next()
        assertTrue(reel.failed)
        assertEquals(1, reel.at)
    }

    @Test
    fun `nothing to play is told at once`() = assertTrue(TrailerReel(emptyList()).failed)

    @Test
    fun `a jump never goes before the beginning`() {
        val reel = TrailerReel(listOf("a"))
        reel.jump(10f)
        assertEquals(10f, reel.second)
        reel.jump(-30f)
        assertEquals(0f, reel.second)
    }
}
