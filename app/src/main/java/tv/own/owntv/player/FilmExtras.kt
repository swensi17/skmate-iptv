package tv.own.owntv.player

import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel

/** The show on screen: its episodes, the one that plays, how much of each was seen (0..1), and the way to another. */
internal class FilmEpisodes(
    val show: () -> String,
    val all: StateFlow<List<EpisodeEntity>>,
    val playing: StateFlow<EpisodeEntity?>,
    val seen: StateFlow<Map<Long, Float>>,
    val play: (EpisodeEntity) -> Unit,
)

/** What the player alone does not know about the film or the episode on screen. */
internal class FilmExtras(val about: StateFlow<String?>, val poster: StateFlow<String?>, val episodes: FilmEpisodes?)

/** A recording or an archive has none of it: null for those. */
internal fun filmExtras(source: MainSection?, movies: MovieViewModel, series: SeriesViewModel) = when (source) {
    MainSection.MOVIES -> FilmExtras(movies.playingAbout, movies.playingPoster, episodes = null)
    MainSection.SERIES -> FilmExtras(
        series.playingAbout,
        series.playingPoster,
        FilmEpisodes(
            show = { series.playingSeries.value?.name.orEmpty() },
            all = series.playingEpisodes, playing = series.playingEpisode, seen = series.playingSeen,
            play = series::playAnother,
        ),
    )
    else -> null
}

/** A local, not a parameter: one more parameter on [PlayerHud] made R8 emit code the device refused to load. */
internal val LocalFilmExtras = compositionLocalOf<FilmExtras?> { null }

/** The seasons as they are watched, the specials last. */
internal fun seasonsOf(episodes: List<EpisodeEntity>): List<Int> =
    episodes.sortedWith(EpisodeOrder.episodes).map { it.seasonNumber }.distinct()

/** "3. Harbour"; a name that is only its number ("Part 3") stays alone, one with no name of its own is [unnamed]. */
internal fun episodeLine(episode: EpisodeEntity, show: String, unnamed: String): String {
    val name = EpisodeTitles.clean(episode.name, show)?.takeIf { !it.equals(show, ignoreCase = true) } ?: return unnamed
    val counts = name.filter(Char::isDigit).toIntOrNull() == episode.episodeNumber && name.count { it == ' ' } <= 1
    return if (counts) name else "${episode.episodeNumber}. $name"
}
