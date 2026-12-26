package tv.own.owntv.core.sync

import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.parser.M3uEntry

/**
 * What an M3U playlist holds, as its owner says it. Kept in the playlist's section switches
 * ([SourceEntity.syncLive] and the other two), which an M3U list never used: [AUTO] is all three on.
 */
enum class M3uContent(val live: Boolean, val movies: Boolean, val series: Boolean) {
    /** Every entry goes where its tag, its file, its address or its group says. */
    AUTO(true, true, true),
    LIVE(true, false, false),
    MOVIES(false, true, false),
    SERIES(false, false, true),
    ;

    companion object {
        /** A mix no choice makes (a backup from elsewhere) reads as [AUTO]. */
        fun of(source: SourceEntity?): M3uContent = entries.firstOrNull {
            source != null && it.live == source.syncLive && it.movies == source.syncMovies && it.series == source.syncSeries
        } ?: AUTO
    }
}

/** Tells for every entry of one playlist whether it is a channel, a film or an episode. */
internal class M3uSorter(private val content: M3uContent) {
    private class Group(val films: Boolean, val series: Boolean)

    /** A list has thousands of entries and a few dozen groups: each name is looked at once. */
    private val groups = HashMap<String, Group>()

    fun kindOf(e: M3uEntry): MediaType = when (content) {
        M3uContent.LIVE -> MediaType.LIVE
        M3uContent.MOVIES -> MediaType.MOVIE
        M3uContent.SERIES -> MediaType.SERIES
        M3uContent.AUTO -> if (e.isVod) filed(e) else streamed(e)
    }

    /** Tagged as a film or a series, or a single video file. A tag wins over everything else. */
    private fun filed(e: M3uEntry): MediaType {
        val untagged = e.type == null && e.tvgType == null
        val episode = untagged && (XTREAM_SERIES in e.streamUrl || M3uSyncer.namesEpisode(e.name))
        return if (e.isSeries || episode) MediaType.SERIES else MediaType.MOVIE
    }

    /**
     * Not a file. A channel, unless its address is a panel's film or episode, or both the group and the name
     * say so: a group "Films" alone also holds film channels, so the name has to carry a year or an episode.
     */
    private fun streamed(e: M3uEntry): MediaType {
        if (e.type != null || e.tvgType != null || e.catchup != null || e.tvgId != null) return MediaType.LIVE
        val group = groupOf(e.groupTitle)
        val episode = (group.films || group.series) && M3uSyncer.namesEpisode(e.name)
        return when {
            XTREAM_SERIES in e.streamUrl || episode -> MediaType.SERIES
            XTREAM_MOVIE in e.streamUrl || (group.films && YEAR in e.name) -> MediaType.MOVIE
            else -> MediaType.LIVE
        }
    }

    private fun groupOf(title: String?): Group {
        if (title == null) return NONE
        return groups.getOrPut(title) {
            val name = title.lowercase()
            Group(films = FILM_WORDS.any { it in name }, series = SERIES_WORDS.any { it in name })
        }
    }

    private companion object {
        val NONE = Group(films = false, series = false)

        /** `http://host/movie/user/password/123.m3u8` and its series twin, the way a panel hands them out. */
        val XTREAM_MOVIE = Regex("""/movie/[^/]+/[^/]+/\d+(\.\w+)?(\?.*)?$""")
        val XTREAM_SERIES = Regex("""/series/[^/]+/[^/]+/\d+(\.\w+)?(\?.*)?$""")
        val YEAR = Regex("""[(\[](19|20)\d\d[)\]]""")
        val FILM_WORDS = listOf("фильм", "мультфильм", "movie", "film", "vod", "cinema")
        val SERIES_WORDS = listOf("сериал", "series", "serial", "dizi", "tv show")
    }
}
