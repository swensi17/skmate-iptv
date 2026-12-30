package tv.own.owntv.features.live

import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.player.LivePreviewEngine

/**
 * What is on the channels, and nothing that changes the one being watched. The search is given this alone: a row it
 * told Live TV about became the channel "on now", and the list, the guide and the next start went by it.
 */
interface ChannelGuide {
    val nowProgrammes: StateFlow<Map<Long, XtEpgEntry>>
    val previewEngine: LivePreviewEngine

    suspend fun scheduleFor(ch: ChannelEntity): EpgNowNext?

    fun ensureNowPlaying(loaded: List<ChannelEntity>, onScreen: Boolean = true)
}

/**
 * Whether the row the cursor rests on in the guide becomes the channel of the preview. Never while a picture plays in
 * full or in its corner ([overPicture], [playerBusy]): that one is being watched, and only OK changes it.
 */
internal fun guideRowIsChosen(overPicture: Boolean, playerBusy: Boolean, gridFocused: Boolean): Boolean =
    gridFocused && !overPicture && !playerBusy
