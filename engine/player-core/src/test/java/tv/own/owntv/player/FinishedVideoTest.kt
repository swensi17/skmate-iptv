package tv.own.owntv.player

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishedVideoTest {
    private var t = 1_000L
    private val clock = FinishedVideoClock { t }
    private val hour = 3_600_000L

    private val finished = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\n1.ts\n#EXTINF:6,\n2.ts\n#EXT-X-ENDLIST\n"
    private val live = "#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:80\n#EXTINF:6,\n80.ts\n#EXTINF:6,\n81.ts\n"

    @Test fun onlyAPlaylistWithItsEndIsFinished() {
        assertTrue(FinishedVideo.finishedManifest(finished))
        assertTrue(FinishedVideo.finishedManifest("#EXTM3U\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:6,\n1.ts\n"))
        assertFalse(FinishedVideo.finishedManifest(live))
        // A growing recording of a programme on air is no finished video yet.
        assertFalse(FinishedVideo.finishedManifest("#EXTM3U\n#EXT-X-PLAYLIST-TYPE:EVENT\n#EXTINF:6,\n1.ts\n"))
        assertTrue(FinishedVideo.finishedManifest("<MPD type=\"static\" mediaPresentationDuration=\"PT1H\">"))
        assertFalse(FinishedVideo.finishedManifest("<MPD type='dynamic'>"))
    }

    @Test fun theServerIsAskedThroughTheMasterPlaylist() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nv/index.m3u8\n"
        fun ask(media: String) = served(mapOf("/a.m3u8" to master, "/v/index.m3u8" to media), "/a.m3u8")
        assertEquals(true, ask(finished))
        assertEquals(false, ask(live))
        assertEquals(true, served(mapOf("/film" to "\u0000\u0000\u0000 ftypisom"), "/film"))
        assertEquals(null, served(emptyMap(), "/gone.m3u8"))
    }

    /** The answers a server would give, by path; anything else is a 404. */
    private fun served(pages: Map<String, String>, path: String): Boolean? {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val page = pages[chain.request().url.encodedPath]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (page == null) 404 else 200).message("").body(page.orEmpty().toResponseBody()).build()
        }.build()
        return FinishedVideo.ask(client, "http://tv.example$path", "test", emptyMap())
    }

    @Test fun aRowOfPressesCountsFromTheAimNotFromTheOldTime() {
        clock.learn(hour)
        clock.onTime(600_000)
        assertEquals(630_000, clock.seekBy(30_000))
        assertEquals(630_000, clock.onTime(600_500)) // libVLC still tells the old time
        assertEquals(660_000, clock.seekBy(30_000))
        assertEquals(660_800, clock.onTime(660_800))
        assertEquals(661_800, clock.onTime(661_800))
    }

    @Test fun aSeekThatLandsElsewhereIsBelievedAfterAWhile() {
        clock.learn(hour)
        clock.seekBy(600_000)
        t += 11_000
        assertEquals(500_000, clock.onTime(500_000))
    }

    @Test fun theEndsHold() {
        clock.learn(hour)
        assertEquals(0, clock.seekBy(-10_000))
        assertTrue(clock.seekBy(2 * hour) < hour)
    }

    @Test fun aDropInTheMiddleGoesOnFromThereAndTheEndStartsOver() {
        assertEquals(0, clock.resumeAt()) // a live channel: always its edge
        clock.learn(hour)
        clock.onTime(1_200_000)
        assertFalse(clock.atEnd())
        assertEquals(1_200_000, clock.resumeAt())
        t += 20_000
        clock.onTime(hour - 1_000)
        assertTrue(clock.atEnd())
        clock.restart()
        assertEquals(0, clock.resumeAt())
    }
}
