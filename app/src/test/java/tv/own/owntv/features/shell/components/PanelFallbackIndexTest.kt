package tv.own.owntv.features.shell.components

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelFallbackIndexTest {
    private val cinema = (1L..40L).toList()
    private val sport = (100L..140L).toList()

    @Test
    fun anotherCategoryOpensOnThePlayingChannel() {
        assertEquals(5, panelFallbackIndex(cinema, sport, 23, playingId = 105L))
    }

    @Test
    fun otherwiseOnTheFirst() {
        assertEquals(0, panelFallbackIndex(cinema, sport, 23, playingId = 24L))
    }

    @Test
    fun reopenedOnAnotherCategoryStartsAtTheTop() {
        assertEquals(0, panelFallbackIndex(sport, sport, 0, playingId = 24L))
    }

    @Test
    fun aHiddenChannelKeepsItsPlace() {
        assertEquals(23, panelFallbackIndex(cinema, cinema - 24L, 23, playingId = 1L))
    }
}
