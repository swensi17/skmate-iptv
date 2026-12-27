package tv.own.owntv.features.mobile

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.features.mobile.player.Spot
import tv.own.owntv.features.mobile.player.filmSpan

class PlayerMotionTest {
    @Test fun `a film fills the narrower way of its box`() {
        assertEquals(1600f, filmSpan(1600f, 900f), 0.01f)
        assertEquals("a tall window", 1080f, filmSpan(1080f, 2400f), 0.01f)
        assertEquals("a long one", 1920f, filmSpan(2400f, 1080f), 0.01f)
    }

    @Test fun `the picture goes from the page to the strip in one line`() {
        val page = Spot.of(Rect(0f, 100f, 1600f, 1000f), open = 1f)
        val strip = Spot.of(Rect(40f, 2000f, 200f, 2090f), open = 0f, corner = 8f)
        assertEquals(page, page.towards(strip, 0f))
        assertEquals(strip, page.towards(strip, 1f))
        val half = page.towards(strip, 0.5f)
        assertEquals((page.y + strip.y) / 2, half.y, 0.01f)
        assertEquals(880f, half.span, 0.01f)
        assertEquals(0.5f, half.open, 0.01f)
    }
}
