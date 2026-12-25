package tv.own.owntv.features.epg

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** In Arabic the tiles ran on over the channel names and their archive tags, and the soft edge was turned about. */
class GuideTimelineTest {
    @Test
    fun `the tiles never go over the channels`() {
        assertEquals(1000f, tilesEnd(1000f, 40f, LayoutDirection.Rtl))
        assertEquals(1040f, tilesEnd(1000f, 40f, LayoutDirection.Ltr))
    }

    @Test
    fun `the soft edge is solid on the side of the channels`() {
        assertEquals(1f, softEdge(Color.White, LayoutDirection.Ltr).first().alpha)
        assertEquals(1f, softEdge(Color.White, LayoutDirection.Rtl).last().alpha)
    }
}
