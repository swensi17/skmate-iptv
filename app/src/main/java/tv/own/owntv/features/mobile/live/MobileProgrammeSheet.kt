@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.StageColors

/** One programme: when it is, what it is about, and what can be done with it. */
@Composable
internal fun MobileProgrammeSheet(
    channel: ChannelEntity,
    programme: EpgProgrammeEntity,
    epg: EpgViewModel,
    playback: MobilePlayback,
    onDismiss: () -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    val time = rememberSystemTimeFormatter()
    val about by produceState(programme.description, programme.id) {
        if (value.isNullOrBlank()) value = runCatching { epg.programmeFull(programme.id)?.description }.getOrNull()
    }
    MobileSheet(programme.title, onDismiss) { close ->
        MobileScroll(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Text(
                stringResource(R.string.content_live_time_range, time(programme.startMs), time(programme.stopMs)),
                style = MobileType.Line, color = StageColors.Muted, modifier = Modifier.padding(horizontal = 16.dp),
            )
            val known = !about.isNullOrBlank()
            MobileText(
                about?.takeIf { known } ?: stringResource(R.string.tel_no_description), MobileType.Body,
                if (known) StageColors.Body else StageColors.Muted, Modifier.padding(16.dp),
            )
            if (programme.startMs <= now && programme.stopMs > now) {
                MobileRow(stringResource(R.string.content_epg_watch_channel), { close { playback.switchTo(channel) } }, icon = OwnTVIcon.PLAY)
            }
            if (epg.canCatchup(channel, programme, now)) {
                MobileRow(
                    stringResource(R.string.content_epg_watch_start), { close { playback.archive(channel, programme) } }, icon = OwnTVIcon.CATCHUP,
                )
            }
            if (programme.startMs > now) ReminderRow(channel, programme, epg)
            if (epg.canRecord(channel, programme, now)) RecordRow(channel, programme, epg)
        }
    }
}

@Composable
private fun ReminderRow(channel: ChannelEntity, programme: EpgProgrammeEntity, epg: EpgViewModel) {
    val rows by epg.reminderRows.collectAsStateWithLifecycle()
    val set = remember(rows) { epg.reminderFor(channel, programme) != null }
    MobileRow(
        stringResource(if (set) R.string.content_reminder_set else R.string.content_remind_me),
        { epg.toggleReminder(channel, programme) }, icon = OwnTVIcon.BELL,
    )
}

@Composable
private fun RecordRow(channel: ChannelEntity, programme: EpgProgrammeEntity, epg: EpgViewModel) {
    val rows by epg.recordingRows.collectAsStateWithLifecycle()
    val found = remember(rows) { epg.recordingFor(channel, programme) }
    val label = when (found?.status) {
        RecordingStatus.SCHEDULED -> R.string.common_cancel
        RecordingStatus.RECORDING -> R.string.recording_stop
        null, RecordingStatus.CANCELLED -> R.string.recording_record
        else -> return
    }
    MobileRow(
        stringResource(label),
        {
            when (found?.status) {
                RecordingStatus.SCHEDULED -> epg.cancelRecording(found)
                RecordingStatus.RECORDING -> epg.stopRecording(found)
                else -> epg.record(channel, programme)
            }
        },
        line = if (found?.status == RecordingStatus.SCHEDULED) stringResource(R.string.recording_group_scheduled) else null,
        icon = OwnTVIcon.REC,
    )
}
