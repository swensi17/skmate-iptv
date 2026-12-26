package tv.own.owntv.features.mobile.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine

/** What plays, in two lines: the channel and its programme, or the film and what stands under its name. */
internal data class PlayerTitles(val title: String, val line: String?)

@Composable
internal fun MobilePlayback.titles(): PlayerTitles {
    val meta by engine().currentMeta.collectAsStateWithLifecycle()
    val channel by models.live.previewChannel.collectAsStateWithLifecycle()
    val now by models.live.nowProgrammes.collectAsStateWithLifecycle()
    val archive by models.live.catchupActive.collectAsStateWithLifecycle()
    val playing = channel.takeIf { live } ?: return PlayerTitles(meta.title.orEmpty(), meta.subtitle)
    val recorded by models.live.archiveNowNext.collectAsStateWithLifecycle()
    val watched by models.live.watchedArchive.collectAsStateWithLifecycle()
    // Only the fact, not the seconds: they tick.
    val rewound by remember(models.live) {
        models.live.timeshiftOffsetSec.map { it != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    // In the archive the programme watched is not the one on air, and the latter is never named in its place.
    val line = when {
        archive -> meta.title.takeIf { it != playing.name } ?: meta.subtitle
        rewound -> recorded?.opened(watched?.atMs)?.title
        else -> now[playing.id]?.title
    }
    return PlayerTitles(playing.name, line)
}

/**
 * The programme a viewer opened. The archive starts on the whole minute before it, still inside the one ahead of it:
 * within that minute the one about to begin is named, or the page said another title than the one pressed.
 */
internal fun EpgNowNext.opened(atMs: Long?): XtEpgEntry? =
    next?.takeIf { atMs != null && it.startMs - atMs in 0..LEAD_IN_MS } ?: now

private const val LEAD_IN_MS = 60_000L
