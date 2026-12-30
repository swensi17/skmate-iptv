@file:Suppress("MagicNumber")

package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupOption
import tv.own.owntv.ui.stage.StagePopupRadio
import tv.own.owntv.ui.theme.mpx

private const val PERCENT = 100
private const val SEEN = 0.95f

/** The windows only a film or an episode has, over its picture. */
@Composable
internal fun filmDialog(which: HudDialog, player: PlaybackEngine, onDismiss: () -> Unit) {
    val extras = LocalFilmExtras.current
    val episodes = extras?.episodes
    when {
        which == HudDialog.SKIPS && LocalFilmSkips.current != null -> skipDialog(onDismiss)
        which == HudDialog.EPISODES && episodes != null -> episodesDialog(episodes, onDismiss)
        which == HudDialog.ABOUT && extras != null -> extras.page(player, onDismiss)
        // The film gave way to something without them while the window was opening.
        else -> LaunchedEffect(Unit) { onDismiss() }
    }
}

/** The episodes of one season, opened on the one that plays; ◀ ▶ on the row above them turn the seasons. */
@Composable
private fun episodesDialog(from: FilmEpisodes, onDismiss: () -> Unit) {
    val all by from.all.collectAsStateWithLifecycle()
    val playing by from.playing.collectAsStateWithLifecycle()
    val seen by from.seen.collectAsStateWithLifecycle()
    val seasons = remember(all) { seasonsOf(all) }
    var turned by remember { mutableIntStateOf(0) }
    val own = seasons.indexOf(playing?.seasonNumber).coerceAtLeast(0)
    val at = (own + turned).coerceIn(0, (seasons.size - 1).coerceAtLeast(0))
    val season = seasons.getOrNull(at)
    val shown = remember(all, season) { all.filter { it.seasonNumber == season }.sortedBy { it.episodeNumber } }
    val state = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val header = if (seasons.size > 1) 1 else 0
    val current = shown.indexOfFirst { it.id == playing?.id }
    BackHandler { onDismiss() }
    // Only as it opens: turning the seasons keeps the cursor on their row.
    LaunchedEffect(shown.isNotEmpty()) {
        if (shown.isEmpty()) return@LaunchedEffect
        runCatching { state.scrollToItem((current + header - 1).coerceAtLeast(0)) }
        requestFocusRetrying(focus)
    }
    val specials = stringResource(R.string.content_season_specials)
    StagePopup(onDismiss = onDismiss, title = from.show(), eyebrow = null, scroll = false) {
        ListColumn(
            state = state, modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(4.mpx),
        ) {
            if (header > 0) {
                item(key = "seasons") {
                    StepperRow(
                        title = stringResource(R.string.content_seasons),
                        value = if (season == 0) specials else season.toString(), step = 1,
                        canStep = { it in seasons.indices }, current = at, onStep = { turned = at + it - own },
                    )
                }
            }
            items(shown.size, key = { shown[it].id }) { i ->
                val episode = shown[i]
                val on = episode.id == playing?.id
                episodeRow(
                    episode, from.show(), if (on) null else seen[episode.id] ?: 0f,
                    if (i == current.coerceAtLeast(0)) Modifier.focusRequester(focus) else Modifier,
                ) {
                    onDismiss()
                    if (!on) from.play(episode)
                }
            }
        }
    }
}

/** [seen]: how much of it was watched, null for the one on screen. */
@Composable
private fun episodeRow(
    episode: EpisodeEntity,
    show: String,
    seen: Float?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val playing = seen == null
    val percent = ((seen ?: 0f) * PERCENT).toInt()
    StagePopupOption(
        title = episodeLine(episode, show, stringResource(R.string.player_episode_number, episode.episodeNumber)),
        // How far it was watched; the one on screen is marked instead.
        value = when {
            seen == null || percent <= 0 -> null
            else -> stringResource(R.string.player_percent, if (seen >= SEEN) PERCENT else percent)
        },
        onClick = onClick, modifier = modifier, chosen = playing,
        trailing = if (playing) { f -> StagePopupRadio(true, f) } else null,
    )
}
