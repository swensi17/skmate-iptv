@file:Suppress("FunctionNaming", "LongParameterList", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.mobile.kit.FavouriteBurst
import tv.own.owntv.features.mobile.kit.FavouriteMark
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileRowButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.DevicePerf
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
    /** Its programme stands beside the list. */
    val picked: Boolean = false,
)

internal val ChannelRowHeight: Dp get() = ListPrefs.size.height
private const val LARGE_TYPE = 1.15f

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileChannelRow(
    channel: ChannelEntity,
    state: ChannelRowState,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    onFavourite: () -> Unit = {},
) {
    val accent = mobileAccent
    val feel = rememberTouch()
    var taps by remember { mutableIntStateOf(0) }
    // Told at the tap itself: the list learns of it a moment later.
    var lit by remember { mutableStateOf(false) }
    val twice = {
        lit = !state.favourite
        taps++
        feel(if (lit) MobileHaptics.DONE else MobileHaptics.OFF)
        onFavourite()
    }
    Row(
        // The light of a touch and the ground of the one watched have round corners of their own: nothing is cut.
        modifier.fillMaxWidth().heightIn(min = ChannelRowHeight)
            .channelGround(state)
            .combinedClickable(onLongClick = onMenu, onDoubleClick = if (ListPrefs.doubleTap) twice else null, onClick = felt(action = onOpen))
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            MobileChannelLogo(channel, Modifier.size(ListPrefs.size.logoWidth, ListPrefs.size.logoHeight))
            if (taps > 0) FavouriteBurst(taps, lit, Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            ChannelName(channel, state, accent)
            if (state.now != null && ListPrefs.programme) NowLine(state.now, state.nowMs, state.playing, state.playlist) else state.playlist?.let { PlaylistName(it) }
        }
        MobileRowButton(OwnTVIcon.MORE, stringResource(R.string.content_key_menu), onMenu, StageColors.Muted)
    }
}

@Composable
private fun Modifier.channelGround(state: ChannelRowState): Modifier = when {
    state.playing -> background(mobileAccent.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
    state.picked -> background(StageColors.Ink.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
    else -> this
}

private const val TILE_RATIO = 16f / 9f

/** A channel among the tiles: its logo large, the name and what is on under it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileChannelTile(channel: ChannelEntity, state: ChannelRowState, onOpen: () -> Unit, onMenu: () -> Unit, onFavourite: () -> Unit) {
    val feel = rememberTouch()
    val twice = {
        feel(if (state.favourite) MobileHaptics.OFF else MobileHaptics.DONE)
        onFavourite()
    }
    Column(
        Modifier.fillMaxWidth().channelGround(state).clip(RoundedCornerShape(4.dp))
            .combinedClickable(onLongClick = onMenu, onDoubleClick = if (ListPrefs.doubleTap) twice else null, onClick = felt(action = onOpen))
            .padding(4.dp),
    ) {
        MobileChannelLogo(channel, Modifier.fillMaxWidth().aspectRatio(TILE_RATIO))
        Column(Modifier.padding(start = 2.dp, top = 6.dp, end = 2.dp)) {
            ChannelName(channel, state, mobileAccent)
            // Its place is kept with nothing known, so the tiles of a row stay level.
            if (ListPrefs.programme) {
                ProgrammeName(state.now?.title.orEmpty(), Modifier.padding(top = 2.dp))
                val share = state.now?.let { programmeShare(it.startMs, it.stopMs, state.nowMs) }
                val line = Modifier.padding(top = 5.dp)
                if (share == null) Spacer(line.height(3.dp)) else MobileProgress(share, line, if (state.playing) mobileAccent else StageColors.Dim)
            }
        }
    }
}

/** The name and its marks. Most channels have none, and need no line made for them. */
@Composable
private fun ChannelName(channel: ChannelEntity, state: ChannelRowState, accent: Color) {
    val wasFavourite = remember { mutableStateOf(state.favourite) }
    if (!state.favourite && wasFavourite.value) SideEffect { wasFavourite.value = false }
    if (!state.favourite && !channel.catchup && !state.recording) {
        NameText(channel, state, accent)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        NameText(channel, state, accent, Modifier.weight(1f, fill = false))
        val place = Modifier.padding(start = 6.dp)
        if (state.favourite) FavouriteMark(wasFavourite, place)
        if (channel.catchup) OwnTVIcon(OwnTVIcon.CATCHUP, StageColors.Dim, place.size(14.dp))
        if (state.recording) OwnTVIcon(OwnTVIcon.REC, StageColors.Danger, place.size(14.dp), filled = true)
    }
}

@Composable
private fun NameText(channel: ChannelEntity, state: ChannelRowState, accent: Color, modifier: Modifier = Modifier) = Text(
    channelTitle(channel, state.number, state.playing), modifier, style = MobileType.Row, overflow = TextOverflow.Ellipsis,
    // Large type leaves half a name on one line.
    maxLines = if (LocalDensity.current.fontScale > LARGE_TYPE) 2 else 1,
    color = if (state.playing) accent else StageColors.Text,
)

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
    ChannelLogoTile(channel.displayLogoUrl, modifier, Modifier.fillMaxWidth().fillMaxHeight().padding(4.dp)) {
        Text(channel.name.take(2).uppercase(), style = MobileType.Button, color = StageColors.Dim)
    }
}

/**
 * What is on now, and how much of it has passed. In the accent only for the channel being watched, or the whole list
 * shouts; in the light look the line is drawn for that channel alone.
 */
@Composable
internal fun NowLine(now: XtEpgEntry, nowMs: Long, playing: Boolean, playlist: String? = null) {
    val place = Modifier.padding(top = 2.dp, end = 8.dp)
    if (playlist == null) {
        ProgrammeName(now.title, place)
    } else {
        Row(place, verticalAlignment = Alignment.CenterVertically) {
            ProgrammeName(now.title, Modifier.weight(1f))
            PlaylistName(playlist, Modifier.padding(start = 8.dp).widthIn(max = 120.dp))
        }
    }
    if (DevicePerf.lite && !playing) return
    MobileProgress(
        programmeShare(now.startMs, now.stopMs, nowMs), Modifier.padding(top = 5.dp, end = 8.dp), if (playing) mobileAccent else StageColors.Dim,
    )
}

@Composable
private fun ProgrammeName(title: String, modifier: Modifier) =
    Text(title, modifier, style = MobileType.Line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun PlaylistName(name: String, modifier: Modifier = Modifier) =
    Text(name, modifier, style = MobileType.Label, color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)

internal fun programmeShare(startMs: Long, stopMs: Long, nowMs: Long): Float =
    if (stopMs <= startMs) 0f else ((nowMs - startMs).toFloat() / (stopMs - startMs)).coerceIn(0f, 1f)

/** How much has passed: two plain bars, drawn at once and cut by nothing. */
@Composable
internal fun MobileProgress(share: Float, modifier: Modifier = Modifier, color: Color = mobileAccent) {
    val rest = StageColors.Ink.copy(alpha = 0.12f)
    Spacer(
        modifier.fillMaxWidth().height(3.dp).drawBehind {
            val passed = size.width * share.coerceIn(0f, 1f)
            drawRect(rest)
            drawRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - passed else 0f, 0f), Size(passed, size.height))
        },
    )
}
