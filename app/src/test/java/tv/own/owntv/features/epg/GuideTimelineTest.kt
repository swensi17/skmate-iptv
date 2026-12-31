package tv.own.owntv.features.epg

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** In Arabic the tiles ran on over the channel names and their archive tags. */
class GuideTimelineTest {
    @Test
    fun `the tiles never go over the channels`() {
        assertEquals(1000f, tilesEnd(1000f, 40f, LayoutDirection.Rtl))
        assertEquals(1040f, tilesEnd(1000f, 40f, LayoutDirection.Ltr))
    }

    @Test
    fun `a press falls on the moment under it`() {
        assertEquals(0L, guideTime(0f, pxPerMin = 4f))
        assertEquals(30 * 60_000L, guideTime(120f, pxPerMin = 4f))
    }

    @Test
    fun `a tile that began earlier starts at the edge of the hours`() {
        assertEquals(0f, tileFrom(-120f))
        assertEquals(64f, tileFrom(64f))
    }
}
