@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.recordLine
import tv.own.owntv.ui.components.OwnTVIcon

/** What can be done with a channel: opened by holding its row or by its three dots. */
@Composable
internal fun MobileChannelMenu(
    channel: ChannelEntity,
    playback: MobilePlayback,
    onProgramme: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val vm = playback.models.live
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val recording by vm.recordingChannelIds.collectAsStateWithLifecycle()
    val isFavourite = channel.id in favourites
    val isRecording = channel.id in recording
    MobileListSheet(channel.name, onDismiss) { close ->
        item {
            MobileRow(stringResource(R.string.content_key_watch), { close { playback.switchTo(channel) } }, icon = OwnTVIcon.PLAY)
        }
        item {
            MobileRow(
                stringResource(R.string.common_nav_guide),
                line = if (channel.catchup) stringResource(R.string.content_catchup) else null,
                onClick = { close { onProgramme(channel) } }, icon = OwnTVIcon.EPG,
            )
        }
        item {
            MobileRow(
                stringResource(if (isFavourite) R.string.content_remove_favourite else R.string.content_add_favourite),
                { close { vm.toggleFavorite(channel) } }, icon = OwnTVIcon.STAR,
            )
        }
        item {
            MobileRow(
                stringResource(if (isRecording) R.string.recording_stop else R.string.recording_record),
                { close { if (isRecording) vm.stopRecordingOn(channel) else vm.recordNow(channel) } },
                line = recordLine(playback, channel), icon = OwnTVIcon.REC,
            )
        }
        item {
            MobileRow(stringResource(R.string.content_hide_channel), { close { vm.hideChannel(channel) } }, icon = OwnTVIcon.EYE_OFF)
        }
    }
}
