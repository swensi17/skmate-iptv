@file:Suppress("FunctionNaming", "LongParameterList", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.mobile.kit.FavouriteMark
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** What a channel's row shows besides the channel itself. */
internal data class ChannelRowState(
    val now: XtEpgEntry?,
    val nowMs: Long,
    val playing: Boolean,
    val favourite: Boolean,
    val recording: Boolean,
    val number: Boolean,
    /** The playlist it comes from, where several are shown together. */
    val playlist: String? = null,
)

private const val LARGE_TYPE = 1.15f

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileChannelRow(
    channel: ChannelEntity,
    state: ChannelRowState,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = mobileAccent
    // Large type leaves half a name on one line.
    val nameLines = if (LocalDensity.current.fontScale > LARGE_TYPE) 2 else 1
    Row(
        modifier.wholeRow().fillMaxWidth().heightIn(min = 68.dp).clip(RoundedCornerShape(16.dp))
            .then(if (state.playing) Modifier.background(accent.copy(alpha = 0.14f)) else Modifier)
            .combinedClickable(onLongClick = onMenu, onClick = felt(action = onOpen))
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MobileChannelLogo(channel, Modifier.size(width = 64.dp, height = 48.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    channelTitle(channel, state.number, state.playing), style = MobileType.Row, maxLines = nameLines, overflow = TextOverflow.Ellipsis,
                    color = if (state.playing) accent else StageColors.Text, modifier = Modifier.weight(1f, fill = false),
                )
                FavouriteMark(state.favourite, Modifier.padding(start = 6.dp))
                if (channel.catchup) OwnTVIcon(OwnTVIcon.CATCHUP, StageColors.Dim, Modifier.padding(start = 6.dp).size(14.dp))
                if (state.recording) OwnTVIcon(OwnTVIcon.REC, StageColors.Danger, Modifier.padding(start = 6.dp).size(14.dp), filled = true)
            }
            if (state.now != null) NowLine(state.now, state.nowMs, state.playing, state.playlist) else state.playlist?.let { PlaylistName(it) }
        }
        MobileIconButton(OwnTVIcon.MORE, stringResource(R.string.content_key_menu), onMenu, tint = StageColors.Muted)
    }
}

/** The number stands back, the name is what is looked for. */
@Composable
private fun channelTitle(channel: ChannelEntity, number: Boolean, playing: Boolean): AnnotatedString {
    val n = channel.number?.takeIf { number && it > 0 } ?: return AnnotatedString(channel.name)
    val quiet = if (playing) mobileAccent else StageColors.Dim
    return buildAnnotatedString {
        withStyle(SpanStyle(color = quiet, fontWeight = FontWeight.Normal)) { append("$n  ") }
        append(channel.name)
    }
}

@Composable
internal fun MobileChannelLogo(channel: ChannelEntity, modifier: Modifier = Modifier) {
    ChannelLogoTile(channel.displayLogoUrl, modifier.clip(RoundedCornerShape(10.dp)), Modifier.fillMaxWidth().fillMaxHeight().padding(4.dp)) {
        Text(channel.name.take(2).uppercase(), style = MobileType.Button, color = StageColors.Dim)
    }
}

/** What is on now, and how much of it has passed. In the accent only for the channel being watched, or the whole list shouts. */
@Composable
internal fun NowLine(now: XtEpgEntry, nowMs: Long, playing: Boolean, playlist: String? = null) {
    Row(Modifier.padding(top = 2.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            now.title, style = MobileType.Line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (playlist != null) PlaylistName(playlist, Modifier.padding(start = 8.dp).widthIn(max = 120.dp))
    }
    MobileProgress(programmeShare(now.startMs, now.stopMs, nowMs), Modifier.padding(top = 5.dp, end = 8.dp), if (playing) mobileAccent else StageColors.Dim)
}

@Composable
private fun PlaylistName(name: String, modifier: Modifier = Modifier) =
    Text(name, modifier, style = MobileType.Label, color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)

internal fun programmeShare(startMs: Long, stopMs: Long, nowMs: Long): Float =
    if (stopMs <= startMs) 0f else ((nowMs - startMs).toFloat() / (stopMs - startMs)).coerceIn(0f, 1f)

@Composable
internal fun MobileProgress(share: Float, modifier: Modifier = Modifier, color: Color = mobileAccent) {
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(StageColors.Ink.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(color, CircleShape))
    }
}
