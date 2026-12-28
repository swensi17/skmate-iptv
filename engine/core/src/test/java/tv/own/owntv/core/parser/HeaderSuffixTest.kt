package tv.own.owntv.core.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderSuffixTest {

    /** The playlist's own address may carry them too, and the whole of it used to go to the server. */
    @Test
    fun `the headers after the bar are taken off the address`() {
        val split = HeaderSuffix.split("http://h.tv/get.php?a=1&b=2|User-Agent=My%20TV/1&referrer=http://r.tv/")
        assertEquals("http://h.tv/get.php?a=1&b=2", split.url)
        assertEquals(mapOf("User-Agent" to "My TV/1", "Referer" to "http://r.tv/"), split.headers)
    }

    @Test
    fun `an address without them stays whole`() {
        listOf("http://h.tv/list.m3u", "http://h.tv/a|b.m3u", "/storage/a|b=c.m3u").forEach {
            assertEquals(HeaderSuffix.Split(it, emptyMap()), HeaderSuffix.split(it))
        }
    }
}
