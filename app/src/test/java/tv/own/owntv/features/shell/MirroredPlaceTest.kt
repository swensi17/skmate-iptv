package tv.own.owntv.features.shell

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** In Arabic the picture beside the player's channel list stood on the channels: it was placed from the left. */
class MirroredPlaceTest {
    @Test
    fun `the picture keeps clear of the list on either side`() {
        val list = 0f..1000f
        val ltr = LayoutDirection.Ltr.leftOf(start = 1080f, width = 800f, across = 1920f)
        val rtl = LayoutDirection.Rtl.leftOf(start = 1080f, width = 800f, across = 1920f)
        assertEquals(1080f, ltr)
        assertEquals(40f, rtl)
        // The Arabic list takes the last 1000 px of the screen.
        assertEquals(true, rtl + 800f <= 1920f - list.endInclusive)
    }
}
