package tv.own.owntv.features.mobile

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.SettingsRepository.LiveView
import tv.own.owntv.features.live.ChannelsLook
import tv.own.owntv.features.live.channelsLook
import tv.own.owntv.features.mobile.live.PhoneHours
import tv.own.owntv.features.mobile.live.daysOf
import tv.own.owntv.features.mobile.live.looksFor
import tv.own.owntv.features.mobile.live.sameHour
import tv.own.owntv.features.mobile.live.shown
import tv.own.owntv.features.mobile.live.tileColumns
import tv.own.owntv.ui.theme.ChannelViewPrefs

/** Which ways to see the channels a window offers, and where the hours of the phone's grid are. */
class PhoneLooksTest {
    private val zone = ZoneId.of("Asia/Tashkent")

    @Test
    fun `the columns are offered only where they have room`() {
        assertFalse(ChannelsLook.COLUMNS in looksFor(360f, 640f, 1f, docks = true))
        assertTrue(ChannelsLook.COLUMNS in looksFor(640f, 360f, 1f, docks = true))
        assertFalse(ChannelsLook.COLUMNS in looksFor(640f, 360f, 1.3f, docks = true))
    }

    @Test
    fun `a tablet with its channel beside the list has the programme already`() {
        assertFalse(ChannelsLook.COLUMNS in looksFor(1280f, 800f, 1f, docks = true))
        assertTrue(ChannelsLook.COLUMNS in looksFor(1280f, 800f, 1f, docks = false))
    }

    @Test
    fun `columns without room give way to the list and come back with it`() {
        assertEquals(ChannelsLook.LIST, looksFor(360f, 640f, 1f, docks = true).shown(ChannelsLook.COLUMNS))
        assertEquals(ChannelsLook.COLUMNS, looksFor(640f, 360f, 1f, docks = true).shown(ChannelsLook.COLUMNS))
        assertEquals(ChannelsLook.GRID, looksFor(360f, 640f, 1f, docks = true).shown(ChannelsLook.GRID))
    }

    @Test
    fun `the look of a TV comes from the settings it had`() {
        assertEquals(ChannelsLook.GRID, channelsLook(LiveView.GUIDE, columns = true, ChannelViewPrefs.TILES))
        assertEquals(ChannelsLook.COLUMNS, channelsLook(LiveView.LIST, columns = true, ChannelViewPrefs.LIST))
        assertEquals(ChannelsLook.TILES, channelsLook(LiveView.LIST, columns = false, ChannelViewPrefs.TILES))
        assertEquals(ChannelsLook.LIST, channelsLook(LiveView.LIST, columns = false, ChannelViewPrefs.COMPACT))
    }

    @Test
    fun `the tiles are fewer with a larger font`() {
        assertEquals(3, tileColumns(360f, 1f))
        assertEquals(2, tileColumns(360f, 1.5f))
        assertEquals(2, tileColumns(200f, 2f))
    }

    @Test
    fun `a finger takes the hours to the ends of the guide and no further`() {
        val hours = PhoneHours(now = 600 * MINUTE)
        hours.measure(0L, 1_000 * MINUTE, width = 100f, perMin = 1f)
        assertEquals(570 * MINUTE, hours.from)
        assertEquals(20f, hours.drag(20f))
        assertEquals(550 * MINUTE, hours.from)
        hours.drag(-10_000f)
        assertEquals(900 * MINUTE, hours.from)
        assertEquals(0f, hours.drag(-5f))
        hours.drag(10_000f)
        assertEquals(0L, hours.from)
    }

    @Test
    fun `another day opens at the same hour`() {
        val day = LocalDate.of(2027, 1, 2)
        val evening = day.atTime(20, 30).atZone(zone).toInstant().toEpochMilli()
        val next = day.plusDays(1)
        assertEquals(next.atTime(20, 30).atZone(zone).toInstant().toEpochMilli(), sameHour(evening, next, zone))
        val end = next.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(listOf(day, next), daysOf(evening, end, zone))
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
