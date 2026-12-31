package tv.own.owntv.core.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

/** What the saved playlists tell the cleaner, and a crash whose text cannot be read. */
class ReportCleanerTest {
    @After
    fun forget() = ReportCleaner.remember(emptyList())

    private fun panel(login: String, password: String, url: String = "http://a.example") =
        SourceEntity(name = "Panel", type = SourceType.XTREAM, url = url, username = login, password = password)

    @Test
    fun `an account of a saved playlist goes wherever it stands`() {
        ReportCleaner.remember(listOf(panel("viewer-one", "p/w'(9)")))
        listOf("no viewer-one here", "answer p/w'(9) refused", "answer p%2Fw%27%289%29 refused", "VIEWER-ONE").forEach {
            val out = ReportCleaner.clean(it)
            assertTrue(out, "***" in out)
            listOf("viewer-one", "p/w'(9)", "p%2Fw").forEach { secret -> assertFalse(out, out.contains(secret, ignoreCase = true)) }
        }
    }

    @Test
    fun `the account inside a playlist's link is known too`() {
        val link = "http://b.example/get.php?username=in-link&password=hidden-77&type=m3u"
        ReportCleaner.remember(listOf(SourceEntity(name = "Link", type = SourceType.M3U, url = link)))
        assertEquals("*** and ***", ReportCleaner.clean("in-link and hidden-77"))
    }

    @Test
    fun `a trace stays readable even when the login is a part of its names`() {
        ReportCleaner.remember(listOf(panel("player", "owntv")))
        val trace = "tv.own.player.OpenException: player refused\n\tat tv.own.player.Engine.open(Engine.kt:12)\n\t... 3 more"
        assertEquals(trace.replace("player refused", "*** refused"), ReportCleaner.clean(trace))
    }

    @Test
    fun `a crash whose text cannot be read is written without it`() {
        val thrown = IllegalStateException("http://a.example/live/u/p/1.ts", IllegalArgumentException("secret=1"))
        val out = ReportCleaner.crash(thrown) { error("no text") }
        assertTrue(out, out.startsWith("java.lang.IllegalStateException\n\tat "))
        assertTrue(out, "Caused by: java.lang.IllegalArgumentException" in out)
        assertTrue(out, "ReportCleanerTest.kt:" in out)
        assertFalse(out, "a.example" in out || "secret" in out)
    }

    @Test
    fun `a very long text does not hold the crash up`() {
        val started = System.nanoTime()
        val out = ReportCleaner.clean("x:".repeat(400_000))
        assertTrue("${out.length}", out.length < 5_000)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 3_000)
    }
}
