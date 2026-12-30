package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.LinkKey.Step

class LinkKeyTest {
    private val key = LinkKey(names = "1|[7]", hidden = "0", filled = "5")
    private val last = key.written()

    private fun step(now: LinkKey, guideCame: Boolean = true, force: Boolean = false, was: String? = last) =
        now.step(was, force, guideCame)

    @Test
    fun `the same names after a guide start nothing`() {
        assertEquals(Step.NOTHING, step(key))
        assertEquals(Step.NOTHING, step(key, guideCame = false))
    }

    @Test
    fun `new names are matched`() {
        assertEquals(Step.ALL, step(key.copy(names = "1|[7, 8]")))
        assertEquals(Step.ALL, step(key.copy(names = "1|[7, 8]"), guideCame = false))
        assertEquals("a note of an older version", Step.ALL, step(key, was = "1|[7]|100|200|3"))
        assertEquals(Step.ALL, step(key, was = null))
    }

    @Test
    fun `the button matches whatever the names`() {
        assertEquals(Step.ALL, step(key, force = true))
    }

    @Test
    fun `programmes for other channels only fill the gaps, and not while the app opens`() {
        assertEquals(Step.GAPS, step(key.copy(filled = "6")))
        assertEquals(Step.NOTHING, step(key.copy(filled = "6"), guideCame = false))
    }

    @Test
    fun `a channel shown again is matched after the next guide`() {
        assertEquals(Step.ALL, step(key.copy(hidden = "1")))
        assertEquals(Step.NOTHING, step(key.copy(hidden = "1"), guideCame = false))
    }

    @Test
    fun `as many channels under another name are other channels`() {
        val one = channel("one")
        val two = channel("two")
        assertEquals(LinkKey.ofChannels(listOf(one, two)), LinkKey.ofChannels(listOf(two, one)))
        assertNotEquals(LinkKey.ofChannels(listOf(one, two)), LinkKey.ofChannels(listOf(one, channel("three"))))
        assertNotEquals(LinkKey.ofChannels(listOf(one)), LinkKey.ofChannels(listOf(one.copy(epgChannelId = "other"))))
    }

    @Test
    fun `a guide channel renamed or moved up is another name to match`() {
        val guide = GuideCandidate("id", "Name", hasProgrammes = true, rank = 1, names = setOf("name"))
        val whole = LinkKey.ofGuides(listOf(guide))
        assertEquals(whole, LinkKey.ofGuides(listOf(guide.copy(hasProgrammes = false))))
        assertNotEquals(whole, LinkKey.ofGuides(listOf(guide.copy(names = setOf("other")))))
        assertNotEquals(whole, LinkKey.ofGuides(listOf(guide.copy(rank = 0))))
    }

    private fun channel(name: String) =
        ChannelEntity(sourceId = 7, name = name, streamUrl = "http://localhost/$name", remoteId = name, epgChannelId = "id")
}
