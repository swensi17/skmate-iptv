package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgChannelName

class GuideGapsTest {
    private fun channel(name: String, id: String? = null, source: Long = 1) = ChannelEntity(
        sourceId = source, categoryId = null, name = name, streamUrl = "http://x/$name", remoteId = name, epgChannelId = id,
    )

    private fun named(id: String, name: String, source: Long) =
        EpgChannelName(sourceId = source, epgChannelId = id, displayName = name, normName = null, normId = null)

    @Test
    fun `the spare guide is asked for twenty empty channels and a twelfth of the list`() {
        assertFalse(GuideGaps.worthSpare(empty = 19, channels = 100))
        assertTrue(GuideGaps.worthSpare(empty = 20, channels = 100))
        assertFalse(GuideGaps.worthSpare(empty = 118, channels = 1481))
        assertTrue(GuideGaps.worthSpare(empty = 119, channels = 1481))
        assertFalse(GuideGaps.worthSpare(empty = 0, channels = 0))
    }

    @Test
    fun `playlists are counted each on its own`() {
        val list = List(15) { channel("a$it", source = 1) } + List(15) { channel("b$it", source = 2) }
        assertFalse(GuideGaps.worthSpare(list) { true })
        assertTrue(GuideGaps.worthSpare(list + List(5) { channel("c$it", source = 2) }) { true })
    }

    /** The provider lists the channel without a programme; the next guide in the list has one under another id. */
    @Test
    fun `an entry without programmes gives way to the next guide's`() {
        val dry = channel("Eurosport 1 HD", id = "provider.77")
        val rows = listOf(named("provider.77", "Eurosport 1 HD", 1), named("eu1", "Eurosport 1", 2), named("eu1hd", "Eurosport 1 HD", 3))
        val all = GuideCandidates.merge(rows, withProgrammes = emptyList()) { it.toInt() }
        val pool = all.filter { it.epgChannelId != dry.epgChannelId }
        assertEquals("the same letters first, then the higher guide", mapOf(dry to listOf("eu1hd", "eu1")), GuideGaps.standIns(listOf(dry), pool))
    }

    @Test
    fun `another channel or another time zone never stands in`() {
        val pool = GuideCandidates.merge(listOf(named("ntv", "НТВ", 1), named("sky3", "Sky Sports 3", 1)), withProgrammes = emptyList())
        assertTrue(GuideGaps.standIns(listOf(channel("НТВ +2"), channel("Sky Sports 2")), pool).isEmpty())
        assertEquals(listOf("ntv"), GuideGaps.standIns(listOf(channel("НТВ HD")), pool).values.single())
    }

    @Test
    fun `the spare guide is not brought down every day`() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(SpareGuide.isDue(lastSyncAt = null, now = day))
        assertFalse(SpareGuide.isDue(lastSyncAt = day, now = 2 * day))
        assertTrue(SpareGuide.isDue(lastSyncAt = day, now = 3 * day))
    }

    @Test
    fun `the shipped spare guide comes last`() {
        val shipped = GuideDefaults.parse(java.io.File("src/main/assets/${GuideDefaults.ASSET}").readText())
        val guides = shipped.forPlaylist("x", null, null)
        assertEquals(listOf(false, true), guides.map { it.spare })
        assertTrue(GuideKey.of(guides.last().url) in shipped.spareKeys)
    }
}
