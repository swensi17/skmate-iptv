package tv.own.owntv.features.live

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity

/** Twenty thousand channels that count how often somebody goes through all of them. */
internal class CountedChannels(override val size: Int = MANY) : AbstractList<ChannelEntity>() {
    var walks = 0

    override fun get(index: Int): ChannelEntity {
        if (index !in 0 until size) throw IndexOutOfBoundsException("$index")
        return ChannelEntity(
            id = index + 1L, sourceId = 1, categoryId = 1, name = "Channel $index", streamUrl = "", remoteId = "$index",
        )
    }

    override fun iterator(): Iterator<ChannelEntity> {
        walks++
        return super.iterator()
    }

    companion object {
        const val MANY = 20_000
    }
}

class ChannelPlacesTest {
    private val channels = CountedChannels()
    private val places = ChannelPlaces(channels)

    @Test
    fun `steps both ways never go through the list`() {
        places.at(9_000)
        for (place in (9_000..9_100) + (9_100 downTo 8_900)) assertEquals(place, places.of(place + 1L))
        assertEquals(0, channels.walks)
    }

    @Test
    fun `a jump is looked up once and the steps after it are not`() {
        assertEquals(19_998, places.of(19_999L))
        assertEquals(19_999, places.of(20_000L))
        assertEquals(0, places.of(1L))
        assertEquals(2, channels.walks)
    }

    @Test
    fun `a channel of another list is looked for once`() {
        repeat(5) { assertFalse(90_000L in places) }
        assertFalse(null in places)
        assertEquals(1, channels.walks)
        assertTrue(1L in places)
    }

    @Test
    fun `an empty list has no places`() {
        assertEquals(-1, ChannelPlaces(emptyList()).of(1L))
    }

    @Test
    fun `changing channels on the remote does not go through the list`() {
        val scope = CoroutineScope(Dispatchers.Default)
        var playing = 15_000L
        val zap = LiveZapList(scope, { playing }, { emptyList() }, { emptyList() }, { emptyList() }, { null })
        zap.armFromBrowse(channels, title = null, key = null, categoryId = 1)
        assertEquals(15_001L, zap.peek(1)?.id)
        channels.walks = 0
        repeat(20) {
            playing = zap.next(1)!!.id
            zap.armFor(channels[playing.toInt() - 1])
            assertTrue(zap.holds(playing))
        }
        assertEquals(15_020L, playing)
        assertEquals(0, channels.walks)
        scope.cancel()
    }
}
