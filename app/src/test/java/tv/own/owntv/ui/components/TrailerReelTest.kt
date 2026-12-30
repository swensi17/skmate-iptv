package tv.own.owntv.ui.components

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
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
    fun `only YouTube has a speed and hidden edges`() {
        val site = TrailerReel(listOf("https://rutube.ru/play/embed/1"))
        site.pace(2.0)
        assertEquals(1.0, site.speed, 0.0)
        assertEquals(0, site.spare)
        val tube = TrailerReel(listOf("a"))
        tube.pace(1.5)
        assertEquals(1.5, tube.speed, 0.0)
        assertTrue(tube.spare > 0)
        assertEquals(PlayerConstants.PlaybackRate.RATE_0_75, rateOf(0.75))
        assertEquals(PlayerConstants.PlaybackRate.RATE_2, rateOf(4.0))
    }

    @Test
    fun `the sound stays between nothing and all`() {
        val reel = TrailerReel(listOf("a"))
        reel.sound(150)
        assertEquals(TrailerReel.LOUD, reel.volume)
        reel.sound(-5)
        assertEquals(0, reel.volume)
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
