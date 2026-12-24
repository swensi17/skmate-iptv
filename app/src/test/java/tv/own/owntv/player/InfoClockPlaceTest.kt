package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.settings.InfoClockPlace

class InfoClockPlaceTest {

    @Test
    fun `the clock stands where it was put, and nowhere when it is off`() {
        InfoClockPlace.ALL.forEach { assertEquals(it, infoClockPlace(on = true, place = it, overVideo = null)) }
        assertNull(infoClockPlace(on = false, place = InfoClockPlace.TOP_LEFT, overVideo = null))
    }

    @Test
    fun `two clocks are never drawn in one top corner`() {
        assertNull(infoClockPlace(on = true, place = InfoClockPlace.TOP_RIGHT, overVideo = 0))
        assertEquals(InfoClockPlace.TOP_LEFT, infoClockPlace(on = true, place = InfoClockPlace.TOP_LEFT, overVideo = 0))
        // At the bottom one is on the screen's edge and the other above the channel info.
        val bottom = InfoClockPlace.BOTTOM_RIGHT
        assertEquals(bottom, infoClockPlace(on = true, place = bottom, overVideo = bottom))
    }

    @Test
    fun `an unknown or missing place is the top right`() {
        assertEquals(InfoClockPlace.TOP_RIGHT, InfoClockPlace.of(null))
        assertEquals(InfoClockPlace.TOP_RIGHT, InfoClockPlace.of(3))
        assertEquals(InfoClockPlace.BOTTOM_RIGHT, InfoClockPlace.of(2))
    }
}
