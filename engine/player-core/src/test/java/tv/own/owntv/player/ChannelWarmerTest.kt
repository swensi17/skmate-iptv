package tv.own.owntv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelWarmerTest {
    private val asked = mutableListOf<String>()

    private fun url(n: Int, host: String = "a.tv") = "https://$host/ch$n/video.m3u8"
    private fun target(url: String) = ChannelWarmer.Target(url, null, emptyMap())
    private fun TestScope.warmer(status: Int = 200, tookMs: Long = 2_000) =
        ChannelWarmer(backgroundScope, { currentTime }) { asked += it.url; delay(tookMs); status }.slow()

    /** Both servers of these tests were seen to open a channel slowly. */
    private fun ChannelWarmer.slow() = apply { listOf("a.tv", "b.tv").forEach { opened(url(0, it), ChannelWarmer.SLOW_MS) } }

    private fun TestScope.wake(w: ChannelWarmer, url: String) { w.soon(target(url), 0); advanceTimeBy(5_000) }

    @Test fun `a playlist whose address is the same for everybody is woken`() {
        listOf("http://a.tv/8522/video.m3u8", "https://a.tv/hls/first-channel/index.m3u8", "http://a.tv/s/301/index.m3u8?quality=hd")
            .forEach { assertTrue(it, ChannelWarmer.canWarm(it)) }
    }

    @Test fun `an address with the viewer's key is left alone`() {
        listOf(
            "http://a.tv/8522/video.m3u8?token=x", "https://a.tv/iptv/K7F3A9QX21/301/index.m3u8",
            "https://a.tv/iptv/ABCDEFGH/301/index.m3u8", "http://a.tv/301/index.m3u8?a=9f8e7d6c5b4a",
        ).forEach { assertFalse(it, ChannelWarmer.canWarm(it)) }
    }

    @Test fun `accounts that count connections and raw streams are left alone`() {
        listOf(
            "http://a.tv/live/u/p/1.m3u8", "http://a.tv:8080/u/p/123.m3u8", "http://a.tv/x.m3u8?username=u&password=p",
            "http://u:p@a.tv/x.m3u8", "http://a.tv/1.ts", "http://a.tv/play/1", "ffmpeg http://localhost/ch/1_",
        ).forEach { assertFalse(it, ChannelWarmer.canWarm(it)) }
    }

    @Test fun `only the channel the cursor stopped on is asked for`() = runTest {
        val w = warmer()
        repeat(5) { w.soon(target(url(it)), 350); advanceTimeBy(100) }
        advanceTimeBy(400)
        assertEquals(listOf(url(4)), asked)
    }

    @Test fun `requests keep a pause and a channel still awake is not asked again`() = runTest {
        val w = warmer(tookMs = 10)
        w.soon(target(url(1)), 0); advanceTimeBy(20)
        w.soon(target(url(1)), 0); advanceTimeBy(20)
        w.soon(target(url(2)), 0); advanceTimeBy(ChannelWarmer.GAP_MS - 100)
        assertEquals(listOf(url(1)), asked)
        advanceTimeBy(200)
        assertEquals(listOf(url(1), url(2)), asked)
    }

    @Test fun `a server that refused is left alone`() = runTest {
        val w = warmer(status = 403)
        wake(w, url(1)); wake(w, url(2)); wake(w, url(2, "b.tv"))
        assertEquals(listOf(url(1), url(2, "b.tv")), asked)
        advanceTimeBy(ChannelWarmer.REFUSED_MS)
        wake(w, url(3))
        assertEquals(3, asked.size)
    }

    @Test fun `a server that answers at once is not asked any more`() = runTest {
        val w = warmer(tookMs = 100)
        repeat(ChannelWarmer.FAST_RUN + 3) { wake(w, url(it)) }
        assertEquals(ChannelWarmer.FAST_RUN, asked.size)
    }

    @Test fun `opening a channel keeps its own request and drops another's`() = runTest {
        var dropped = 0
        val w = ChannelWarmer(backgroundScope, { currentTime }) { try { awaitCancellation() } finally { dropped++ } }.slow()
        w.soon(target(url(1)), 0); advanceTimeBy(10)
        w.cancel(keep = url(1)); advanceTimeBy(10)
        assertEquals(0, dropped)
        w.cancel(keep = url(2)); advanceTimeBy(10)
        assertEquals(1, dropped)
    }

    @Test fun `a server whose picture broke after a neighbour was woken is left alone`() = runTest {
        val w = warmer()
        w.soon(target(url(2)), 0); advanceTimeBy(3_000)
        w.blame(url(1, "b.tv"))
        w.soon(target(url(3)), 0); advanceTimeBy(3_000)
        assertEquals(2, asked.size)
        w.blame(url(1))
        w.soon(target(url(4)), 0); advanceTimeBy(3_000)
        assertEquals(2, asked.size)
    }

    @Test fun `only a server that opened a channel slowly is asked`() = runTest {
        val w = ChannelWarmer(backgroundScope, { currentTime }) { asked += it.url; 200 }
        w.opened(url(1), ChannelWarmer.SLOW_MS - 1)
        wake(w, url(2))
        assertTrue(asked.isEmpty())
        w.opened(url(2), ChannelWarmer.SLOW_MS)
        wake(w, url(3)); wake(w, url(3, "b.tv"))
        assertEquals(listOf(url(3)), asked)
    }

    @Test fun `a break long after is not the warmer's`() = runTest {
        val w = warmer()
        w.soon(target(url(2)), 0); advanceTimeBy(ChannelWarmer.BLAME_MS + 1_000)
        w.blame(url(1))
        w.soon(target(url(3)), 0); advanceTimeBy(3_000)
        assertEquals(2, asked.size)
    }
}
