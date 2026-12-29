package tv.own.owntv.core.sync

import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.parser.M3uEntry

/**
 * What an M3U playlist holds, as its owner says it. Kept in the playlist's section switches
 * ([SourceEntity.syncLive] and the other two), which an M3U list never used: [AUTO] is all three on.
 */
enum class M3uContent(val live: Boolean, val movies: Boolean, val series: Boolean) {
    /** Every entry goes where its tag, its file, its address or its group says. */
    AUTO(true, true, true),
    LIVE(true, false, false),

    /** Films and series: an episode by its tag, its address or its name, the rest are films. */
    MOVIES(false, true, true),
    SERIES(false, false, true),
    ;

    companion object {
        /** A mix no choice makes (a backup from elsewhere) reads as [AUTO]. */
        fun of(source: SourceEntity?): M3uContent = when {
            source == null -> AUTO
            filmsOnly(source) -> MOVIES
            else -> entries.firstOrNull {
                it.live == source.syncLive && it.movies == source.syncMovies && it.series == source.syncSeries
            } ?: AUTO
        }

        /** [MOVIES] as it was kept up to 2.9.25, when it put the episodes among the films too. */
        fun filmsOnly(source: SourceEntity): Boolean =
            source.type == SourceType.M3U && !source.syncLive && source.syncMovies && !source.syncSeries
    }
}

/** Tells for every entry of one playlist whether it is a channel, a film or an episode. */
internal class M3uSorter(private val content: M3uContent) {
    private class Group(val films: Boolean, val series: Boolean) {
        /** The number of its last numbered part, see [isNextPart]. */
        var part = 0
    }

    /** A list has thousands of entries and a few dozen groups: each name is looked at once. */
    private val groups = HashMap<String, Group>()

    fun kindOf(e: M3uEntry): MediaType = when (content) {
        M3uContent.LIVE -> MediaType.LIVE
        M3uContent.MOVIES -> if (e.isSeries || isEpisode(e)) MediaType.SERIES else MediaType.MOVIE
        M3uContent.SERIES -> MediaType.SERIES
        M3uContent.AUTO -> if (e.isVod) filed(e) else streamed(e)
    }

    private fun isEpisode(e: M3uEntry): Boolean =
        XTREAM_SERIES in e.streamUrl || M3uSyncer.namesEpisode(e.name) || isNextPart(e)

    /**
     * "1", "2", "3" or "1.First steps" in a group named after the show. Only as a run from the first one: a film
     * called "300" or "9" stands alone, and a film of a numbered list carries its year.
     */
    private fun isNextPart(e: M3uEntry): Boolean {
        val group = groupOf(e.groupTitle)
        if (e.groupTitle == null || group.films || group.series || e.type != null || e.tvgType != null) return false
        val number = M3uSyncer.partNumber(e.name)?.takeIf { YEAR !in e.name } ?: return false
        val next = if (group.part == 0) number == 1 else number in group.part + 1..group.part + PART_GAP
        if (next) group.part = number
        return next
    }

    /**
     * Tagged as a film or a series, or a single video file. A film's tag loses only to a group of series and a name
     * with an episode together: whole libraries come with one tag for everything.
     */
    private fun filed(e: M3uEntry): MediaType {
        val untagged = e.type == null && e.tvgType == null
        val episode = isEpisode(e) && (untagged || groupOf(e.groupTitle).series)
        return if (e.isSeries || episode) MediaType.SERIES else MediaType.MOVIE
    }

    /**
     * Not a file. A channel, unless its address is a panel's film or episode, or both the group and the name
     * say so: a group "Films" alone also holds film channels, so the name has to carry a year or an episode. A season
     * and an episode written out are enough by themselves: a group is often called by the show.
     */
    private fun streamed(e: M3uEntry): MediaType {
        if (e.type != null || e.tvgType != null || e.catchup != null || e.tvgId != null) return MediaType.LIVE
        val group = groupOf(e.groupTitle)
        val episode = M3uSyncer.namesSeason(e.name) || (group.films || group.series) && M3uSyncer.namesEpisode(e.name)
        return when {
            XTREAM_SERIES in e.streamUrl || episode -> MediaType.SERIES
            XTREAM_MOVIE in e.streamUrl || ((group.films || group.series) && YEAR in e.name) -> MediaType.MOVIE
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

        /** A few parts may be missing from the run. */
        const val PART_GAP = 10

        /** `http://host/movie/user/password/123.m3u8` and its series twin, the way a panel hands them out. */
        val XTREAM_MOVIE = Regex("""/movie/[^/]+/[^/]+/\d+(\.\w+)?(\?.*)?$""")
        val XTREAM_SERIES = Regex("""/series/[^/]+/[^/]+/\d+(\.\w+)?(\?.*)?$""")

        // The same words and the same year as in the TV web app (packages/core, m3u/kind.ts).
        val YEAR = Regex("""[(\[/]\s*(?:19|20)\d\d\s*(?:[)\],/]|$)""")
        val FILM_WORDS = listOf("фильм", "кино", "мульт", "медиатек", "movie", "film", "vod", "cinema")
        val SERIES_WORDS = listOf("сериал", "series", "serial", "dizi", "tv show", "tvshow")
    }
}
