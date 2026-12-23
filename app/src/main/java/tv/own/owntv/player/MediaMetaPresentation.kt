package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.ui.format.formatSystemTime

/** Formats semantic metadata at the current Compose/resource boundary. */
@Composable
internal fun MediaMeta.localizedSubtitle(): String? {
    val rewind = rewindStartMs
    return if (rewind != null) {
        stringResource(R.string.content_rewind_at, formatSystemTime(LocalContext.current, rewind))
    } else {
        subtitle
    }
}

/** An episode's own name without its show and code (the show is the line under it), or null when it has none. */
internal fun MediaMeta.episodeName(): String? = title?.let { EpisodeTitles.clean(it, subtitle.orEmpty()) }

/** The headline: an episode's own name, "Episode 3" for one without a name, and the title as it is otherwise. */
@Composable
internal fun MediaMeta.shownTitle(): String? {
    val number = episodeNumber ?: return title
    return episodeName() ?: stringResource(R.string.player_episode_number, number)
}

/** The season, with the episode's number when the headline does not say it already. */
@Composable
internal fun MediaMeta.shownSeason(): String? {
    val season = seasonNumber ?: return null
    val episode = episodeNumber?.takeIf { episodeName() != null }
    return when {
        season == 0 -> stringResource(R.string.content_season_specials)
        episode == null -> stringResource(R.string.player_season_number, season)
        else -> stringResource(R.string.content_season_episode, season, episode)
    }
}
