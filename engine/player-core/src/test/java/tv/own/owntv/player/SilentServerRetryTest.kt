package tv.own.owntv.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.network.HttpClient

/** A clockless walk through one tune: the watchdog looks every second, the server answers a name after so long, or never. */
class SilentServerRetryTest {

    @Before fun reset() = LiveStreamQuirks.clearForTest()
    @After fun tearDown() = LiveStreamQuirks.clearForTest()

    private val vlc = HttpClient.DEFAULT_USER_AGENT
    private val other = HttpClient.FALLBACK_USER_AGENT

    private class Tuned(val asked: List<String>, val openedAfterMs: Long?, val failedAfterMs: Long? = null)

    /** What [LivePreviewEngine]'s watchdog does with a channel that has never played: one reconnect, then the error. */
    private fun tune(url: String, own: String? = null, answersAfterMs: (String) -> Long?): Tuned {
        val retry = SilentServerRetry().apply { begin() }
        val asked = mutableListOf<String>()
        var total = 0L
        var reconnects = 0
        while (true) {
            val agent = own ?: retry.agent(url)
            asked += agent
            var silent = 0L
            var reopened = false
            while (!reopened) {
                silent += LOOK_MS
                val answer = answersAfterMs(agent)
                if (answer != null && silent >= answer) {
                    retry.answered(url, own != null)
                    return Tuned(asked, total + silent)
                }
                if (retry.due(url, silent, own != null)) {
                    reopened = true
                } else if (silent > retry.openTimeoutMs(USUAL_MS)) {
                    val spent = retry.spent(url)
                    retry.lost()
                    if (spent || reconnects++ == 1) return Tuned(asked, null, total + silent)
                    reopened = true
                }
            }
            total += silent
        }
    }

    @Test
    fun `a server silent to the default name opens under the other one and is remembered`() {
        val first = tune("http://a.example/live/1/playlist.m3u8") { if (it == vlc) null else 250L }
        assertEquals(listOf(vlc, other), first.asked)
        assertTrue(first.openedAfterMs!! <= 5_000L)
        val second = tune("http://a.example/live/2/playlist.m3u8") { if (it == vlc) null else 250L }
        assertEquals(listOf(other), second.asked)
        assertEquals(1_000L, second.openedAfterMs)
    }

    @Test
    fun `a server silent to every name is not remembered and fails without a third try`() {
        val url = "http://b.example/live/1/playlist.m3u8"
        val tuned = tune(url) { null }
        assertEquals(null, tuned.openedAfterMs)
        assertEquals(listOf(vlc, other), tuned.asked)
        assertTrue(tuned.failedAfterMs!! <= 14_000L)
        assertFalse(LiveStreamQuirks.blocksDefaultUserAgent(url))
    }

    @Test
    fun `a slow server still opens`() {
        assertTrue(tune("http://c.example/1.m3u8") { 6_500L }.openedAfterMs != null)
    }

    @Test
    fun `a slow server that takes only the default name opens on the next press`() {
        val url = "http://d.example/1.m3u8"
        assertEquals(listOf(vlc, other), tune(url) { if (it == vlc) 7_000L else null }.asked)
        val again = tune(url) { if (it == vlc) 7_000L else null }
        assertEquals(listOf(vlc), again.asked)
        assertEquals(7_000L, again.openedAfterMs)
        assertFalse(LiveStreamQuirks.blocksDefaultUserAgent(url))
    }

    /** It may have been down that one time: the other name is not given up for the rest of the session. */
    @Test
    fun `a server that was down is asked under the other name again later`() {
        val url = "http://g.example/1.m3u8"
        tune(url) { null }
        tune(url) { null }
        assertEquals(listOf(vlc, other), tune(url) { if (it == vlc) null else 250L }.asked)
    }

    @Test
    fun `a server that has answered the default name is left to be slow`() {
        val host = "http://e.example"
        assertEquals(listOf(vlc), tune("$host/1.m3u8") { 300L }.asked)
        val slow = tune("$host/2.m3u8") { 7_000L }
        assertEquals(listOf(vlc), slow.asked)
        assertEquals(7_000L, slow.openedAfterMs)
    }

    @Test
    fun `a name from the playlist or the settings is never replaced`() {
        val url = "http://f.example/1.m3u8"
        val tuned = tune(url, own = "HlsWinkPlayer") { null }
        assertEquals(listOf("HlsWinkPlayer", "HlsWinkPlayer"), tuned.asked)
        assertFalse(LiveStreamQuirks.blocksDefaultUserAgent(url))
        assertTrue(LiveStreamQuirks.defaultUserAgentUnproven(url))
    }

    @Test
    fun `the saved copy of a channel on this device is never asked again`() {
        assertFalse(LiveStreamQuirks.defaultUserAgentUnproven("http://127.0.0.1:4555/token.ts"))
    }

    private companion object {
        const val LOOK_MS = 1_000L
        const val USUAL_MS = 10_000L
    }
}
