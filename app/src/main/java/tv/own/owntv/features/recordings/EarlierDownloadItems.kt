package tv.own.owntv.features.recordings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

private val FailColor = Color(0xFFEF4444)

/** What the row of a film or episode saved earlier can be told. */
internal class EarlierActions(
    val onPlay: (DownloadEntity) -> Unit,
    val onExternal: (DownloadEntity) -> Unit,
    val onDelete: (DownloadEntity) -> Unit,
)

/** The key of a film or episode saved earlier in the list, see [recordingKey]. */
internal fun earlierKey(id: Long): String = "d_$id"

/** Films and episodes saved with an earlier version, under one label after the recordings. */
@Suppress("LongParameterList")
internal fun LazyListScope.earlierDownloadItems(
    downloads: List<DownloadEntity>,
    details: Map<Long, DownloadDetails>,
    /** Paths whose file is gone: those offer only Delete. */
    missing: Set<String>,
    first: Boolean,
    focusOf: (String) -> FocusRequester,
    onFocused: (String) -> Unit,
    actions: EarlierActions,
) {
    if (downloads.isEmpty()) return
    item(key = "hdr_earlier") { StageListLabel(stringResource(R.string.recording_group_earlier), first) }
    items(downloads, key = { earlierKey(it.id) }) { d ->
        val key = earlierKey(d.id)
        EarlierRow(d, details[d.id], d.filePath in missing, focusOf(key), { onFocused(key) }, actions)
    }
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun EarlierRow(
    d: DownloadEntity,
    info: DownloadDetails?,
    gone: Boolean,
    focus: FocusRequester,
    onFocused: () -> Unit,
    actions: EarlierActions,
) {
    // One cut short has a part of the file on the disk: there is nothing to watch in it, only a place to free.
    val watchable = d.status == DownloadStatus.COMPLETED && !gone
    val art = info?.artUrl?.takeIf { it.isNotBlank() } ?: d.posterUrl?.takeIf { it.isNotBlank() }
    StageFileRow(
        title = info?.title ?: d.title,
        line = earlierLine(d, info),
        path = d.filePath,
        onFocused = onFocused,
        focus = focus,
        actions = buildList {
            val external = stringResource(R.string.content_downloads_external)
            if (watchable) add(StageAction(external, OwnTVIcon.EXTERNAL) { actions.onExternal(d) })
            val delete = stringResource(R.string.common_delete)
            add(StageAction(delete, OwnTVIcon.TRASH, removes = true) { actions.onDelete(d) })
        },
        onClick = if (watchable) ({ actions.onPlay(d) }) else null,
        art = {
            if (art != null) {
                AsyncImage(art, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxSize().background(StageColors.ControlFill), contentAlignment = Alignment.Center) {
                    OwnTVIcon(OwnTVIcon.MOVIES, StageColors.Dim, Modifier.size(36.mpx))
                }
            }
        },
    ) {
        when {
            gone -> StatusLine(stringResource(R.string.content_downloads_file_missing), FailColor)
            watchable -> StageReady()
            else -> StatusLine(stringResource(R.string.recording_earlier_unfinished))
        }
    }
}

/** "2026 · 1 h 38 min · 1080p · 3.1 GB" for a film, "Season 1 · Episode 3 · 2.4 GB" for an episode. */
@Composable
private fun earlierLine(d: DownloadEntity, info: DownloadDetails?): String = buildList {
    info?.year?.let { add(it.toString()) }
    info?.season?.let { add(stringResource(R.string.content_season, it)) }
    info?.episode?.let { add(stringResource(R.string.player_episode_number, it)) }
    if (info?.season == null) info?.runtimeSecs?.takeIf { it >= SECONDS_IN_MINUTE }?.let { add(vodRuntime(it)) }
    info?.quality?.let { add(it) }
    val bytes = if (d.status == DownloadStatus.COMPLETED) d.totalBytes else d.downloadedBytes
    if (bytes > 0) add(fileSize(bytes))
}.joinToString(stringResource(R.string.content_epg_bits_separator))

private const val SECONDS_IN_MINUTE = 60
