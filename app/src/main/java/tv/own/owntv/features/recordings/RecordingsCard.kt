package tv.own.owntv.features.recordings

import android.content.Context
import android.os.Build
import android.os.storage.StorageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/**
 * The glass card beside the list (526 wide, radius 30, padding 30): ● Recordings, "Nothing recorded yet" (or
 * how many there are), how to record, Open TV Guide, and under a divider the next scheduled recording.
 */
@Composable
internal fun RecordingsCard(
    recordings: List<RecordingEntity>,
    recorded: Int,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = stageAccent.accent
    val next = remember(recordings) { recordings.filter { it.status == RecordingStatus.SCHEDULED }.minByOrNull { it.programmeStartMs } }
    Column(modifier.stageGlass(30.mpx).padding(30.mpx)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
            tv.own.owntv.ui.components.OwnTVIcon(OwnTVIcon.REC, accent, Modifier.size(18.mpx), filled = true)
            Text(stringResource(R.string.recording_title), style = stageText(18, 700), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            if (recorded == 0) stringResource(R.string.recording_card_empty_title) else pluralStringResource(R.plurals.recording_card_count, recorded, recorded),
            style = stageText(30, 800), color = StageColors.Text, modifier = Modifier.padding(top = 14.mpx, bottom = 8.mpx),
        )
        Text(stringResource(R.string.recording_card_body), style = stageText(18, 500).copy(lineHeight = 27.mpxSp), color = StageColors.Muted)
        StageButton(
            text = stringResource(R.string.recording_open_guide), onClick = onOpenGuide, icon = OwnTVIcon.EPG,
            height = 58.mpx, textSize = 20, modifier = Modifier.padding(top = 22.mpx),
        )
        if (next != null) {
            Box(Modifier.padding(top = 28.mpx, bottom = 22.mpx).fillMaxWidth().height(1.mpx).background(StageColors.Ink.copy(alpha = 0.1f)))
            Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
                tv.own.owntv.ui.components.OwnTVIcon(OwnTVIcon.CLOCK, StageColors.Muted, Modifier.size(18.mpx))
                Text(stringResource(R.string.recording_group_scheduled), style = stageText(18, 700), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(top = 14.mpx), horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
                tv.own.owntv.features.live.LivePlate(next.channelIconUrl, 70.mpx, 50.mpx)
                Column {
                    Text(next.title, style = stageText(20, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        recordingWhen(next.programmeStartMs) + stringResource(R.string.content_epg_bits_separator) + next.channelName,
                        style = stageText(16, 500), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * The volume's own name as Android words it, in the user's language — "USB drive", "Internal shared
 * storage", a stick's label. [root] is the recordings folder (a path or a document-tree URI); blank or null = the
 * app's own folder. Null when the system cannot say, and the crumb then shows the free space alone.
 */
internal fun volumeName(context: Context, root: String?): String? = runCatching {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
    val sm = context.getSystemService(StorageManager::class.java)
    val volume = if (root != null && root.startsWith("content://")) {
        val id = android.net.Uri.decode(root.substringAfterLast('/')).substringBefore(':')
        sm.storageVolumes.firstOrNull { if (id == "primary") it.isPrimary else it.uuid.equals(id, ignoreCase = true) }
    } else {
        sm.getStorageVolume(java.io.File(root?.takeIf { it.isNotBlank() } ?: StorageAccess.defaultRoot(context).absolutePath))
    }
    volume?.getDescription(context)
}.getOrNull()
