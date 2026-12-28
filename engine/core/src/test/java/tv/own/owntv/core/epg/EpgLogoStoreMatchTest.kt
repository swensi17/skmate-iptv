package tv.own.owntv.core.epg

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.EpgMatchResolver
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgChannelIcon
import tv.own.owntv.core.settings.LogoSource

/** A channel matched in Match EPG shows the logo of the guide channel it is matched to. */
class EpgLogoStoreMatchTest {

    private val channel = ChannelEntity(
        sourceId = 1, name = "BBC One HD", logoUrl = "http://provider/bbc.png",
        streamUrl = "http://x/1", epgChannelId = "bbc1.wrong", remoteId = "101",
    )

    @After
    fun reset() {
        EpgLogoStore.source = LogoSource.AUTO
        EpgLogoStore.guideFirst = GuideLogos.EMPTY
        EpgLogoStore.custom = emptyMap()
        EpgLogoStore.folder = LogoFolder.NONE
        EpgLogoStore.unreadable = emptySet()
        EpgLogoStore.icons = emptyMap()
        EpgLogoStore.guideIcons = emptyMap()
        EpgLogoStore.matches = EpgMatchResolver(emptyMap())
    }

    @Test
    fun `a matched channel takes the matched guide channel's logo`() {
        EpgLogoStore.icons = mapOf("bbc1.uk" to "http://guide/bbc1.png", "bbc1.wrong" to "http://guide/wrong.png")
        EpgLogoStore.matches = EpgMatchResolver(mapOf(CustomizeKeys.channel(channel) to "bbc1.uk"))
        assertEquals("http://guide/bbc1.png", channel.displayLogoUrl)
    }

    @Test
    fun `an unmatched channel keeps using its own guide id`() {
        EpgLogoStore.icons = mapOf("bbc1.wrong" to "http://guide/wrong.png")
        assertEquals("http://guide/wrong.png", channel.displayLogoUrl)
    }

    @Test
    fun `with no guide logos on, the playlist logo stays`() {
        EpgLogoStore.matches = EpgMatchResolver(mapOf(CustomizeKeys.channel(channel) to "bbc1.uk"))
        assertEquals("http://provider/bbc.png", channel.displayLogoUrl)
    }

    @Test
    fun `the playlist first keeps its logo over a guide's, and takes the guide's only where it has none`() {
        EpgLogoStore.source = LogoSource.PLAYLIST
        EpgLogoStore.icons = mapOf("bbc1.wrong" to "http://guide/bbc1.png")
        assertEquals("http://provider/bbc.png", channel.displayLogoUrl)
        assertEquals("http://guide/bbc1.png", channel.copy(logoUrl = " ").displayLogoUrl)
    }

    @Test
    fun `the guide first finds the logo by the channel's name too`() {
        EpgLogoStore.source = LogoSource.GUIDE
        EpgLogoStore.guideFirst = GuideLogos.of(
            listOf(icon("other.id", "http://guide/wide.png", -2, EpgMatcher.normalizeForEpg("BBC One HD"))),
            order(), names = true,
        )
        assertEquals("http://guide/wide.png", channel.displayLogoUrl)
        assertEquals("http://provider/bbc.png", channel.copy(name = "Another").displayLogoUrl)
    }

    @Test
    fun `the user's own logo stands over every source`() {
        EpgLogoStore.custom = mapOf(CustomizeKeys.channel(channel) to "http://mine/logo.png")
        LogoSource.entries.forEach {
            EpgLogoStore.source = it
            assertEquals("http://mine/logo.png", channel.displayLogoUrl)
        }
    }

    private fun useFolder(vararg files: String) {
        EpgLogoStore.folder = LogoFolder("/logos", files.map { FolderLogo(it, "file:///logos/$it.png") })
    }

    @Test
    fun `the folder's logo stands over every source, the one picked by hand over the folder`() {
        useFolder("bbc one")
        EpgLogoStore.icons = mapOf("bbc1.wrong" to "http://guide/bbc1.png")
        LogoSource.entries.forEach {
            EpgLogoStore.source = it
            assertEquals("file:///logos/bbc one.png", channel.displayLogoUrl)
        }
        EpgLogoStore.custom = mapOf(CustomizeKeys.channel(channel) to "http://mine/logo.png")
        LogoSource.entries.forEach {
            EpgLogoStore.source = it
            assertEquals("http://mine/logo.png", channel.displayLogoUrl)
        }
    }

    @Test
    fun `a channel with no file in the folder keeps its usual logo`() {
        useFolder("cnn")
        assertEquals("http://provider/bbc.png", channel.displayLogoUrl)
    }

    @Test
    fun `a file that did not open gives way to the usual logo`() {
        useFolder("bbc one")
        EpgLogoStore.onLogoFailed("file:///logos/bbc one.png")
        assertEquals("http://provider/bbc.png", channel.displayLogoUrl)
    }

    @Test
    fun `another site's broken logo is not held against the folder`() {
        useFolder("bbc one")
        EpgLogoStore.onLogoFailed("http://provider/bbc.png")
        assertEquals(emptySet<String>(), EpgLogoStore.unreadable)
    }

    @Test
    fun `the guide's logo picked by hand follows the match and stands over the folder`() {
        useFolder("bbc one")
        EpgLogoStore.custom = mapOf(CustomizeKeys.channel(channel) to OwnLogo.GUIDE)
        EpgLogoStore.guideIcons = mapOf("bbc1.uk" to "http://guide/bbc1.png", "bbc1.wrong" to "http://guide/wrong.png")
        assertEquals("http://guide/wrong.png", channel.displayLogoUrl)
        EpgLogoStore.matches = EpgMatchResolver(mapOf(CustomizeKeys.channel(channel) to "bbc1.uk"))
        assertEquals("http://guide/bbc1.png", channel.displayLogoUrl)
        EpgLogoStore.guideIcons = emptyMap()
        assertEquals("file:///logos/bbc one.png", channel.displayLogoUrl)
    }

    @Test
    fun `another app is given a link, never a file of this device`() {
        useFolder("bbc one")
        assertEquals("http://provider/bbc.png", channel.linkedLogoUrl)
        assertEquals(null, channel.copy(logoUrl = null).linkedLogoUrl)
        EpgLogoStore.custom = mapOf(CustomizeKeys.channel(channel) to "http://mine/logo.png")
        assertEquals("http://mine/logo.png", channel.linkedLogoUrl)
    }

    @Test
    fun `a guide the user added goes before the one every playlist gets`() {
        val rows = listOf(icon("ort", "http://shared/ort.png", -1), icon("ort", "http://added/ort.png", -2))
        assertEquals("http://added/ort.png", GuideLogos.of(rows, order(), names = false).urls()["ort"])
        assertEquals("http://added/ort.png", GuideLogos.of(rows.reversed(), order(), names = false).urls()["ort"])
    }

    @Test
    fun `a guide with its logos switched on goes before the others`() {
        val rows = listOf(icon("ort", "http://shared/ort.png", -1), icon("ort", "http://added/ort.png", -2))
        assertEquals("http://shared/ort.png", GuideLogos.of(rows, order(enabled = setOf(-1L)), names = false).urls()["ort"])
    }

    @Test
    fun `a removed guide's logos are not used`() {
        val rows = listOf(icon("ort", "http://gone/ort.png", -7))
        assertEquals(emptyMap<String, String>(), GuideLogos.of(rows, order(), names = false).urls())
    }

    private fun icon(id: String, url: String, source: Long, name: String? = null) = EpgChannelIcon(id, url, source, name)

    private fun order(enabled: Set<Long> = emptySet()) = GuideLogos.Order(
        listOf(-1L to "http://epg.it999.ru/ru2.xml.gz", -2L to "http://my.guide/epg.xml"),
        enabled,
        setOf(GuideKey.of("http://epg.it999.ru/ru2.xml.gz")),
    )
}
