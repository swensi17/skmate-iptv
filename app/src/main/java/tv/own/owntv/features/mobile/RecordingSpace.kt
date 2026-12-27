@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.recording.RecordingRoom
import tv.own.owntv.core.recording.RecordingStorageInfo
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.recordings.fileSize
import tv.own.owntv.ui.theme.StageColors

private const val SECOND_MS = 1_000L
private const val MINUTE = 60L
private const val HOUR = 3_600L

/** The place recordings take and what is left, with how long that lasts. */
@Composable
internal fun RecordingSpace(info: RecordingStorageInfo, rows: List<RecordingEntity>, missing: Set<String>) {
    val taken = remember(rows, missing) { rows.filter { it.filePath != null && it.filePath !in missing }.sumOf { it.bytes } }
    val seconds = remember(rows, info) { secondsLeft(rows, info) }
    val low = RecordingRoom.isLow(seconds)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            stringResource(R.string.tel_rec_taken, fileSize(taken)) + " \u00b7 " + stringResource(R.string.files_free, fileSize(info.freeBytes)),
            style = MobileType.Body, color = StageColors.Text,
        )
        SpaceBar(taken, info, if (low) StageColors.Danger else mobileAccent)
        Text(spaceLine(seconds), style = MobileType.Line, color = if (low) StageColors.Danger else StageColors.Muted)
    }
}

/** Recordings first, then whatever else fills the storage; the rest of the bar is free. */
@Composable
private fun SpaceBar(taken: Long, info: RecordingStorageInfo, color: Color) {
    val other = StageColors.Ink.copy(alpha = 0.3f)
    val ground = StageColors.Ink.copy(alpha = 0.1f)
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).drawBehind {
            val total = info.totalBytes.coerceAtLeast(1L).toFloat()
            val used = ((info.totalBytes - info.freeBytes) / total).coerceIn(0f, 1f)
            val ours = (taken / total).coerceIn(0f, used)
            fun part(share: Float, paint: Color) {
                val width = size.width * share
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRoundRect(paint, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            }
            part(1f, ground)
            part(used, other)
            part(ours, color)
        },
    )
}

private fun secondsLeft(rows: List<RecordingEntity>, info: RecordingStorageInfo): Long =
    RecordingRoom.secondsLeft(info.freeBytes, RecordingRoom.rate(rows, System.currentTimeMillis()))

@Composable
private fun spaceLine(seconds: Long): String {
    val minutes = RecordingRoom.roundedMinutes(seconds)
    if (minutes == 0) return stringResource(R.string.tel_rec_full)
    val hour = MINUTE.toInt()
    val time = if (minutes >= hour) {
        stringResource(R.string.content_duration_hours, minutes / hour, minutes % hour)
    } else {
        stringResource(R.string.content_duration_minutes, minutes)
    }
    return stringResource(R.string.tel_rec_lasts, time)
}

/** Under Record in a menu: how the recording goes while it runs, and before it only that there is little space. */
@Composable
internal fun recordLine(playback: MobilePlayback, channel: ChannelEntity): String? {
    val vm = playback.models.recordings
    val rows by vm.rows.collectAsStateWithLifecycle()
    val info = vm.storage.collectAsStateWithLifecycle().value ?: return null
    val seconds = remember(rows, info) { secondsLeft(rows, info) }
    val running = rows.firstOrNull { it.status == RecordingStatus.RECORDING && it.channelId == channel.id }
    return when {
        running != null -> runningLine(running) + " \u00b7 " + spaceLine(seconds)
        RecordingRoom.isLow(seconds) -> spaceLine(seconds)
        else -> null
    }
}

/** How long a recording has been going and what it weighs, second by second. */
@Composable
internal fun runningLine(recording: RecordingEntity): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(SECOND_MS)
        }
    }
    val seconds = ((now - (recording.startedAt ?: now)) / SECOND_MS).coerceAtLeast(0L)
    val minutes = (seconds / MINUTE % MINUTE).toInt()
    val rest = (seconds % MINUTE).toInt()
    val time = if (seconds >= HOUR) {
        stringResource(R.string.common_timestamp_hours, (seconds / HOUR).toInt(), minutes, rest)
    } else {
        stringResource(R.string.common_timestamp_minutes, minutes, rest)
    }
    return time + " \u00b7 " + fileSize(recording.bytes)
}
