package tv.own.owntv.core.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.parser.M3uEntry
import tv.own.owntv.core.parser.M3uParser

/** Where the entries of an M3U list go, by themselves and as its owner says. */
class M3uContentTest {

    private fun entry(inf: String, url: String): M3uEntry = runBlocking {
        val out = mutableListOf<M3uEntry>()
        M3uParser().parse("#EXTM3U\n#EXTINF:-1 $inf\n$url\n".byteInputStream()) { out += it }
        out.single()
    }

    private fun kind(inf: String, url: String, content: M3uContent = M3uContent.AUTO) = M3uSorter(content).kindOf(entry(inf, url))

    @Test
    fun `an untagged episode is a series, a film stays a film`() {
        assertEquals(MediaType.SERIES, kind(",Кухня S02E05", "http://x.test/a/1.mkv"))
        assertEquals(MediaType.SERIES, kind(",Кухня 2 Сезон 5 Серия", "http://x.test/a/1.mp4"))
        assertEquals(MediaType.SERIES, kind(",Pilot", "http://x.test/series/u/p/77.mp4"))
        assertEquals(MediaType.MOVIE, kind(",Sintel", "http://x.test/a/2.mkv"))
        assertEquals(MediaType.MOVIE, kind("""tvg-type="movie",Кухня S02E05""", "http://x.test/a/1.mkv"))
    }

    @Test
    fun `a film that is a stream is told by its address, or by its group and year`() {
        assertEquals(MediaType.MOVIE, kind(",Sintel", "http://x.test/movie/u/p/5.m3u8?t=1"))
        assertEquals(MediaType.MOVIE, kind("""group-title="Фильмы",Брат (1997)""", "http://x.test/hls/brat.m3u8"))
        assertEquals(MediaType.SERIES, kind("""group-title="Сериалы",Кухня s01e02""", "http://x.test/hls/k.m3u8"))
    }

    @Test
    fun `channels stay channels`() {
        assertEquals(MediaType.LIVE, kind("""group-title="Фильмы",Кинохит""", "http://x.test/hls/kino.m3u8"))
        assertEquals(MediaType.LIVE, kind("""group-title="Кино",2x2""", "http://x.test/live/u/p/1.ts"))
        assertEquals(MediaType.LIVE, kind("""tvg-id="f1" group-title="Films",Best (1990)""", "http://x.test/live/9.m3u8"))
        assertEquals(MediaType.LIVE, kind("""catchup="default" group-title="Series",Show S01E01""", "http://x.test/live/9.m3u8"))
    }

    @Test
    fun `the owner's word wins over everything`() {
        val film = """tvg-type="movie",Sintel""" to "http://x.test/a/2.mkv"
        val channel = """tvg-id="1",Первый""" to "http://x.test/live/1.ts"
        for ((content, kind) in listOf(
            M3uContent.LIVE to MediaType.LIVE, M3uContent.MOVIES to MediaType.MOVIE, M3uContent.SERIES to MediaType.SERIES,
        )) {
            assertEquals(kind, kind(film.first, film.second, content))
            assertEquals(kind, kind(channel.first, channel.second, content))
        }
    }

    @Test
    fun `the choice is kept in the section switches, and an older list reads as auto`() {
        fun source(c: M3uContent) = SourceEntity(
            name = "a", type = SourceType.M3U, url = "http://x", syncLive = c.live, syncMovies = c.movies, syncSeries = c.series,
        )
        for (c in M3uContent.entries) assertEquals(c, M3uContent.of(source(c)))
        assertEquals(M3uContent.AUTO, M3uContent.of(SourceEntity(name = "a", type = SourceType.M3U, url = "http://x")))
        assertEquals(M3uContent.AUTO, M3uContent.of(source(M3uContent.AUTO).copy(syncSeries = false)))
    }

    @Test
    fun `a russian episode name gives the show, the season and the episode`() {
        val parsed = M3uSyncer.parseM3uEpisode("Кухня Сезон 2, Серия 15")
        assertEquals(Triple("Кухня", 2, 15), Triple(parsed.show, parsed.season, parsed.episode))
    }
}
