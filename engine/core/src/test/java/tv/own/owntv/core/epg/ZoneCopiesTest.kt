package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity

/** Copies of a network for other time zones: the network's programme, so many hours earlier. */
class ZoneCopiesTest {
    private fun channel(name: String, id: String? = null, source: Long = 1, shift: Int = 0) = ChannelEntity(
        sourceId = source, categoryId = null, name = name, streamUrl = "http://x/$name", remoteId = name,
        epgChannelId = id, guideShiftMin = shift,
    )

    private fun links(list: List<ChannelEntity>, full: Set<String>, group: String = "Плюсовые"): Map<String, ZoneCopies.Link> =
        ZoneCopies.links(list, { group }) { ch, _ -> ch.epgChannelId?.takeIf { it in full } }.mapKeys { it.key.name }

    @Test
    fun `the hours are read only from a plus of its own`() {
        assertEquals(2, ZoneCopies.of("НТВ +2", null)?.hours)
        assertEquals(4, ZoneCopies.of("Первый канал (+4) HD", null)?.hours)
        assertNull("a name", ZoneCopies.of("Канал+", null))
        assertNull("a name", ZoneCopies.of("НТВ+ 2", null))
        assertNull(ZoneCopies.of("НТВ +12", null))
        assertNull("western copies go out later", ZoneCopies.of("Film4 +1", "UK"))
        assertEquals(2, ZoneCopies.of("NTV +2", "Россия")?.hours)
    }

    @Test
    fun `a copy without a programme takes the network's, so many hours earlier`() {
        val list = listOf(channel("НТВ HD", "ntv"), channel("НТВ +2", "empty"), channel("НТВ (+4) HD"), channel("ТНТ +2"))
        val expected = mapOf("НТВ +2" to ZoneCopies.Link("ntv", -120), "НТВ (+4) HD" to ZoneCopies.Link("ntv", -240))
        assertEquals(expected, links(list, setOf("ntv")))
    }

    @Test
    fun `its own programme stays, and another playlist's network is not asked`() {
        assertEquals(emptyMap<String, Any>(), links(listOf(channel("НТВ", "ntv"), channel("НТВ +2", "ntv2")), setOf("ntv", "ntv2")))
        assertEquals(emptyMap<String, Any>(), links(listOf(channel("НТВ", "ntv", source = 2), channel("НТВ +2")), setOf("ntv")))
        assertEquals("the network itself is empty", emptyMap<String, Any>(), links(listOf(channel("НТВ", "ntv"), channel("НТВ +2")), emptySet()))
    }

    @Test
    fun `the viewer's shift and the playlist's come before it`() {
        val copy = channel("НТВ +2")
        val key = CustomizeKeys.channel(copy)
        val cust = SectionCustomizations(
            epgMatches = mapOf(key to "ntv"), zoneShifts = mapOf(key to ZoneCopies.Link("ntv", -120).written()),
        )
        assertEquals(-120, EpgShift.minutesFor(cust, copy, globalMinutes = 0))
        assertEquals(-60, EpgShift.minutesFor(cust, copy, globalMinutes = 60))
        assertEquals(30, EpgShift.minutesFor(cust.copy(epgShifts = mapOf(key to "30")), copy, globalMinutes = 60))
        assertEquals(-180, EpgShift.minutesFor(cust, copy.copy(guideShiftMin = -180), globalMinutes = 0))
        assertEquals("linked to another guide", 0, EpgShift.minutesFor(cust.copy(epgMatches = mapOf(key to "x")), copy, 0))
    }
}
