package tv.own.owntv.features.recordings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.tv.material3.Text
import java.text.NumberFormat
import tv.own.owntv.R
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.epg.guideDayLabel
import tv.own.owntv.features.epg.localMidnight
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.stageFocusLook
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageCornerShape
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/** The group label above a run of `.dl` rows: 26 from the label's top to the first row, 22 above it after a row. */
@Composable
internal fun StageListLabel(text: String, first: Boolean) {
    Text(
        text.uppercase(),
        style = stageText(12.5f, 800, 0.13.em), color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.mpx, top = if (first) 0.mpx else 8.mpx).heightIn(min = 26.mpx),
    )
}

@Composable
internal fun StatusLine(text: String, color: Color = StageColors.Muted) {
    Text(text, style = stageText(17, 500), color = color, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
}

/** `.ok`: "✓ Ready to watch", 17/700 in green. */
@Composable
internal fun StageReady() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
        tv.own.owntv.ui.components.OwnTVIcon(OwnTVIcon.CHECK, StageColors.Ok, Modifier.size(17.mpx))
        Text(stringResource(R.string.content_downloads_ready), style = stageText(17, 700), color = StageColors.Ok, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A button on the focused row (`.tool.box`, 40 high, 16 px, full text colour). */
internal data class StageAction(
    val text: String,
    val icon: OwnTVIcon,
    /** Deletes the file: never drawn in place of another action, see [StageFileRow]. */
    val removes: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * A `.dl` row, 1110 × 124 (radius 24, padding 22, gap 24): the 190 × 107 picture, title 24/700 over a
 * 17 muted line, and the 380-wide status on the right. Focused = FX, and only then do its [actions]
 * show under the status. The picture-and-title part holds focus; the actions sit to its right,
 * so ▶ reaches them and ▲ ▼ move between rows.
 */
@Composable
internal fun StageFileRow(
    title: String,
    line: String,
    /** Where the file is, or will be, on disk — the whole path, because the disk is the part worth reading. */
    path: String?,
    focus: FocusRequester,
    actions: List<StageAction>,
    onClick: (() -> Unit)?,
    onFocused: () -> Unit,
    art: @Composable () -> Unit,
    status: @Composable () -> Unit,
) {
    var hasFocus by remember { mutableStateOf(false) }
    val firstAction = remember { FocusRequester() }
    Box(
        Modifier
            .padding(bottom = 14.mpx)
            .fillMaxWidth()
            .heightIn(min = fittedRow(138.mpx) - 14.mpx)
            .onFocusChanged { hasFocus = it.hasFocus; if (it.hasFocus) onFocused() }
            .then(if (hasFocus) Modifier.stageFocusLook(StageFocus.FX, StageRadii.Corner) else Modifier)
            .focusGroup()
            .padding(horizontal = 22.mpx, vertical = 8.mpx),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.mpx), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .clickable(interactionSource = null, indication = null) {
                        if (onClick != null) onClick() else runCatching { firstAction.requestFocus() }
                    },
                horizontalArrangement = Arrangement.spacedBy(24.mpx),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(190.mpx, 107.mpx).clip(StageCornerShape)) { art() }
                Column(Modifier.weight(1f)) {
                    Text(title, style = stageText(24, 700), color = if (hasFocus) StageColors.FxText else StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(line, style = stageText(17, 400), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.mpx))
                    path?.takeIf { it.isNotBlank() }?.let {
                        Text(StorageAccess.folderLabel(it) ?: it, style = stageText(15, 500), color = StageColors.Dim, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.mpx))
                    }
                }
            }
            Column(Modifier.width(380.mpx), horizontalAlignment = Alignment.End) {
                status()
                if (hasFocus && actions.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(top = 12.mpx),
                        horizontalArrangement = Arrangement.spacedBy(8.mpx, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.mpx),
                    ) {
                        // Delete is a button of its own: when a recording ended, it took the place of Stop with the
                        // remote still on it, and a second OK deleted the file.
                        actions.forEachIndexed { i, a ->
                            androidx.compose.runtime.key(if (a.removes) -1 else i) {
                                RowAction(a, if (i == 0) Modifier.focusRequester(firstAction) else Modifier)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One button of a focused row: Watch, Stop, Delete. */
@Suppress("FunctionNaming")
@Composable
private fun RowAction(action: StageAction, modifier: Modifier) = StageSurface(
    onClick = action.onClick, radius = StageRadii.Corner, modifier = modifier.height(40.mpx),
    idle = Modifier.background(StageColors.ControlFill, StageCornerShape),
) { focused ->
    val color = if (focused) stageAccent.onAccent else StageColors.Text
    Row(
        Modifier.padding(horizontal = 16.mpx),
        horizontalArrangement = Arrangement.spacedBy(9.mpx), verticalAlignment = Alignment.CenterVertically,
    ) {
        tv.own.owntv.ui.components.OwnTVIcon(action.icon, color, Modifier.size(textIcon(18.mpx)))
        Text(action.text, style = stageText(16, 700), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Today 21:10", "Tomorrow 06:00", "Thu 2 Oct 20:15" — the guide's own day words. */
@Composable
internal fun recordingWhen(atMs: Long): String =
    guideDayLabel(localMidnight(atMs)) + " " + tv.own.owntv.ui.format.rememberBestDateFormatter("jm")(atMs)

/** 3.1 GB from a gigabyte up, 840.2 MB below it. */
@Composable
internal fun fileSize(bytes: Long): String =
    if (bytes >= 1_073_741_824L) stringResource(R.string.common_size_gb, decimal(bytes / 1_073_741_824.0))
    else stringResource(R.string.common_size_mb, decimal(bytes / 1_048_576.0))

internal fun gigabytes(bytes: Long): String = decimal(bytes.coerceAtLeast(0) / 1_073_741_824.0)

private fun decimal(value: Double): String = NumberFormat.getNumberInstance().apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(value)
