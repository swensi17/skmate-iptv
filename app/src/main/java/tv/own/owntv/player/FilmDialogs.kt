@file:Suppress("MagicNumber")

package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.ui.components.programmePoster
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupOption
import tv.own.owntv.ui.stage.StagePopupRadio
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

private const val PERCENT = 100
private const val SEEN = 0.95f
private const val ABOUT_STEP = 180f
private const val ABOUT_POSTER = 220
private const val ABOUT_WIDTH = 860
private const val ABOUT_GAP = 28

/** The windows only a film or an episode has, over its picture. */
@Composable
internal fun filmDialog(which: HudDialog, meta: MediaMeta, onDismiss: () -> Unit) {
    val extras = LocalFilmExtras.current
    val episodes = extras?.episodes
    when {
        which == HudDialog.EPISODES && episodes != null -> episodesDialog(episodes, onDismiss)
        which == HudDialog.ABOUT && extras != null -> aboutDialog(extras, meta, onDismiss)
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

/**
 * What the film or the episode is about. Only to read: ▲ ▼ scroll it, OK and Back close it. With a poster it stands
 * on the left from the window's top, and beside it, from the same line, the name and the text right under it.
 */
@Composable
private fun aboutDialog(extras: FilmExtras, meta: MediaMeta, onDismiss: () -> Unit) {
    val about by extras.about.collectAsStateWithLifecycle()
    val poster by extras.poster.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) { requestFocusRetrying(focus) }
    val overview = stringResource(R.string.content_media_overview)
    StagePopup(
        onDismiss = onDismiss, title = overview.takeIf { poster == null }, eyebrow = null, scroll = false,
        width = ABOUT_WIDTH.mpx,
    ) {
        val held = Modifier.weight(1f, fill = false).focusRequester(focus).readKeys(scroll, onDismiss).focusable()
        if (poster == null) {
            Box(held.listScroll(scroll)) { aboutText(about, Modifier.padding(vertical = 8.mpx)) }
        } else {
            Row(held, horizontalArrangement = Arrangement.spacedBy(ABOUT_GAP.mpx)) {
                programmePoster(poster, ABOUT_POSTER.mpx)
                Column(Modifier.weight(1f)) {
                    Text(
                        meta.subtitle?.takeIf { it.isNotBlank() } ?: overview, style = stageText(18, 600),
                        color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        meta.title.orEmpty(), style = stageText(34, 800), color = StageColors.Text,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.mpx, bottom = 14.mpx),
                    )
                    Box(Modifier.weight(1f, fill = false).listScroll(scroll)) { aboutText(about) }
                }
            }
        }
    }
}

@Composable
private fun aboutText(about: String?, modifier: Modifier = Modifier) = Text(
    about.orEmpty(), modifier, color = StageColors.ItemText, style = stageText(21, 400).copy(lineHeight = 32.mpxSp),
)

/** The keys of a window that is only read: ▲ ▼ scroll it, OK closes it once there is nothing to scroll. */
@Composable
private fun Modifier.readKeys(scroll: ScrollState, onDismiss: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    return onKeyEvent { e ->
        val by = when (e.key) {
            Key.DirectionDown -> ABOUT_STEP
            Key.DirectionUp -> -ABOUT_STEP
            else -> null
        }
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        // On release: the OK that opened the window is still held down.
        if (ok && e.type == KeyEventType.KeyUp && scroll.maxValue == 0) onDismiss()
        if (by != null && e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(by) }
        by != null
    }
}
