package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Whether OK opens the panel on the timeline: behind live ([offsetSec]) on a channel that can be wound. */
internal fun opensOnTimeline(canWind: Boolean, offsetSec: Int?): Boolean = canWind && offsetSec != null

/** The recently watched channels under the info: none behind live, where the panel is for winding the archive. */
internal fun <T> recentsBehindLive(recents: List<T>, offsetSec: Int?): List<T> =
    if (offsetSec == null) recents else emptyList()

/** [recentsBehindLive] for the player. [offset] moves every second: only live turning into an archive is read here. */
@Composable
internal fun recentsUnderInfo(offset: (() -> Int?)?): List<TvBoxRecent> {
    val read by rememberUpdatedState(offset)
    val behind by remember { derivedStateOf { read?.invoke()?.let { 1 } } }
    return recentsBehindLive(LocalTvBoxRecent.current, behind)
}
