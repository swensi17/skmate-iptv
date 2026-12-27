package tv.own.owntv.core.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAddressTest {
    @Test fun `a login or a key in the address is the viewer's own`() {
        listOf(
            "http://a.tv/live/u/p/1.ts", "http://a.tv:8080/u/p/123", "http://a.tv/u/p/123.ts", "http://u:p@a.tv/1.ts",
            "http://a.tv/iptv/K7F3A9QX21/301/index.m3u8", "http://a.tv/301/video.ts?token=x", "http://a.tv/301?a=9f8e7d6c5b4a", "rtmp://a.tv/1",
        ).forEach { assertTrue(it, PersonalAddress.isPersonal(it)) }
    }

    @Test fun `an address that is the same for everybody is not`() {
        listOf("http://a.tv/8522/video.m3u8", "https://a.tv/hls/first-channel/index.m3u8", "http://a.tv/news.ts", "http://a.tv/s/301/index.m3u8?quality=hd")
            .forEach { assertFalse(it, PersonalAddress.isPersonal(it)) }
    }
}
