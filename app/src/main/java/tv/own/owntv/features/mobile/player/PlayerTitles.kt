package tv.own.owntv.features.mobile.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine

/** What plays, in two lines: the channel and its programme, or the film and what stands under its name. */
internal data class PlayerTitles(val title: String, val line: String?)

@Composable
internal fun MobilePlayback.titles(): PlayerTitles {
    val meta by engine().currentMeta.collectAsStateWithLifecycle()
    if (!live) return PlayerTitles(meta.title.orEmpty(), meta.subtitle)
    val channel by models.live.previewChannel.collectAsStateWithLifecycle()
    val now by models.live.nowProgrammes.collectAsStateWithLifecycle()
    val archive by models.live.catchupActive.collectAsStateWithLifecycle()
    val playing = channel ?: return PlayerTitles(meta.title.orEmpty(), meta.subtitle)
    // In the archive the programme watched is not the one on air: the player itself knows its name.
    val line = if (archive) meta.title.takeIf { it != playing.name } ?: meta.subtitle else now[playing.id]?.title
    return PlayerTitles(playing.name, line)
}
