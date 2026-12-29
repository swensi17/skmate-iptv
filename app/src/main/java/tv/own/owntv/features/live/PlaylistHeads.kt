package tv.own.owntv.features.live

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.switchedOnPlaylists
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageSheetItem
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent

/** "All playlists" among the ids of playlists, as [SettingsRepository.defaultSourceId] keeps it. */
internal const val ALL_PLAYLISTS = -1L

/** The lines of the playlists that stand over the groups of the open one ([above], itself the last) and under them. */
internal data class HeadOrder(val above: List<Long>, val below: List<Long>)

/**
 * The playlists one under another, the groups of the open one right beneath it, as on the TV web apps. All of them
 * together come last: their groups would push the playlists themselves far down the list. [active] that is none of
 * [ids] is a playlist removed or switched off, and then all are shown.
 */
internal fun headOrder(ids: List<Long>, active: Long): HeadOrder {
    if (ids.size < 2) return HeadOrder(emptyList(), emptyList())
    val all = ids + ALL_PLAYLISTS
    val open = all.indexOf(active).takeIf { it >= 0 } ?: all.lastIndex
    return HeadOrder(all.take(open + 1), all.drop(open + 1))
}

/** The open playlist's groups folded by the viewer; kept while the app runs. */
private var folded by mutableStateOf(false)

/** The playlists of the category list, each a line that unfolds its own groups. Nothing with one playlist. */
@Stable
internal class PlaylistHeads(
    private val names: Map<Long, String>,
    val order: HeadOrder,
    /** A line of a playlist has the cursor: the open category must not take it away. */
    private val cursor: MutableState<Boolean>,
    private val open: (Long) -> Unit,
) {
    private val focus = (order.above + order.below).associateWith { FocusRequester() }

    val focused: Boolean get() = cursor.value

    val isFolded: Boolean get() = folded && order.above.isNotEmpty()

    /** The open playlist's own line, where there is one. */
    val openFocus: FocusRequester? get() = order.above.lastOrNull()?.let(focus::get)

    fun pick(id: Long) {
        val here = id == order.above.last()
        folded = here && !folded
        if (!here) open(id)
    }

    fun rows(scope: LazyListScope, above: Boolean, sheet: Boolean, modifier: Modifier) {
        (if (above) order.above else order.below).forEach { id ->
            scope.item(key = "__playlist__$id") {
                val requester = focus.getValue(id)
                val opened = above && id == order.above.last() && !isFolded
                val place = Modifier.focusRequester(requester).then(modifier)
                    .onFocusChanged { cursor.value = it.hasFocus }
                HeadRow(id, names[id], opened, sheet, place)
            }
        }
    }

    @Suppress("FunctionNaming")
    @Composable
    private fun HeadRow(id: Long, name: String?, opened: Boolean, sheet: Boolean, modifier: Modifier) {
        val accent = stageAccent
        StageSheetItem(
            text = name ?: stringResource(R.string.content_all_playlists),
            onClick = { pick(id) },
            icon = if (name == null) OwnTVIcon.LAYERS else OwnTVIcon.PLAYLIST,
            selected = opened,
            maxLines = 2,
            trailing = { on ->
                val color = if (on) accent.onAccent else StageColors.Muted
                OwnTVIcon(if (opened) OwnTVIcon.CHEVRON_UP else OwnTVIcon.CHEVRON_DOWN, color, Modifier.size(24.mpx))
            },
            modifier = modifier.then(if (sheet) Modifier else Modifier.fillMaxWidth().padding(bottom = 2.mpx)),
        )
    }
}

/** The playlists for a category list of [section], or none where there is one playlist or no choice between them. */
@Composable
internal fun rememberPlaylistHeads(
    section: MediaType,
    listState: LazyListState,
    searching: Boolean,
    onOpen: () -> Unit,
): PlaylistHeads {
    val opened by rememberUpdatedState(onOpen)
    val settings: SettingsRepository = koinInject()
    val sourceDao: SourceDao = koinInject()
    val scope = rememberCoroutineScope()
    val sources by remember(settings, sourceDao) { profileSources(settings, sourceDao) }
        .collectAsStateWithLifecycle(emptyList())
    val active by settings.defaultSourceId.collectAsStateWithLifecycle(ALL_PLAYLISTS)
    var picked by remember { mutableStateOf<Long?>(null) }
    val cursor = remember { mutableStateOf(false) }
    val names = sources.filter { it.has(section) }.associate { it.id to it.name }
    val heads = remember(names, active, searching) {
        val order = headOrder(if (searching) emptyList() else names.keys.toList(), active)
        PlaylistHeads(names, order, cursor) { id ->
            picked = id
            opened()
            scope.launch { settings.setDefaultSource(id) }
        }
    }
    // The line pressed is somewhere else now, with its groups under it: the list and the cursor go there.
    LaunchedEffect(heads) {
        if (picked == null || heads.order.above.lastOrNull() != picked) return@LaunchedEffect
        picked = null
        runCatching { listState.scrollToItem((heads.order.above.size - 1).coerceAtLeast(0)) }
        withFrameNanos { }
        runCatching { heads.openFocus?.requestFocus() }
    }
    return heads
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private fun profileSources(settings: SettingsRepository, sourceDao: SourceDao): Flow<List<SourceEntity>> =
    settings.activeProfileId.flatMapLatest {
        if (it < 0) flowOf(emptyList()) else switchedOnPlaylists(settings, sourceDao, it)
    }

private fun SourceEntity.has(section: MediaType): Boolean = when (section) {
    MediaType.LIVE -> syncLive
    MediaType.MOVIE -> syncMovies
    else -> syncSeries
}
