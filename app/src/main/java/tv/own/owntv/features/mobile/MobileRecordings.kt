@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.layout.Column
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
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.recording.RecordingGallery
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
import tv.own.owntv.features.recordings.fileSize
import tv.own.owntv.features.recordings.recordingGroups
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.StageColors

/** What is being done with one recording: its menu, a new name, or the question before it goes. */
private enum class RecordingStep { MENU, RENAME, DELETE }

@Composable
internal fun MobileRecordings(playback: MobilePlayback, onBack: () -> Unit) {
    val vm = playback.models.recordings
    val rows by vm.rows.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val missing by vm.missingFiles.collectAsStateWithLifecycle()
    val space by vm.storage.collectAsStateWithLifecycle()
    var step by remember { mutableStateOf<Pair<Long, RecordingStep>?>(null) }
    // The menu closes before what was picked in it happens, so the recording it was about is kept apart.
    var asked by remember { mutableStateOf<Long?>(null) }
    fun go(next: RecordingStep) { step = asked?.to(next) }
    val does = rememberRecordingDoes(playback::recording, { go(RecordingStep.RENAME) }, { go(RecordingStep.DELETE) })
    val groups = recordingGroups(rows)
    val head: @Composable () -> Unit = {
        Column {
            space?.let { RecordingSpace(it, rows, missing) }
            GallerySwitch()
        }
    }
    MobileFullPage(stringResource(R.string.recording_title), onBack, widest = RowsWidth) {
        when {
            groups.isNotEmpty() -> MobileList {
                item(key = "space") { head() }
                groups.forEach { (title, list) ->
                    item(key = "g$title") { MobileGroup(stringResource(title)) }
                    items(list, key = { it.id }) { recording ->
                        RecordingRow(recording, gone = recording.filePath in missing, playback) {
                            asked = recording.id
                            step = recording.id to it
                        }
                    }
                }
            }
            loaded -> Column {
                head()
                MobileEmpty(stringResource(R.string.recording_empty), MobileArt.RECORDINGS, Modifier.weight(1f))
            }
            else -> MobileLoading()
        }
    }
    step?.let { (id, now) ->
        rows.firstOrNull { it.id == id }?.let { RecordingSteps(it, now, playback, does) { next -> step = next?.let { id to it } } }
    }
}

@Composable
private fun RecordingSteps(recording: RecordingEntity, step: RecordingStep, playback: MobilePlayback, does: (RecordingEntity) -> RecordingDoes, onStep: (RecordingStep?) -> Unit) {
    when (step) {
        RecordingStep.MENU -> RecordingMenu(recording, does(recording)) { onStep(null) }
        RecordingStep.RENAME -> RenameRecording(recording) { onStep(null) }
        RecordingStep.DELETE -> MobileConfirm(
            stringResource(R.string.settings_sources_delete_title, recording.title), null, stringResource(R.string.common_delete),
            onConfirm = { playback.models.recordings.delete(recording) }, onDismiss = { onStep(null) },
        )
    }
}

@Composable
private fun RecordingRow(recording: RecordingEntity, gone: Boolean, playback: MobilePlayback, onStep: (RecordingStep) -> Unit) {
    val vm = playback.models.recordings
    val playable = recording.status == RecordingStatus.COMPLETED && !gone
    MobileRow(
        recording.title, if (playable) ({ playback.recording(recording) }) else null,
        line = recordingLine(recording, gone), titleColor = if (gone) StageColors.Dim else StageColors.Text,
    ) {
        if (playable) OwnTVIcon(OwnTVIcon.PLAY_CIRCLE, StageColors.Muted, Modifier.size(24.dp))
        when (recording.status) {
            RecordingStatus.RECORDING -> MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.recording_stop), { vm.stop(recording) })
            RecordingStatus.SCHEDULED -> MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.common_cancel), { vm.cancel(recording) })
            // One cut short for want of space is a file too: it can be saved and shared like the others.
            else -> if (!gone && recording.bytes > 0 && recording.filePath != null) {
                MobileIconButton(OwnTVIcon.MORE, stringResource(R.string.content_key_menu), { onStep(RecordingStep.MENU) }, tint = StageColors.Muted)
            } else {
                MobileIconButton(OwnTVIcon.TRASH, stringResource(R.string.common_delete), { onStep(RecordingStep.DELETE) }, tint = StageColors.Muted)
            }
        }
    }
}

/** The channel, then what matters now: how the recording goes, how its copy goes, or when it was and why it failed. */
@Composable
private fun recordingLine(recording: RecordingEntity, gone: Boolean): String {
    val copying by koinInject<RecordingGallery>().progress.collectAsStateWithLifecycle()
    val percent = copying[recording.id]
    val day = rememberBestDateFormatter("dMMM")
    val time = rememberSystemTimeFormatter()
    val at = "${day(recording.programmeStartMs)}, ${time(recording.programmeStartMs)}"
    val rest = when (recording.status) {
        RecordingStatus.RECORDING -> listOf(runningLine(recording))
        RecordingStatus.FAILED, RecordingStatus.MISSED -> listOf(
            at, RecordingRules.displayTextOf(recording.failure, LocalContext.current.resources) ?: stringResource(R.string.recording_failed_unknown),
        )
        RecordingStatus.COMPLETED -> when {
            gone -> listOf(at, stringResource(R.string.content_downloads_file_missing))
            percent != null -> listOf(at, stringResource(R.string.tel_rec_saving, percent))
            else -> listOf(at, fileSize(recording.bytes))
        }
        else -> listOf(at)
    }
    return (listOf(recording.channelName) + rest).joinToString(" \u00b7 ")
}
