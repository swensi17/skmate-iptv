@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.recording.RecordingRules
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileConfirm
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileGroup
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.recordings.recordingGroups
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.StageColors

@Composable
internal fun MobileRecordings(playback: MobilePlayback, onBack: () -> Unit) {
    val vm = playback.models.recordings
    val rows by vm.rows.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val missing by vm.missingFiles.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<RecordingEntity?>(null) }
    val groups = recordingGroups(rows)
    MobileFullPage(stringResource(R.string.recording_title), onBack, widest = RowsWidth) {
        when {
            groups.isNotEmpty() -> MobileList {
                groups.forEach { (title, list) ->
                    item(key = "g$title") { MobileGroup(stringResource(title)) }
                    items(list, key = { it.id }) { recording ->
                        RecordingRow(recording, gone = recording.filePath in missing, playback) { removing = recording }
                    }
                }
            }
            loaded -> MobileEmpty(stringResource(R.string.recording_empty), MobileArt.RECORDINGS)
            else -> MobileLoading()
        }
    }
    removing?.let { recording ->
        MobileConfirm(
            stringResource(R.string.settings_sources_delete_title, recording.title), null, stringResource(R.string.common_delete),
            onConfirm = { vm.delete(recording) }, onDismiss = { removing = null },
        )
    }
}

@Composable
private fun RecordingRow(recording: RecordingEntity, gone: Boolean, playback: MobilePlayback, onDelete: () -> Unit) {
    val vm = playback.models.recordings
    val playable = recording.status == RecordingStatus.COMPLETED && !gone
    val problem = when (recording.status) {
        RecordingStatus.FAILED, RecordingStatus.MISSED ->
            RecordingRules.displayTextOf(recording.failure, LocalContext.current.resources) ?: stringResource(R.string.recording_failed_unknown)
        else -> null
    }
    val day = rememberBestDateFormatter("dMMM")
    val time = rememberSystemTimeFormatter()
    MobileRow(
        recording.title, if (playable) ({ playback.recording(recording) }) else null,
        line = listOfNotNull(recording.channelName, "${day(recording.programmeStartMs)}, ${time(recording.programmeStartMs)}", problem).joinToString(" \u00b7 "),
        titleColor = if (gone) StageColors.Dim else StageColors.Text,
    ) {
        if (playable) OwnTVIcon(OwnTVIcon.PLAY_CIRCLE, StageColors.Muted, Modifier.size(24.dp))
        when (recording.status) {
            RecordingStatus.RECORDING -> MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.recording_stop), { vm.stop(recording) })
            RecordingStatus.SCHEDULED -> MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.common_cancel), { vm.cancel(recording) })
            else -> MobileIconButton(OwnTVIcon.TRASH, stringResource(R.string.common_delete), onDelete, tint = StageColors.Muted)
        }
    }
}
