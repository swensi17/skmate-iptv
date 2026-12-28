@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.FavouriteRow
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.recordLine
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.StageColors

/** The menu itself, or the sheet that takes its place. */
private enum class MenuPart { MENU, ABOUT, LOGO }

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
    var part by remember { mutableStateOf(MenuPart.MENU) }
    var going by remember { mutableStateOf(MenuPart.MENU) }
    if (part != MenuPart.MENU) {
        if (part == MenuPart.ABOUT) MobileAboutSheet(channel, vm, onDismiss) else MobileLogoSheet(channel, vm, onDismiss)
        return
    }
    val hidden = stringResource(R.string.settings_customize_hidden)
    val back = stringResource(R.string.tel_undo)
    MobileListSheet(channel.name, { if (going == MenuPart.MENU) onDismiss() else part = going }) { close ->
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
            MobileRow(stringResource(R.string.content_media_overview), { going = MenuPart.ABOUT; close {} }, icon = OwnTVIcon.INFO)
        }
        item {
            FavouriteRow(isFavourite, { vm.toggleFavorite(channel) }, close)
        }
        item {
            MobileRow(
                stringResource(if (isRecording) R.string.recording_stop else R.string.recording_record),
                { close { if (isRecording) vm.stopRecordingOn(channel) else vm.recordNow(channel) } },
                line = recordLine(playback, channel), icon = OwnTVIcon.REC,
            )
        }
        item {
            MobileRow(stringResource(R.string.content_channel_logo), { going = MenuPart.LOGO; close {} }, icon = OwnTVIcon.IMAGE)
        }
        item {
            MobileRow(stringResource(R.string.content_hide_channel), { close { vm.hideChannel(channel); saidHidden(hidden, channel.name, back) { vm.unhideChannel(channel) } } }, icon = OwnTVIcon.EYE_OFF)
        }
    }
}

/** What is on [channel] now and what it is about, without leaving the list. */
@Composable
private fun MobileAboutSheet(channel: ChannelEntity, live: LiveViewModel, onDismiss: () -> Unit) {
    val listed by live.nowProgrammes.collectAsStateWithLifecycle()
    // The list knows only the title; the description is read for this one channel.
    val read by produceState<ChannelNow?>(null, channel.id) { value = ChannelNow(live.scheduleFor(channel)?.now) }
    val programme = read?.programme ?: listed[channel.id]
    val time = rememberSystemTimeFormatter()
    MobileSheet(programme?.title ?: channel.name, onDismiss) {
        MobileScroll(Modifier.fillMaxWidth().weight(1f, fill = false), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
            if (programme != null) {
                Text(
                    "${stringResource(R.string.content_live_time_range, time(programme.startMs), time(programme.stopMs))} \u00b7 ${channel.name}",
                    style = MobileType.Line, color = StageColors.Muted,
                )
            }
            val text = programme?.description?.takeIf { it.isNotBlank() }
            when {
                text != null -> MobileText(text, MobileType.Body, StageColors.Body, Modifier.padding(top = 16.dp))
                read == null -> OwnTVSpinner(sizeDp = 32, color = mobileAccent)
                else -> MobileText(
                    stringResource(if (programme == null) R.string.content_no_guide else R.string.tel_no_description),
                    MobileType.Body, StageColors.Muted, Modifier.padding(top = if (programme == null) 0.dp else 16.dp),
                )
            }
        }
    }
}

/** The answer of the guide; it may be that nothing is known. */
private class ChannelNow(val programme: XtEpgEntry?)
