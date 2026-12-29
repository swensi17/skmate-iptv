package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class GuideDefaultsTest {

    private val defaults = GuideDefaults.parse(
        """
        {"providers":[{"name":"TV Team","hosts":["tv.team","troya.tv"],"guides":["http://epg.team/tvteam.xml"]}],
         "shared":[{"name":"Shared","url":"http://example.org/ru2.xml.gz","logos":true}]}
        """.trimIndent(),
    )

    @Test
    fun ownGuideComesFirstAndProviderIsSkipped() {
        val guides = defaults.forPlaylist("My list", "http://tv.team/pl/21/abc/playlist.m3u8", "http://a.example/epg.xml, http://b.example/epg.xml.gz")
        assertEquals(listOf("http://a.example/epg.xml", "http://b.example/epg.xml.gz", "http://example.org/ru2.xml.gz"), guides.map { it.url })
        assertEquals("My list", guides.first().name)
    }

    @Test
    fun providerGuideWhenThePlaylistNamesNone() {
        val guides = defaults.forPlaylist("My list", "http://tv.team/pl/21/abc/playlist.m3u8", null)
        assertEquals(listOf("http://epg.team/tvteam.xml", "http://example.org/ru2.xml.gz"), guides.map { it.url })
        assertEquals("TV Team", guides.first().name)
    }

    @Test
    fun providerMatchesMirrorsAndSubdomainsButNotLookalikes() {
        assertEquals("TV Team", defaults.providerFor("http://www.troya.tv/pl/1/x/playlist.m3u8")?.name)
        assertEquals("TV Team", defaults.providerFor("http://s1.tv.team/pl.m3u|User-Agent=x")?.name)
        assertNull(defaults.providerFor("http://nottv.team/pl.m3u"))
        assertNull(defaults.providerFor("not a url"))
    }

    @Test
    fun sharedGuidesOnlyForAnUnknownPlaylistAndNoRepeats() {
        assertEquals(listOf("http://example.org/ru2.xml.gz"), defaults.forPlaylist("x", "http://other.example/a.m3u", "").map { it.url })
        assertEquals(1, defaults.forPlaylist("x", null, "http://example.org/ru2.xml.gz").size)
        assertEquals(true, defaults.forPlaylist("x", null, null).single().logos)
    }

    @Test
    fun shippedTableParses() {
        val file = File("src/main/assets/${GuideDefaults.ASSET}")
        val shipped = GuideDefaults.parse(file.readText())
        assertEquals("TV Team", shipped.providerFor("http://tv.team/pl/21/abc/playlist.m3u8")?.name)
    }

    @Test
    fun `a deleted playlist takes its guides along and leaves the rest`() {
        val header = "http://a.example/1.xml.gz,http://b.example/2.xml,http://c.example/3.xml"
        val gone = defaults.forPlaylist("Dima", "http://d.example/tv", header).filterNot { it.name == "Shared" }
        val left = defaults.forPlaylist("Other", "http://o.example/tv", "https://b.example/2.xml.gz")
        val listed = listOf("Dima" to "http://a.example/1.xml", "Dima" to "http://b.example/2.xml", "Mine" to "http://c.example/3.xml",
            "Shared" to "http://example.org/ru2.xml.gz", "By hand" to "http://e.example/5.xml")
            .mapIndexed { i, (name, url) -> EpgSource(id = -1L - i, name = name, url = url) }
        assertEquals(listOf("http://a.example/1.xml"), GuideDefaults.toRelease(listed, gone, left).map { it.url })
        assertEquals(2, GuideDefaults.toRelease(listed, gone, emptyList()).size)
    }

    @Test
    fun `a removed guide is not attached again under another spelling of its address`() {
        val wanted = listOf(
            DefaultGuide("TV Team", "http://epg.team/tvteam.xml", logos = false),
            DefaultGuide("it999", "http://epg.it999.ru/ru2.xml.gz", logos = true),
        )
        val left = GuideDefaults.toAttach(wanted, known = emptyList(), dismissed = listOf("https://epg.team/tvteam.xml.gz"))
        assertEquals(listOf("it999"), left.map { it.name })
        assertEquals(1, GuideDefaults.toAttach(wanted, known = listOf("http://epg.it999.ru/ru2.xml"), dismissed = emptyList()).size)
    }
}
