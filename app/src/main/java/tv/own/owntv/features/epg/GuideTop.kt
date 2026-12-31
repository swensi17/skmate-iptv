package tv.own.owntv.features.epg

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.ui.components.rested
import tv.own.owntv.ui.theme.fontGrowth
import tv.own.owntv.ui.theme.mpx

/**
 * What stands over the grid: the [video] (none over the picture) and the programme under the cursor. Holding ▲ ▼
 * passes channel after channel: all of this follows the one it stops on, and nothing here is composed on the way.
 */
@Suppress("FunctionNaming")
@Composable
internal fun RowScope.GuideTop(
    grid: GuideGridState,
    now: Long,
    full: suspend (Long) -> EpgProgrammeEntity?,
    video: (@Composable (ChannelEntity?) -> Unit)?,
    corner: @Composable BoxScope.() -> Unit,
) {
    val clock by rememberUpdatedState(now)
    val top by produceState(grid.picked(now), grid) {
        val stopped = snapshotFlow { grid.need.isHeld to grid.picked(clock) }.filterNot { (isHeld, _) -> isHeld }
        stopped.map { (_, picked) -> picked }.distinctUntilChanged().rested().collect {
            // The cursor goes first: the large title and the text are the next frame's work.
            withFrameNanos { }
            value = it
        }
    }
    val channel = top?.first
    video?.invoke(channel)
    Box(Modifier.weight(1f).fillMaxHeight()) {
        if (channel != null) {
            // A larger font takes its room from the gap above, not from the last line of the text.
            val above = (BLOCK_TOP / fontGrowth()).mpx
            val place = Modifier.padding(start = if (video == null) 0.mpx else BLOCK_START.mpx, top = above)
            GuidePicked(channel, top?.second, now, full, place.widthIn(max = BLOCK_WIDTH.mpx))
        }
        corner()
    }
}

@Suppress("FunctionNaming")
@Composable
private fun GuidePicked(
    channel: ChannelEntity,
    programme: EpgProgrammeEntity?,
    now: Long,
    full: suspend (Long) -> EpgProgrammeEntity?,
    modifier: Modifier,
) {
    val whole by produceState<EpgProgrammeEntity?>(null, programme?.id) {
        value = programme?.id?.takeIf { it > 0 }?.let { full(it) }
    }
    // Until the full text is read, [whole] is still the programme before this one.
    val shown = whole?.takeIf { it.id == programme?.id } ?: programme
    val name = ProviderTags.parse(channel.name).name
    GuideProgrammeBlock(
        eyebrow = shown?.let { programmeEyebrow(it, name, now) },
        title = shown?.title ?: name,
        details = if (shown == null) stringResource(R.string.content_epg_no_programme) else programmeDetailsLine(shown),
        synopsis = shown?.description,
        modifier = modifier,
    )
}

private const val BLOCK_TOP = 76f
private const val BLOCK_START = 46
private const val BLOCK_WIDTH = 1080
