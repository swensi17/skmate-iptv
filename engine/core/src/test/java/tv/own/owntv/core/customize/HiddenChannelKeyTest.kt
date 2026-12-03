package tv.own.owntv.core.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity

/**
 * An M3U channel's key is its name and group, so a playlist update that moves it to another group gives it
 * a new key. A channel the viewer hid must stay hidden through that, and only in its own playlist.
 */
class HiddenChannelKeyTest {

    private fun m3u(source: Long, name: String, group: String, copy: Int = 1) = ChannelEntity(
        sourceId = source,
        name = name,
        streamUrl = "http://x/$name",
        remoteId = "$name\u0001$group" + if (copy > 1) "\u0001#$copy" else "",
    )

    private fun hide(vararg channels: ChannelEntity) =
        SectionCustomizations(hiddenItems = channels.associate { CustomizeKeys.channel(it) to it.name })

    @Test
    fun `a hidden channel stays hidden after the playlist moves it to another group`() {
        val cust = hide(m3u(3, "Первый HD", "Эфирные"))
        assertTrue(cust.hidesChannel(m3u(3, "Первый HD", "Федеральные")))
        assertTrue(cust.hidesChannel(m3u(3, "Первый HD", "Федеральные", copy = 2)))
    }

    @Test
    fun `hiding stays inside its playlist and its name`() {
        val cust = hide(m3u(3, "Первый HD", "Эфирные"))
        assertFalse(cust.hidesChannel(m3u(4, "Первый HD", "Эфирные")))
        assertFalse(cust.hidesChannel(m3u(3, "Первый", "Эфирные")))
    }

    @Test
    fun `a channel hidden under a renamed label is still known by its playlist name`() {
        val ch = m3u(3, "Perviy HD", "Эфирные")
        val cust = SectionCustomizations(hiddenItems = mapOf(CustomizeKeys.channel(ch) to "Мой первый"))
        assertTrue(cust.hidesChannel(m3u(3, "Perviy HD", "Новые")))
    }

    @Test
    fun `showing a channel again takes off every entry that hides it`() {
        val a = m3u(3, "Первый HD", "Эфирные")
        val b = m3u(3, "Первый HD", "HD")
        val other = m3u(3, "Россия 1", "Эфирные")
        val cust = hide(a, b, other)
        val moved = m3u(3, "Первый HD", "Федеральные")
        val entries = cust.hiddenEntriesOf(CustomizeKeys.channel(moved), moved.name)
        assertEquals(setOf(CustomizeKeys.channel(a), CustomizeKeys.channel(b)), entries.keys)
        val after = cust.copy(hiddenItems = cust.hiddenItems - entries.keys)
        assertFalse(after.hidesChannel(moved))
        assertTrue(after.hidesChannel(other))
    }

    @Test
    fun `a channel with a provider id keeps its exact key`() {
        val ch = ChannelEntity(sourceId = 5, name = "Матч", streamUrl = "http://x", remoteId = "1201")
        assertTrue(hide(ch).hidesChannel(ch))
        assertTrue(hide(ch).hidesChannel(ch.copy(remoteId = "1305")))
        assertFalse(hide(ch).hidesChannel(ch.copy(name = "Матч ТВ", remoteId = "1305")))
    }
}
