package tv.own.owntv.features.shell.components

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.ChannelPlaces

class PanelFallbackIndexTest {
    private val cinema = (1L..40L).toList()
    private val sport = (100L..140L).toList()

    private fun channel(id: Long) =
        ChannelEntity(id = id, sourceId = 1, categoryId = 1, name = "", streamUrl = "", remoteId = "")

    private fun places(ids: List<Long>) = ChannelPlaces(ids.map(::channel))

    private fun fallback(old: List<Long>, new: List<Long>, lastIndex: Int, playingId: Long?): Int {
        val before = places(old)
        return panelFallbackIndex(before, if (new === old) before else places(new), lastIndex, playingId)
    }

    @Test
    fun anotherCategoryOpensOnThePlayingChannel() {
        assertEquals(5, fallback(cinema, sport, 23, playingId = 105L))
    }

    @Test
    fun otherwiseOnTheFirst() {
        assertEquals(0, fallback(cinema, sport, 23, playingId = 24L))
    }

    @Test
    fun reopenedOnAnotherCategoryStartsAtTheTop() {
        assertEquals(0, fallback(sport, sport, 0, playingId = 24L))
    }

    @Test
    fun aHiddenChannelKeepsItsPlace() {
        assertEquals(23, fallback(cinema, cinema - 24L, 23, playingId = 1L))
    }
}
