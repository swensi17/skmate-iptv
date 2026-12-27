@file:Suppress("FunctionNaming", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.recording.RecordingGallery
import tv.own.owntv.core.recording.RecordingManager
import tv.own.owntv.core.storage.MediaTarget
import tv.own.owntv.core.update.PublicDownloads
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.settings.SwitchRow
import tv.own.owntv.ui.components.OwnTVIcon

/** What the rows of the menu do. The page keeps it: the menu is gone by the time a question of Android's is answered. */
internal class RecordingDoes(
    val watch: (() -> Unit)?,
    val save: (silent: Boolean) -> Unit,
    val share: () -> Unit,
    val rename: () -> Unit,
    val delete: () -> Unit,
)

@Composable
internal fun rememberRecordingDoes(onWatch: (RecordingEntity) -> Unit, onRename: () -> Unit, onDelete: () -> Unit): (RecordingEntity) -> RecordingDoes {
    val gallery = koinInject<RecordingGallery>()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val withAccess = rememberGalleryAccess()
    val noShare = stringResource(R.string.tel_rec_share_failed)
    return { recording ->
        RecordingDoes(
            watch = if (recording.status == RecordingStatus.COMPLETED) ({ onWatch(recording) }) else null,
            save = { silent -> withAccess { gallery.save(recording, silent) } },
            share = { scope.launch { if (!share(context, gallery, recording)) showFailure(noShare) } },
            rename = onRename, delete = onDelete,
        )
    }
}

/** What can be done with a recording that is on the phone. */
@Composable
internal fun RecordingMenu(recording: RecordingEntity, does: RecordingDoes, onDismiss: () -> Unit) {
    val gallery = koinInject<RecordingGallery>()
    val copying by gallery.progress.collectAsStateWithLifecycle()
    val saved by produceState(false, recording.id, copying) { value = withContext(Dispatchers.IO) { gallery.copyOf(recording) != null } }
    MobileListSheet(recording.title, onDismiss) { close ->
        does.watch?.let { watch -> item { MobileRow(stringResource(R.string.content_key_watch), { close(watch) }, icon = OwnTVIcon.PLAY) } }
        copyRows(copying[recording.id], saved, { close { gallery.cancel(recording.id) } }) { silent -> close { does.save(silent) } }
        item { MobileRow(stringResource(R.string.common_share), { close(does.share) }, icon = OwnTVIcon.SHARE) }
        item { MobileRow(stringResource(R.string.content_rename), { close(does.rename) }, icon = OwnTVIcon.PENCIL) }
        item { MobileRow(stringResource(R.string.common_delete), { close(does.delete) }, icon = OwnTVIcon.TRASH) }
    }
}

private fun LazyListScope.copyRows(percent: Int?, saved: Boolean, onCancel: () -> Unit, onSave: (silent: Boolean) -> Unit) {
    if (percent != null) {
        item {
            MobileRow(stringResource(R.string.common_cancel), onCancel, line = stringResource(R.string.tel_rec_saving, percent), icon = OwnTVIcon.CLOSE)
        }
        return
    }
    item {
        MobileRow(
            stringResource(R.string.tel_rec_to_gallery), { onSave(false) },
            line = if (saved) stringResource(R.string.tel_rec_already) else null, icon = OwnTVIcon.IMAGE,
        )
    }
    item { MobileRow(stringResource(R.string.tel_rec_silent), { onSave(true) }, icon = OwnTVIcon.VOLUME_MUTE) }
}

@Composable
internal fun RenameRecording(recording: RecordingEntity, onDismiss: () -> Unit) {
    val recordings = koinInject<RecordingManager>()
    var name by rememberSaveable(recording.id) { mutableStateOf(recording.title) }
    MobileSheet(stringResource(R.string.content_rename), onDismiss) { close ->
        MobileField(stringResource(R.string.tel_rec_name), name, { name = it }, Modifier.padding(horizontal = 16.dp), last = true, first = true)
        MobileButton(
            stringResource(R.string.common_save), { close { recordings.rename(recording, name) } },
            Modifier.fillMaxWidth().padding(16.dp), enabled = name.isNotBlank(),
        )
    }
}

/** Whether new recordings are copied to the gallery by themselves. */
@Composable
internal fun GallerySwitch() {
    val withAccess = rememberGalleryAccess()
    SwitchRow(
        OwnTVIcon.IMAGE, stringResource(R.string.tel_rec_auto), RecordingPrefs.toGallery, stringResource(R.string.tel_rec_auto_line, RecordingGallery.folder),
    ) { on -> if (on) withAccess { RecordingPrefs.toGallery = true } else RecordingPrefs.toGallery = false }
}

/** Android 9 and older let nobody write to Movies without asking the viewer; newer ones need nothing. */
@Composable
private fun rememberGalleryAccess(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val refused = stringResource(R.string.tel_rec_no_access)
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val next = waiting
        waiting = null
        if (granted) next?.invoke() else showFailure(refused)
    }
    return { action ->
        if (PublicDownloads.canWrite(context)) {
            action()
        } else {
            waiting = action
            ask.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

/** Hands the recording to another app: its mp4 copy when there is one, more of them open that. */
private suspend fun share(context: Context, gallery: RecordingGallery, recording: RecordingEntity): Boolean {
    val uri = withContext(Dispatchers.IO) { runCatching { addressOf(context, gallery.copyOf(recording) ?: recording.filePath) }.getOrNull() }
        ?: return false
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "video/*"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(recording.title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return runCatching { context.startActivity(Intent.createChooser(send, recording.title)) }.isSuccess
}

private fun addressOf(context: Context, stored: String?): Uri? = when {
    stored.isNullOrBlank() -> null
    MediaTarget.isDocument(stored) -> Uri.parse(stored)
    else -> File(stored).takeIf { it.exists() }?.let { FileProvider.getUriForFile(context, context.packageName + ".fileprovider", it) }
}
