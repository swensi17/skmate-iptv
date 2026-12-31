package tv.own.owntv.features.live

import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.LocalLitAhead
import tv.own.owntv.ui.stage.OnAirChip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.widthIn
import tv.own.owntv.ui.components.GuideStatusText
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.stage.PartText
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.features.shell.sign
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.plateInk
import tv.own.owntv.ui.theme.stageTone
import androidx.compose.foundation.background
import tv.own.owntv.features.shell.components.cardStop
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawWithContent
import tv.own.owntv.ui.components.reportOkHeld
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.live.ProviderName
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.parser.EpgDetails
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.shell.awayFromMenu
import tv.own.owntv.features.shell.isUpPress
import tv.own.owntv.features.shell.keepsTaps
import tv.own.owntv.features.shell.panelEndLine
import tv.own.owntv.features.shell.towardsMenu
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ChannelSpinner
import tv.own.owntv.ui.components.trapVerticalFocusExit
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.pictureLogoTile
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.stage.shownColor
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.StageGroupLabel
import tv.own.owntv.ui.stage.StageLiveBadge
import tv.own.owntv.ui.stage.PLAYLIST_NAME_WIDTH
import tv.own.owntv.ui.stage.StagePlaylistCorner
import tv.own.owntv.ui.stage.StagePlaylistName
import tv.own.owntv.ui.stage.StageProgress
import tv.own.owntv.ui.stage.StageRow
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.stage.StageSheetItem
import tv.own.owntv.ui.stage.StageSpecChip
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.StageTag
import tv.own.owntv.ui.stage.drawInnerRing
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.stage.stageSelectedBar
import tv.own.owntv.ui.stage.VideoPlate
import tv.own.owntv.ui.stage.wordPlate
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/*
 * Live TV in the Stage design: the header, the channel rows, the stage on the right,
 * and the category list as a sheet (Stage layout) or a column (Separate panels). LiveScreen owns the
 * state and the focus plumbing; these only draw.
 */

private val Tabular = "tnum"

/** The open category 46/800, as over the list in the player, then its channels (no ‹ when the column is on screen). */
@Composable
internal fun LiveHeader(category: String, count: Int, showChevron: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(22.mpx), verticalAlignment = Alignment.Bottom) {
        Text(
            category, Modifier.weight(1f, fill = false), style = stageText(46, 800, (-1).mpxSp),
            color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // TV-box look: just the title, no ‹ · count line.
        if (!tv.own.owntv.features.shell.TvBoxNav) Row(
            Modifier.padding(bottom = 3.mpx),
            horizontalArrangement = Arrangement.spacedBy(12.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showChevron) OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, StageColors.Muted, Modifier.size(20.mpx))
            Text(
                pluralStringResource(R.plurals.content_live_channel_count, count, count),
                style = stageText(20, 500), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * `.chrow`: 84 high, 20 padding, 18 gap — number (50, right-aligned, 20/600 dim), white logo plate
 * 76×54, name 22/700, "programme · time left" 17 muted (the time part at 60%), a 300×4 progress line;
 * then the provider tags, ↺ for catch-up, ♥ when a favourite, and the playlist mark. Focused = FX.
 * [trailing] replaces that end group (the player's History sheet shows when each was watched).
 */
@Composable
internal fun LiveStageRow(
    channel: ChannelEntity,
    name: ProviderName,
    now: XtEpgEntry?,
    isFavorite: Boolean,
    showNumber: Boolean,
    mark: PlaylistMark?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    /** This channel is the one in the preview: a small blue "playing" mark at the row's end (TV-box look). */
    playing: Boolean = false,
    /** Watched before on this profile: the history mark in the row's bottom-right corner, under the archive tag. */
    watched: Boolean = false,
    /** The list squeezed beside the programme: only the channel's logo, large, and its archive tag. */
    logosOnly: Boolean = false,
    /** In the squeezed list: this is the channel whose programme stands beside, so it stays marked. */
    lit: Boolean = false,
    /** The row's own height, when the list shows a set number of channels; null keeps the usual row. */
    rowHeight: androidx.compose.ui.unit.Dp? = null,
) {
    val tvBox = tv.own.owntv.features.shell.TvBoxNav
    // A shorter row shrinks its type and logo with it, and drops the programme line below 0.7.
    // A set height takes the type that fits it; the usual row grows with the type instead.
    val fit = channelRowScale(rowHeight)
    val scale = fit.content
    val fontScale = rowFontScale()
    val textScale = fit.text
    val showProgramme = fit.programme
    val type = channelRowType(
        tv.own.owntv.ui.theme.ChannelViewPrefs.programmeFirst,
        withProgramme = showProgramme && now != null,
    )
    val lite = tv.own.owntv.ui.theme.DevicePerf.lite
    val archiveTag = if (tvBox && channel.catchup && trailing == null) channel.catchupDays else null
    val corner = rowMark(rowHeight, playing, archiveTag)
    // Whether the row is lit, for the corner mark drawn over it (outside the row's own focus scope).
    var rowFocused by remember { mutableStateOf(false) }
    // An assistant may have drawn the inside of the row (the list's history sheet keeps its own end group).
    val drawn = tv.own.owntv.features.sdui.rememberSduiScreen("channel_row")?.takeIf { trailing == null && !logosOnly }
    val drawnData = drawn?.let { rowData(channel, name, now, isFavorite, playing, watched) }
    Box(modifier.fillMaxWidth()) {
        StageRow(
            onClick = onClick,
            onLongClick = onLongClick,
            height = rowHeight
                ?: drawn?.optJSONObject("style")?.optInt("height", 0)?.takeIf { it > 0 }?.mpx
                ?: tv.own.owntv.ui.stage.fittedRow(channelRowHeight()),
            modifier = Modifier.fillMaxWidth().onFocusChanged { rowFocused = it.hasFocus; if (it.hasFocus) onFocus() }
                // TV-box look: a hairline under each channel.
                .tableRule(tv.own.owntv.features.shell.TvBoxNav),
        ) { focused ->
            if (drawn != null && drawnData != null) {
                tv.own.owntv.features.sdui.SduiView(drawn, drawnData, focused, Modifier.weight(1f).fillMaxHeight())
                return@StageRow
            }
            if (logosOnly) {
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(if (lit && !focused) litFill() else Color.Transparent, RoundedCornerShape(4.mpx))
                        .then(if (lit && !focused) Modifier.border(2.mpx, tv.own.owntv.ui.theme.liveAccent, RoundedCornerShape(4.mpx)) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    LogoCell(channel.number, now?.let { progressOf(it) }) { LivePlate(channel.displayLogoUrl, LOGO_ONLY_W.mpx, LOGO_ONLY_H.mpx) }
                }
            }
            val parts = LocalRowParts.current
            if (showNumber && parts.number && !logosOnly) {
                Text(
                    channel.number?.toString().orEmpty(),
                    // TV-box look: from the left, so the numbers start on the search field's line.
                    style = stageText((ROW_NUMBER_TEXT * textScale).toInt(), 600).copy(
                        textAlign = if (tv.own.owntv.features.shell.TvBoxNav) TextAlign.Start else TextAlign.End,
                        fontFeatureSettings = Tabular,
                    ),
                    color = if (focused) stageTone(Color(0xFFE6F2EE), StageColors.FxLine) else StageColors.Dim,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width((ROW_NUMBER_WIDTH * fontScale).mpx),
                )
            }
            if (!logosOnly && parts.logo) {
                val logoScale = tv.own.owntv.features.shell.components.TvBoxPanels.logoScale * scale
                LivePlate(channel.displayLogoUrl, tv.own.owntv.features.shell.components.ROW_LOGO_W.mpx * logoScale, tv.own.owntv.features.shell.components.ROW_LOGO_H.mpx * logoScale)
            }
            if (!logosOnly) Column(Modifier.weight(1f)) {
                // The archive tag sits in the row's top corner: the name stops short of it.
                val markRoom = if (playing || watched) corner.nameRoom else 0
                val nameRoom = archiveTag?.let { archiveTagRoom(it, ROW_NAME_END - markRoom) } ?: 0.mpx
                Box(Modifier.padding(end = nameRoom)) {
                    val from = mark?.takeIf { tvBox && trailing == null }
                    if (from == null) rowName(type, textScale, name.name, focused)
                    else Row(
                        horizontalArrangement = Arrangement.spacedBy(12.mpx),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f, fill = false)) { rowName(type, textScale, name.name, focused) }
                        // TV-box look: the playlist after the name, in plain grey.
                        rowPlaylistName(from.name, textScale, if (focused) StageColors.FxLine else StageColors.Dim)
                    }
                }
                val title = now?.title
                if (title != null && showProgramme) {
                    val left = now?.let { timeLeftText(minutesLeft(it)) }
                    Spacer(Modifier.height(2.mpx))
                    Text(
                        buildAnnotatedString {
                            append(title)
                            if (left != null) withStyle(SpanStyle(color = (if (focused) StageColors.FxLine else StageColors.Muted).copy(alpha = 0.6f))) { append(" · $left") }
                        },
                        style = stageText((type.programme * textScale).toInt(), type.programmeWeight),
                        color = if (focused) StageColors.FxLine else StageColors.Muted,
                        maxLines = 1, overflow = marqueeOverflow(focused), modifier = Modifier.focusMarquee(focused),
                    )
                }
                if (now != null && showProgramme) RowProgress(now, focused, tvBox, lite)
            }
            if (logosOnly) Unit
            else if (trailing != null) trailing()
            // The same room at every row's end, empty or not: the names and the progress bars all stop on one line.
            else Row(
                Modifier.widthIn(min = if (tvBox) ROW_END_MIN.mpx else 0.mpx),
                horizontalArrangement = Arrangement.spacedBy(8.mpx, Alignment.End), verticalAlignment = Alignment.CenterVertically,
            ) {
                name.tags.forEach { StageTag(it) }
                // TV-box look: the archive is the blue corner tag, and no coloured playlist marks.
                if (channel.catchup && !tvBox) OwnTVIcon(
                    OwnTVIcon.REWIND, StageColors.Dim, Modifier.size(textIcon(22.mpx)),
                )
                // The channel on air shows only its playing mark: a heart beside it says nothing new.
                if (isFavorite && !(playing && tvBox)) {
                    val ink = if (focused) StageColors.FxText else StageColors.Text
                    OwnTVIcon(OwnTVIcon.FAVORITE, ink, Modifier.size(textIcon(22.mpx)), filled = true)
                }
                // Room for the playlist's name in the corner below: the lines stop short of it.
                if (!tvBox && mark != null) Spacer(Modifier.width(PLAYLIST_NAME_WIDTH.mpx))
            }
        }
        if (drawn == null) archiveTag?.let { ArchiveCornerTag(it, Modifier.align(Alignment.TopEnd), small = logosOnly) }
        // The playlist in the bottom-right corner, at the same place on every row.
        if (!tvBox && !logosOnly && trailing == null && drawn == null) {
            mark?.let {
                StagePlaylistCorner(it)
            }
        }
        // The channel on air: its pause mark centred at the row's end, in the room every row leaves there.
        val cornerFree = tvBox && trailing == null && !logosOnly && drawn == null
        if (playing && cornerFree) {
            // On the lit row the blue sinks into the highlight: the row's own focused ink there.
            val markTint =
                if (rowFocused) stageTone(Color(0xFFE6F2EE), StageColors.FxLine) else tv.own.owntv.ui.theme.liveAccent
            tv.own.owntv.ui.components.PlayingMark(
                Modifier.align(Alignment.TopEnd).rowMarkPlace(corner, WATCHED_MARK_INSET, archiveTag),
                tint = markTint,
            )
        }
        if (watched && !playing && cornerFree) {
            OwnTVIcon(
                OwnTVIcon.HISTORY, StageColors.Dim,
                Modifier.align(Alignment.TopEnd).rowMarkPlace(corner, WATCHED_MARK_INSET, archiveTag),
            )
        }
    }
}

/** The density's font scale, never below the design's own: smaller type leaves the rows as they are. */
@Composable
private fun rowFontScale(): Float = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)

/** The usual channel row's height at the current font size. */
@Composable
internal fun channelRowHeight(): androidx.compose.ui.unit.Dp = ChannelRowFit.height(
    base = ROW_USUAL_HEIGHT,
    name = ROW_LARGE_TEXT,
    programme = ROW_SMALL_TEXT,
    fontScale = rowFontScale(),
).mpx

/** What a drawn channel row may show: the values the schema promises for `channel_row`. */
@Composable
private fun rowData(
    channel: ChannelEntity,
    name: ProviderName,
    now: XtEpgEntry?,
    isFavorite: Boolean,
    playing: Boolean,
    watched: Boolean,
): tv.own.owntv.features.sdui.SduiData {
    val archive = if (channel.catchup) archiveTagText(channel.catchupDays) else null
    val left = now?.let { timeLeftText(minutesLeft(it)) }.orEmpty()
    return tv.own.owntv.features.sdui.SduiData(
        values = mapOf(
            "channel.number" to channel.number?.toString().orEmpty(),
            "channel.name" to name.name,
            "channel.logo" to channel.displayLogoUrl.orEmpty(),
            "channel.nowTitle" to now?.title.orEmpty(),
            "channel.timeLeft" to left,
            "channel.progress" to (now?.let { progressOf(it) } ?: 0f),
            "channel.favorite" to isFavorite,
            "channel.playing" to playing,
            "channel.catchup" to channel.catchup,
            "channel.archive" to archive.orEmpty(),
            "channel.watched" to watched,
            "channel.tags" to name.tags.joinToString(" "),
        ),
    )
}

/** A category's end: the dwell countdown while it runs, else the playlist the category comes from. */
private fun categoryTrailing(
    counting: Boolean,
    countdown: Int,
    mark: PlaylistMark?,
): (@Composable androidx.compose.foundation.layout.RowScope.(focused: Boolean) -> Unit)? = when {
    counting -> { _ ->
        tv.own.owntv.ui.components.CountdownRing(countdown, tv.own.owntv.ui.components.DwellTiming.CategoryTotalMs)
    }
    mark != null -> { _ -> StagePlaylistName(mark, width = CATEGORY_PLAYLIST_NAME_WIDTH.mpx) }
    else -> null
}

/**
 * The channel's archive as a small blue tag in the row's top-right corner: its top and right edges sit
 * on the row's own edges, only the bottom-left corner is rounded. White text.
 */
@Suppress("FunctionNaming")
@Composable
internal fun ArchiveCornerTag(days: Int, modifier: Modifier = Modifier, small: Boolean = false) {
    val prefs = tv.own.owntv.ui.theme.ArchiveTagPrefs
    val look = prefs.look
    if (look == prefs.OFF) return
    // "Archive 7": the word "days" is left to a screen reader.
    val spoken = archiveTagText(days)
    val label = archiveTagLabel(days)
    val plate = when (prefs.color) {
        prefs.GREY -> ARCHIVE_TAG_GREY
        prefs.PLAIN -> Color.Transparent
        else -> tv.own.owntv.ui.theme.liveAccent
    }
    val ink = if (prefs.color == prefs.PLAIN) StageColors.Muted else remember(plate) { plate.plateInk() }
    val size = if (small) ARCHIVE_TAG_SMALL_TEXT else ARCHIVE_TAG_TEXT_SIZE
    Row(
        modifier
            .background(plate, RoundedCornerShape(topEnd = ARCHIVE_TAG_EDGE_RADIUS.mpx, bottomStart = ARCHIVE_TAG_RADIUS.mpx))
            // Beside the programme, where the logos are the row, the tag is a small note on the corner.
            .padding(horizontal = (if (small) 7 else 10).mpx, vertical = (if (small) 1 else 3).mpx)
            .clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy((if (small) 4 else 6).mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (look != prefs.WORD) OwnTVIcon(
            OwnTVIcon.HISTORY, tint = ink,
            modifier = Modifier.size(textIcon((size + ARCHIVE_TAG_CLOCK_EXTRA).mpx)),
        )
        if (label != null) Text(label, style = stageText(size, 600), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The small tag of [ArchiveCornerTag] as rows without a node for each part draw it. */
internal class ArchiveTagLook(
    val plate: Color,
    val ink: Color,
    val text: androidx.compose.ui.text.TextStyle,
    /** The clock's side; null where the tag is the word alone. */
    val clock: androidx.compose.ui.unit.Dp?,
    private val word: String?,
    private val fontScale: Float,
) {
    /** "Archive 7", or only the days beside the clock. */
    fun label(days: Int): String? {
        val shown = days.takeIf { it > 0 }?.toString()
        return listOfNotNull(word, shown).joinToString(" ").takeIf { it.isNotEmpty() }
    }

    /** What a name keeps free for it, see [archiveTagRoom]. */
    fun room(days: Int, taken: Int): androidx.compose.ui.unit.Dp =
        ChannelRowFit.archiveRoom(label(days).orEmpty(), clock != null, taken, fontScale).mpx

    companion object {
        val Side = 7.mpx
        val Foot = 1.mpx
        val Gap = 4.mpx
        val Corner = ARCHIVE_TAG_RADIUS.mpx
    }
}

/** For a narrow column, where the clock and the days are enough; null when the tag is switched off. */
@Composable
internal fun rememberArchiveTag(): ArchiveTagLook? {
    val prefs = tv.own.owntv.ui.theme.ArchiveTagPrefs
    if (prefs.look == prefs.OFF) return null
    val plate = when (prefs.color) {
        prefs.GREY -> ARCHIVE_TAG_GREY
        prefs.PLAIN -> Color.Transparent
        else -> tv.own.owntv.ui.theme.liveAccent
    }
    val ink = if (prefs.color == prefs.PLAIN) StageColors.Muted else remember(plate) { plate.plateInk() }
    val text = stageText(ARCHIVE_TAG_SMALL_TEXT, 600)
    val isWord = prefs.look == prefs.WORD
    val word = stringResource(R.string.content_catchup).takeIf { isWord }
    val scale = rowFontScale()
    val clock = textIcon((ARCHIVE_TAG_SMALL_TEXT + ARCHIVE_TAG_CLOCK_EXTRA).mpx).takeUnless { isWord }
    return remember(plate, ink, text, clock, word, scale) { ArchiveTagLook(plate, ink, text, clock, word, scale) }
}

/** What the archive mark says: "Archive 7", or only the days beside the clock. */
@Composable
private fun archiveTagLabel(days: Int): String? {
    val prefs = tv.own.owntv.ui.theme.ArchiveTagPrefs
    val word = stringResource(R.string.content_catchup)
    val full = if (days > 0) "$word $days" else word
    // Where the word would take the channel's name away, the clock says it alone.
    val tight = ChannelRowFit.tagTooLong(full, rowFontScale())
    return if (prefs.look == prefs.CLOCK || (tight && prefs.look != prefs.WORD)) {
        days.takeIf { it > 0 }?.toString()
    } else {
        full
    }
}

/**
 * The room a name keeps free for its row's archive mark; none when the mark is switched off. [taken] is what already
 * lies between the name's end and the row's edge, in design pixels.
 */
@Composable
internal fun archiveTagRoom(days: Int, taken: Int): androidx.compose.ui.unit.Dp {
    val prefs = tv.own.owntv.ui.theme.ArchiveTagPrefs
    if (prefs.look == prefs.OFF) return 0.mpx
    val clock = prefs.look != prefs.WORD
    return ChannelRowFit.archiveRoom(archiveTagLabel(days).orEmpty(), clock, taken, rowFontScale()).mpx
}

/** A category's playlist name, in the narrower category list. */
private const val CATEGORY_PLAYLIST_NAME_WIDTH = 84

/** From a name's end to the row's edge: the row's end group, the gap before it and the row's own padding. */
private const val ROW_NAME_END = ROW_END_MIN + 18 + 20
private const val STAGE_POSTER = 130
private const val ARCHIVE_TAG_CLOCK_EXTRA = 6
private val ARCHIVE_TAG_GREY = Color(0xFF5C6266)
internal const val LOGO_ONLY_W = 112
internal const val LOGO_ONLY_H = 52
private const val LOGO_ONLY_NUMBER = 21
private const val WATCHED_MARK_INSET = 12
private const val ARCHIVE_TAG_RADIUS = 4
private const val ARCHIVE_TAG_EDGE_RADIUS = 4
private const val ARCHIVE_TAG_TEXT_SIZE = 14
private const val ARCHIVE_TAG_SMALL_TEXT = 12

/**
 * `.plate`: the logo, radius 12 (the guide's 10). Transparent logos keep their transparency; only one
 * that would be unreadable on the dark UI gets a plate ([ChannelLogoTile]). A white plate under every
 * logo made white-ink logos (Sky) vanish.
 */
@Composable
internal fun LivePlate(
    logoUrl: String?,
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    radius: androidx.compose.ui.unit.Dp = StageRadii.Plate,
) {
    Box(Modifier.size(width, height).clip(RoundedCornerShape(radius))) {
        ChannelLogoTile(logoUrl = logoUrl, modifier = Modifier.fillMaxSize(), fill = StageColors.ControlFill) {
            OwnTVIcon(
                OwnTVIcon.LIVE_TV, tint = StageColors.Dim,
                modifier = Modifier.align(Alignment.Center).size(height * PLACEHOLDER_ICON_SHARE),
            )
        }
    }
}

/** How much of the plate's height the TV mark fills when a channel has no logo. */
private const val PLACEHOLDER_ICON_SHARE = 0.78f

/** "3 дня" when the playlist says how deep the archive goes, otherwise "Архив". */
@Composable
internal fun archiveTagText(days: Int): String =
    if (days > 0) {
        pluralStringResource(R.plurals.settings_epg_guide_days_value, days, days)
    } else {
        stringResource(R.string.content_catchup)
    }

/**
 * One minute clock for every row's progress and time left: rows read it, so they move on with the time
 * instead of freezing until something else redraws them. The screens tick it on the minute.
 */
internal object LiveClock {
    val now = androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis())
}

internal fun minutesLeft(p: XtEpgEntry, at: Long = LiveClock.now.longValue): Long =
    ((p.stopMs - at).coerceAtLeast(0) + 59_999) / 60_000

internal fun progressOf(p: XtEpgEntry): Float {
    val span = (p.stopMs - p.startMs).coerceAtLeast(1)
    return ((LiveClock.now.longValue - p.startMs).toFloat() / span).coerceIn(0f, 1f)
}

/** "18:45 – 20:30 · Horror · 2026 · FSK 16": the time range, then only the details the feed carries. */
@Composable
private fun detailsLine(now: XtEpgEntry, details: EpgDetails?): String {
    val formatTime = rememberSystemTimeFormatter()
    val length = details?.lengthMin?.let { stringResource(R.string.player_duration_minutes, it) }
    return (
        listOf(stringResource(R.string.content_live_time_range_plain, formatTime(now.startMs), formatTime(now.stopMs))) +
            details?.categoryList.orEmpty() +
            listOfNotNull(details?.year?.toString(), details?.rating, length)
        ).joinToString(" · ")
}

/**
 * The stage (`cLiveStage`): the preview video (16:9, radius 28) with the LIVE badge, the stream facts
 * and the channel in the lower corner; below it the programme title 42/800, the details line, the
 * progress and time left, the synopsis, and what is on next (accent time) and later. ▶ from the list
 * enters next / later ([scheduleFocus]); OK on one opens it through [onOpenProgramme].
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun LiveStagePane(
    channel: ChannelEntity?,
    channelName: String?,
    nowNext: EpgNowNext?,
    previewEngine: tv.own.owntv.player.LivePreviewEngine,
    /** Non-null: the pane's channel plays on this mpv player (ExoPlayer could not open it). */
    mpvPlayer: tv.own.owntv.player.OwnTVPlayer? = null,
    showVideo: Boolean,
    singleSessionBlocked: Boolean,
    scheduleFocus: FocusRequester,
    onOpenProgramme: (XtEpgEntry) -> Unit,
    onBackToList: () -> Unit,
    modifier: Modifier = Modifier,
    /** The programme column stands beside: no second schedule and no hint here. */
    besideGuide: Boolean = false,
    /** ▶ from the programme lands here: ▼ ▲ read the whole text, ◀ goes back. Null: the pane takes no focus. */
    infoFocus: FocusRequester? = null,
    onInfoLeft: () -> Unit = {},
    /** OK on the focused pane: the programme's poster over the whole screen. */
    onInfoOk: () -> Unit = {},
    /** 0..1: the settings sheet is over the pane, the picture steps out to the left of it and keeps playing. */
    aside: Float = 0f,
    /** How small the picture is beside the sheet (two columns: smaller, as the three-column one). */
    asideScale: Float = 1f,
) {
    // The archive plays in the pane: the recorded moment on screen; null for the live picture.
    val recordedAt = LocalWatchedArchive.current?.takeIf { it.channelId == channel?.id }?.atMs
    val previewState by previewEngine.state.collectAsStateWithLifecycle()
    val streamChips by previewEngine.streamChips.collectAsStateWithLifecycle()
    val playing = showVideo && previewState != tv.own.owntv.player.LivePreviewEngine.State.ERROR &&
        previewState != tv.own.owntv.player.LivePreviewEngine.State.IDLE
    val loading = showVideo && previewState == tv.own.owntv.player.LivePreviewEngine.State.LOADING
    // Skeleton until the focused channel has really started: a new channel hides the surface (so the old
    // channel's last frame never mixes with the new one) and shows a soft shimmer, which fades once this
    // channel has loaded and played for a moment.
    var sawLoadingFor by remember { mutableStateOf<Long?>(null) }
    var readyFor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(previewState, channel?.id) {
        val id = channel?.id ?: return@LaunchedEffect
        when (previewState) {
            tv.own.owntv.player.LivePreviewEngine.State.LOADING -> { sawLoadingFor = id; readyFor = null }
            tv.own.owntv.player.LivePreviewEngine.State.PLAYING -> {
                // Long enough for the stream to settle into its real picture size: a fast zap otherwise
                // showed the first frames small in a corner before they filled the pane.
                // A new channel's load starts within a moment of the switch and cancels this wait (the
                // effect restarts on LOADING), so only a stream that really goes on playing gets here.
                kotlinx.coroutines.delay(if (sawLoadingFor == id) PICTURE_SETTLE_MS else NO_LOAD_WAIT_MS)
                // Already playing with no load seen here (back from full screen, where the same stream
                // went on playing): the picture is ready now — waiting for a LOADING that never comes
                // left the skeleton spinning over a channel that could already be heard.
                readyFor = id
            }
            else -> Unit
        }
    }
    // Back from full screen on the same stream: its picture goes on in the pane, with nothing to wait for.
    val shown by previewEngine.pictureShown.collectAsStateWithLifecycle()
    val streamMeta by previewEngine.currentMeta.collectAsStateWithLifecycle()
    // Told by the channel as well as by its address: HLS, a portal's link and the archive play from another one, and a
    // picture that was going on went behind the skeleton for a moment there.
    val live = tv.own.owntv.core.model.MediaType.LIVE.name
    val key = channel?.let { tv.own.owntv.core.player.enginePinKey(it.sourceId, live, it.remoteId) }
    val sameStream = previewEngine.currentUrl == channel?.streamUrl ||
        (key != null && streamMeta.contentKey == key)
    val goesOn = shown && sawLoadingFor != channel?.id && sameStream &&
        previewState == tv.own.owntv.player.LivePreviewEngine.State.PLAYING
    val skeleton = showVideo && channel != null && readyFor != channel.id && mpvPlayer == null && !goesOn &&
        previewState != tv.own.owntv.player.LivePreviewEngine.State.ERROR
    val surfaceAlpha by androidx.compose.animation.core.animateFloatAsState(if (skeleton) 0f else 1f, androidx.compose.animation.core.tween(if (skeleton) 0 else tv.own.owntv.ui.theme.MotionPrefs.dur(260)), label = "previewSurface")
    val videoR = 4.mpx
    // TV-box look: the whole pane is one block that scrolls as the guide below is read, the picture and the
    // title going up out of the way, as the channel panel in the player does; back on the list it returns.
    val tvBox = tv.own.owntv.features.shell.TvBoxNav
    val paneScroll = androidx.compose.foundation.rememberScrollState()
    val paneScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(channel?.id) { paneScroll.scrollTo(0) }
    val side = androidx.compose.ui.platform.LocalLayoutDirection.current.sign()
    // The last place the preview was is kept when this screen goes: full screen shrinks back into it.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides edgeScrollSpec,
    ) {
    Column(
        modifier.then(
            Modifier
        ).then(
            if (tvBox) {
                Modifier.padding(bottom = PANE_FOOT.mpx)
                    .paneTopLine(StageColors.Ink.copy(alpha = 0.16f)) { paneScroll.value > 0 }
                    .listScroll(paneScroll)
            } else {
                Modifier
            },
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(
                    if (tv.own.owntv.features.shell.TvBoxNav) {
                        Modifier.onGloballyPositioned { tv.own.owntv.features.shell.components.TvBoxPanels.previewRect = it.boundsInRoot() }
                    } else Modifier,
                )
                .then(
                    if (aside > 0f) {
                        Modifier.graphicsLayer {
                            translationX = -PANE_ASIDE_X.mpx.toPx() * aside * side
                            val k = 1f - (1f - asideScale) * aside
                            scaleX = k
                            scaleY = k
                            transformOrigin =
                                androidx.compose.ui.graphics.TransformOrigin(if (side > 0f) 1f else 0f, 0f)
                        }
                    } else Modifier,
                )
                .clip(RoundedCornerShape(videoR))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            // No channel to show (an empty profile): a quiet note instead of a black box.
            if (channel == null && tv.own.owntv.features.shell.TvBoxNav) {
                Box(Modifier.fillMaxSize().background(if (tv.own.owntv.ui.theme.LocalStagePalette.current.isLight) Color(0xFFEDEEF0) else tv.own.owntv.ui.theme.DarkGround.fill(Color(0xFF1E2125))), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                        tv.own.owntv.ui.components.OwnTVIcon(tv.own.owntv.ui.components.OwnTVIcon.PLAY_CIRCLE, StageColors.Dim, Modifier.size(44.mpx))
                        Text(stringResource(R.string.content_preview_pick_channel), style = stageText(19, 600), color = StageColors.Muted)
                    }
                }
            }
            if (channel != null) {
                pictureLogoTile(
                    logoUrl = channel.displayLogoUrl,
                    modifier = Modifier.size(288.mpx),
                ) { OwnTVIcon(OwnTVIcon.LIVE_TV, tint = StageColors.Dim, modifier = Modifier.size(84.mpx)) }
            }
            if (mpvPlayer != null && showVideo) tv.own.owntv.player.MpvVideoSurface(player = mpvPlayer, modifier = Modifier.fillMaxSize(), autoFrameRate = false)
            // A window on the shell's own video surface, the one full screen shows: the channel goes on from one to
            // the other on the same decoder, and the TV's own hardware draws it here too.
            else if (playing) {
                tv.own.owntv.player.ExoPreviewSurface(
                    engine = previewEngine, modifier = Modifier.fillMaxSize(), fade = { surfaceAlpha },
                )
            }
            if (skeleton) {
                PreviewSkeleton(Modifier.fillMaxSize())
                // TV-box look: the same spinner as the player while the channel opens.
                if (tv.own.owntv.features.shell.TvBoxNav) {
                    ChannelSpinner(channel.id, sizeDp = 36, color = Color.White.copy(alpha = 0.85f))
                }
            } else if (loading) ChannelSpinner(channel?.id, sizeDp = 28, color = stageAccent.accent)
            Box(Modifier.fillMaxSize().drawBehind { drawInnerRing(Color.White.copy(alpha = 0.08f), 1.mpx.toPx(), videoR.toPx()) })
            if (channel != null) {
                if (tv.own.owntv.features.shell.TvBoxNav) {
                    // As Apple TV writes it: one quiet line of grey text on a soft glass capsule —
                    // "Live · 480p · 25 fps · Stereo" — instead of a red badge and boxed chips.
                    val source = if (recordedAt == null) R.string.player_live else R.string.content_catchup
                    val facts = listOf(stringResource(source)) +
                        (if (playing) streamChips.filterNot { it.contains(':') || it.endsWith("Mbps") } else emptyList())
                    // As the player writes them: each fact in a thin white outline, no capsule behind.
                    Row(
                        Modifier.align(Alignment.TopStart).padding(start = 20.mpx, top = 18.mpx),
                        horizontalArrangement = Arrangement.spacedBy(8.mpx),
                    ) {
                        facts.take(4).forEachIndexed { index, fact ->
                            // "On air" is a mark, not a word.
                            if (index == 0 && recordedAt == null) OnAirChip(fact) else Text(
                                fact.uppercase(), style = stageText(14, 700), color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .background(VideoPlate, RoundedCornerShape(4.mpx))
                                    .border(1.mpx, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.mpx))
                                    .padding(horizontal = 8.mpx, vertical = 3.mpx),
                            )
                        }
                    }
                } else Box(Modifier.align(Alignment.TopStart).padding(start = 24.mpx, top = 22.mpx)) { StageLiveBadge(stringResource(R.string.player_live), mark = true) }
                if (!tv.own.owntv.features.shell.TvBoxNav && playing && streamChips.isNotEmpty()) {
                    Row(Modifier.align(Alignment.TopEnd).padding(end = 22.mpx, top = 22.mpx), horizontalArrangement = Arrangement.spacedBy(6.mpx)) {
                        // Three facts — quality, frame rate, sound: the
                        // engine's aspect ratio ("16:9") and declared bitrate ("4.2 Mbps") are left out.
                        streamChips.filterNot { it.contains(':') || it.endsWith("Mbps") }.forEach { StageSpecChip(it) }
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 12.mpx, end = 12.mpx, bottom = 14.mpx).wordPlate(),
                    horizontalArrangement = Arrangement.spacedBy(14.mpx),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LivePlate(channel.displayLogoUrl, 64.mpx, 46.mpx)
                    Column {
                        channel.number?.let {
                            Text(
                                it.toString(), style = stageText(15, 600), color = Color.White, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(channelName.orEmpty(), style = stageText(22, 700), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (singleSessionBlocked && !playing) {
                Text(
                    stringResource(R.string.content_preview_single_stream),
                    style = stageText(15, 700), color = Color.White,
                    modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.mpx)).padding(horizontal = 12.mpx, vertical = 6.mpx),
                )
            }
        }
        val now = nowNext?.now
        // Text skeleton while a new channel's programme is being looked up (a second at most).
        var textWait by remember { mutableStateOf(true) }
        LaunchedEffect(channel?.id) { textWait = true; kotlinx.coroutines.delay(1500); textWait = false }
        // Beside the sheet only the picture is seen: the text under it would sit half under the sheet.
        Column(Modifier.fillMaxWidth().padding(start = 4.mpx, end = 4.mpx, top = 34.mpx).graphicsLayer { alpha = 1f - aside }) {
            if (now == null && channel != null && tv.own.owntv.features.shell.TvBoxNav) {
                if (textWait) TextSkeleton()
                else NoGuideCard()
            }
            if (now != null) {
                val other = LocalStoryChannel.current
                other?.let {
                    // The picture stays on its own channel: the text says whose programme this is.
                    storyChannelLine(it, StageColors.Muted)
                }
                PartText(
                    now.title, style = stageText(42, 800, (-0.5).mpxSp), color = StageColors.Text, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                PartText(
                    detailsLine(now, nowNext.nowDetails),
                    style = stageText(19, 400), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.mpx, bottom = 16.mpx),
                )
                // No bar here: the channel's own row has one.
                stageTimeLeft(now, recordedAt.takeIf { other == null })
                // The archive by day lives behind ▶; a channel that has one says so, or nobody finds it.
                val offersArchive = channel?.catchup == true && other == null
                if (tvBox && offersArchive && !besideGuide) {
                    PartText(
                        stringResource(R.string.content_hint_archive_days),
                        style = stageText(17, 600), color = stageAccent.accent,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.mpx),
                    )
                }
                // The same poster card as the player's: the poster, the story round it, the credits under it.
                val stageArt = tv.own.owntv.ui.components.rememberProgrammeArt(now.title)
                val story = now.description?.takeIf { it.isNotBlank() } ?: stageArt?.overview
                if (stageArt?.posterUrl != null) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        tv.own.owntv.features.shell.components.LocalCardFocus provides infoFocus?.let {
                            tv.own.owntv.features.shell.components.CardFocus(it, onPoster = onInfoOk, onBack = onInfoLeft)
                        },
                    ) {
                    tv.own.owntv.features.shell.components.aroundPoster(
                        posterW = STAGE_POSTER, title = null, fullAbout = story.orEmpty(),
                        ink = StageColors.Text, soft = stageTone(Color(0xFFCCD6D2), StageColors.Body),
                        modifier = Modifier.padding(top = 18.mpx),
                    ) { tv.own.owntv.ui.components.programmePoster(stageArt.posterUrl, STAGE_POSTER.mpx) }
                    }
                } else {
                    story?.let {
                        PartText(
                            it, style = stageText(19, 400).copy(lineHeight = (19 * 1.55f).mpxSp, textAlign = TextAlign.Justify, hyphens = androidx.compose.ui.text.style.Hyphens.Auto, lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph), color = stageTone(Color(0xFFCCD6D2), StageColors.Body),
                            maxLines = Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                            // No poster: the text itself takes the cursor that ▶ brings over.
                            modifier = Modifier.padding(top = 18.mpx).cardStop(
                                infoFocus?.let { tv.own.owntv.features.shell.components.CardFocus(it, onPoster = {}, onBack = onInfoLeft) },
                                first = true,
                            ),
                        )
                    }
                }
            }
            val next = nowNext?.next
            val later = nowNext?.upcoming?.firstOrNull()
            // TV-box look: the rest of the evening too, one under the other; the pane scrolls to reach them.
            val more = if (tvBox) nowNext?.upcoming.orEmpty().drop(1).take(TV_BOX_MORE_ROWS) else emptyList()
            if (next != null && !besideGuide) {
                // Next and later one under the other, as a schedule reads.
                Column(
                    Modifier
                        .padding(top = 18.mpx)
                        .offset(x = (-12).mpx)
                        .fillMaxWidth()
                        .then(
                            if (tvBox) {
                                // Back on the channel list the pane slides back to its top.
                                Modifier.onFocusChanged {
                                    if (!it.hasFocus && paneScroll.value > 0) {
                                        paneScope.launch { paneScroll.animateScrollTo(0) }
                                    }
                                }
                            } else {
                                Modifier.heightIn(max = 240.mpx)
                                    .listScroll(androidx.compose.foundation.rememberScrollState())
                            },
                        )
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(2.mpx),
                ) {
                    // ◀ from next goes back to the channel it belongs to, not to whatever lies to the left.
                    LiveScheduleItem(
                        next, accentTime = true, onClick = { onOpenProgramme(next) },
                        modifier = Modifier.focusRequester(scheduleFocus).onPreviewKeyEvent { e ->
                            if (e.towardsMenu) { onBackToList(); true } else false
                        },
                    )
                    // ▼ on the last line stays there: it went on out of the pane, which then slid back down.
                    val stopDown = Modifier.onPreviewKeyEvent { e ->
                        e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown
                    }
                    if (later != null) {
                        LiveScheduleItem(
                            later, accentTime = false, onClick = { onOpenProgramme(later) },
                            modifier = if (tvBox && more.isEmpty()) stopDown else Modifier,
                        )
                    }
                    more.forEachIndexed { i, p ->
                        LiveScheduleItem(
                            p, accentTime = false, onClick = { onOpenProgramme(p) },
                            modifier = if (tvBox && i == more.lastIndex) stopDown else Modifier,
                        )
                    }
                }
            }
        }
    }
    }
}

/**
 * One "20:30  Kingdom of the Planet of the Apes" entry under the stage, 18 px. Next has the accent
 * time and full-colour title, later is muted. Focused = FILLED.
 */
@Composable
private fun LiveScheduleItem(p: XtEpgEntry, accentTime: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val formatTime = rememberSystemTimeFormatter()
    val a = stageAccent
    // TV-box look: the whole line is the row, so its focus runs the full width of the pane.
    StageSurface(onClick = onClick, radius = 4.mpx, modifier = if (tv.own.owntv.features.shell.TvBoxNav) modifier.fillMaxWidth() else modifier) { focused ->
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontFeatureSettings = Tabular, color = if (focused) tv.own.owntv.ui.theme.stageAccent.onAccent else if (accentTime) a.accent else StageColors.Muted)) {
                    append(formatTime(p.startMs))
                }
                append("  ")
                append(p.title)
            },
            style = stageText(if (tv.own.owntv.features.shell.TvBoxNav) 20 else 18, 400), color = if (focused) tv.own.owntv.ui.theme.stageAccent.onAccent else if (accentTime) StageColors.Text else StageColors.Muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.mpx, vertical = 6.mpx),
        )
    }
}

/** A hairline along the pane's top edge while it is scrolled: what goes up is cut there. */
private fun Modifier.paneTopLine(color: Color, isScrolled: () -> Boolean): Modifier = drawWithContent {
    drawContent()
    if (isScrolled()) drawRect(color, size = androidx.compose.ui.geometry.Size(size.width, 1.mpx.toPx()))
}

private const val TV_BOX_MORE_ROWS = 14

/** Scroll only as far as the focused item, plus one row of room, needs. */
internal val edgeScrollSpec = tv.own.owntv.ui.stage.EdgeScroll()

/** A category as the Stage sheet / column shows it: the rail item, its parsed name and its count. */
internal data class LiveCategoryEntry(
    val item: LiveRailItem,
    val label: String,
    val name: ProviderName?,
    val icon: OwnTVIcon?,
    val count: Int?,
    val mark: PlaylistMark?,
)

/**
 * Live TV's category list as the sheet and column draw it — the fixed entries with their icons, the
 * provider groups parsed into name and tags — and the "GROUPS · DE" heading above the groups. The TV
 * Guide's category sheet is this same list.
 */
@Composable
internal fun liveCategoryEntries(railItems: List<LiveRailItem>, railCounts: Map<tv.own.owntv.core.live.LiveKey, Int>): Pair<List<LiveCategoryEntry>, String> {
    val recentLabel = stringResource(R.string.content_category_recently_watched)
    val labels = railItems.map { item ->
        if (item.key == tv.own.owntv.core.live.LiveKey.History) recentLabel else item.displayLabel()
    }
    val headings = stringResource(R.string.content_live_groups_country, GROUPS_COUNTRY_SLOT) to
        stringResource(R.string.content_live_groups)
    val locale = androidx.compose.ui.text.intl.Locale.current.platformLocale
    // Worked out again only when the categories, their counts or the language change, not on every draw of the screen.
    return androidx.compose.runtime.remember(railItems, railCounts, labels, headings, locale) {
        buildCategoryEntries(railItems, railCounts, labels, headings, locale)
    }
}

private fun buildCategoryEntries(
    railItems: List<LiveRailItem>,
    railCounts: Map<tv.own.owntv.core.live.LiveKey, Int>,
    labels: List<String>,
    headings: Pair<String, String>,
    locale: java.util.Locale,
): Pair<List<LiveCategoryEntry>, String> {
    val entries = railItems.mapIndexed { i, item ->
        val label = labels[i]
        val parsed = if (item.key is tv.own.owntv.core.live.LiveKey.Folder || item.key is tv.own.owntv.core.live.LiveKey.Custom) ProviderTags.parse(label) else null
        LiveCategoryEntry(
            item = item,
            label = parsed?.name ?: label,
            name = parsed,
            icon = when (item.key) {
                tv.own.owntv.core.live.LiveKey.Favorites -> OwnTVIcon.FAVORITE
                tv.own.owntv.core.live.LiveKey.History -> OwnTVIcon.HISTORY
                tv.own.owntv.core.live.LiveKey.Catchup -> OwnTVIcon.REWIND
                tv.own.owntv.core.live.LiveKey.All -> OwnTVIcon.LIVE_TV
                else -> null
            },
            count = railCounts[item.key],
            mark = null,
        )
    }
    val groupCountry = ProviderTags.sharedCountry(entries.mapNotNull { it.name })
    // A group keeps its "UK|" unless the heading below says it for every group.
    val labelled = entries.map { e -> e.name?.let { e.copy(label = ProviderTags.groupLabel(it, groupCountry)) } ?: e }
    val heading = (if (groupCountry != null) headings.first.replace(GROUPS_COUNTRY_SLOT, groupCountry) else headings.second)
        .uppercase(locale)
    return labelled to heading
}

/** Stands in for the country in the "GROUPS · %s" heading until the country is known. */
private val GROUPS_COUNTRY_SLOT = Char(0).toString()

/** How long the cursor rests on a group before the list beside it follows. */
private const val FOLLOW_REST_MS = 450L

/**
 * The categories: the glass sheet (450 wide, radius 32, "Categories · Live TV") or the flat
 * column (the Movies column). Search, the fixed entries with icons and counts, then
 * "GROUPS · DE" and the provider groups with their tags, counts and playlist marks. The selected
 * category is accent text plus the dot (sheet) or the 4 px bar (column).
 *
 * Focus rules: entering lands on the open category, never a row only browsed;
 * vertical exits are trapped, but ▲ at the very top goes to [onNavigateUp];
 * Right hands focus to the channel list ([onNavigateRight]).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun LiveCategories(
    entries: List<LiveCategoryEntry>,
    selectedIndex: Int,
    groupsHeading: String,
    sheet: Boolean,
    listState: LazyListState,
    onSelect: (Int) -> Unit,
    onLongSelect: (Int) -> Unit,
    onNavigateRight: () -> Unit,
    modifier: Modifier = Modifier,
    /** ▲ with nothing above in the list: the buttons over the channels beside it. Null keeps the cursor here. */
    onNavigateUp: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    focusRowIndex: Int? = null,
    onRowFocused: () -> Unit = {},
    /** Which row has focus as the user moves (Movies / Series: CH± steps from it without selecting). */
    onRowFocus: (Int) -> Unit = {},
    /** The sheet's heading and the line beside it; the TV Guide says "Guide category · Same list as Live TV". */
    sheetTitle: String = stringResource(R.string.content_category_browser_title),
    sheetHint: String = stringResource(R.string.common_nav_live_tv),
    /** The category search, held by the screen's view model so it survives the player (issue: a
     *  search for one of 100 categories was gone on return). Null = kept here, for this composition. */
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    /** The category search is being typed in (the player's sheet then leaves ◀ to the text cursor). */
    onSearchEditingChange: (Boolean) -> Unit = {},
    /** A menu of a group is open: nothing may open by itself meanwhile. */
    paused: Boolean = false,
    /** The list beside the categories follows the cursor: called when focus rests on a group, the sheet staying. */
    onFollow: ((Int) -> Unit)? = null,
    /** Whose playlists stand in the list as lines of their own: those with channels, films or series. */
    section: tv.own.owntv.core.model.MediaType = tv.own.owntv.core.model.MediaType.LIVE,
    /** Another playlist is open: all it has comes up, the open category may have nothing of it. */
    onPlaylist: () -> Unit = {},
    contentStart: androidx.compose.ui.unit.Dp = 0.mpx,
    /** The focus is on its way to the open category: see [isLitAhead]. */
    landing: Boolean = false,
) {
    var localQuery by remember { mutableStateOf("") }
    val query = searchQuery ?: localQuery
    val setQuery: (String) -> Unit = onSearchQueryChange ?: { localQuery = it }
    val heads = rememberPlaylistHeads(section, listState, searching = query.isNotBlank(), onOpen = onPlaylist)
    val headsFolded = heads.isFolded
    val visible = remember(entries, query, headsFolded) {
        val q = query.trim()
        when {
            headsFolded -> emptyList()
            q.isEmpty() -> entries.indices.toList()
            else -> entries.indices.filter { entries[it].label.contains(q, ignoreCase = true) }
        }
    }
    val rowFocusers = remember(visible.size) { List(visible.size) { FocusRequester() } }
    val searchFocus = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // TV-box look: a search field only where there are enough groups to need one.
    val searchShown = !tv.own.owntv.features.shell.TvBoxNav || entries.size > CATEGORY_SEARCH_MIN || query.isNotEmpty()
    val firstRow = heads.order.above.size + if (searchShown) 1 else 0
    // CH+/− in the categories changes the selection; the highlight follows it there.
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(selectedIndex) {
        val pos = visible.indexOf(selectedIndex)
        // With the list following the cursor the "selection" is the row already under it: leave it where it is.
        if (heads.focused) return@LaunchedEffect
        if (!hasFocus || pos < 0 || onFollow != null) return@LaunchedEffect
        runCatching { listState.scrollToItem(pos + firstRow) }
        withFrameNanos { }
        runCatching { rowFocusers[pos].requestFocus() }
    }
    LaunchedEffect(focusRowIndex, visible) {
        val target = focusRowIndex ?: return@LaunchedEffect
        visible.indexOf(target).takeIf { it >= 0 }?.let { pos ->
            // A row further than the screen (a CH± jump) is not composed yet: scroll to it first.
            if (!runCatching { rowFocusers[pos].requestFocus() }.getOrDefault(false)) {
                runCatching { listState.scrollToItem(pos + firstRow) }
                withFrameNanos { }
                runCatching { rowFocusers[pos].requestFocus() }
            }
        }
        onRowFocused()
    }
    // The search stays until it is cleared: Back inside the list clears it and returns to the field,
    // so a long filtered list is one press from the top. With no search, Back does what it always did.
    androidx.activity.compose.BackHandler(enabled = hasFocus && query.isNotEmpty()) {
        setQuery("")
        scope.launch {
            runCatching { listState.scrollToItem(0) }
            withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }
    // Where the fixed entries end and the provider groups begin (the "GROUPS · DE" heading).
    val firstGroup = entries.indexOfFirst { it.item.key is tv.own.owntv.core.live.LiveKey.Folder || it.item.key is tv.own.owntv.core.live.LiveKey.Custom }
    val rightKey = Modifier.onPreviewKeyEvent { e ->
        if (e.awayFromMenu) { onNavigateRight(); true } else false
    }
    val a = stageAccent
    // TV-box look: focus resting on a group counts down 3, 2, 1 beside it and then opens it, no OK needed.
    var dwellIndex by remember { mutableStateOf<Int?>(null) }
    var okHeld by remember { mutableStateOf(false) }
    val countdown = tv.own.owntv.ui.components.rememberDwellCountdown(
        focusKey = dwellIndex,
        armed = onFollow == null && sheet && tv.own.owntv.features.shell.TvBoxNav && dwellIndex != null && dwellIndex != selectedIndex,
        paused = paused || okHeld,
        quietMs = tv.own.owntv.ui.components.DwellTiming.CategoryQuietMs,
        stepMs = tv.own.owntv.ui.components.DwellTiming.StepMs,
        onFire = { dwellIndex?.let(onSelect) },
    )
    // A short rest before the list follows: every row passed on the way would otherwise load its channels.
    var followed by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(dwellIndex, paused, okHeld) {
        val index = dwellIndex ?: return@LaunchedEffect
        if (onFollow == null || paused || okHeld || index == followed) return@LaunchedEffect
        kotlinx.coroutines.delay(FOLLOW_REST_MS)
        followed = index
        onFollow(index)
    }
    // The TV-box strip: rows from edge to edge with the text 30 in, as in Settings; the search field keeps room.
    val edgeRows = sheet && tv.own.owntv.features.shell.TvBoxNav
    val litAhead = isLitAhead(landing, hasFocus)
    DisposableEffect(landing) {
        val pos = visible.indexOf(selectedIndex)
        if (landing && pos >= 0) listState.standsWith(entries[selectedIndex].item.key.toString(), pos + firstRow)
        onDispose { }
    }
    // Room for the 2 px outer focus ring, which the list would otherwise clip; none where rows span the strip.
    val listSide = if (edgeRows) 0.mpx else 4.mpx
    val searchSide = when {
        edgeRows -> EDGE_SEARCH_SIDE.mpx
        sheet -> 8.mpx
        else -> 0.mpx
    }
    androidx.compose.runtime.CompositionLocalProvider(tv.own.owntv.ui.stage.LocalWhiteFocus provides (sheet && tv.own.owntv.features.shell.TvBoxNav)) {
    Column(
        modifier
            .then(
                when {
                    // TV-box style: a full-height strip of the screen's own grey, not a floating card.
                    sheet && tv.own.owntv.features.shell.TvBoxNav -> Modifier.background(if (tv.own.owntv.ui.theme.LocalStagePalette.current.isLight) tv.own.owntv.features.shell.components.TvBoxPanelLight else tv.own.owntv.ui.theme.DarkGround.fill(androidx.compose.ui.graphics.Color(0xFF232629)))
                        // The page's own colour, set off from the screen by a hairline on its open side.
                        .panelEndLine(StageColors.Ink).keepsTaps()
                        // The menu slides out over the empty strip [contentStart] wide; nothing here moves for it.
                        .padding(start = contentStart, top = 30.mpx)
                    sheet -> Modifier.stageGlass(StageRadii.Sheet, overContent = true).padding(horizontal = 16.mpx, vertical = 26.mpx)
                    else -> Modifier
                },
            ),
    ) {
        if (sheet) {
            Row(
                Modifier.fillMaxWidth().padding(
                    start = if (edgeRows) tv.own.owntv.ui.stage.SHEET_TEXT_INSET.mpx else 14.mpx,
                    end = 14.mpx, bottom = 16.mpx,
                ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(sheetTitle, style = stageText(26, 800), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (!tv.own.owntv.features.shell.TvBoxNav) Text(sheetHint, style = stageText(17, 400), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.mpx))
            }
        }
        // Edge-only scrolling, as the channel list (no double step on ▼). The TV-box strip has no side padding:
        // its rows span it from edge to edge, as the settings rows do.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides edgeScrollSpec,
            tv.own.owntv.ui.stage.LocalEdgeToEdgeRows provides edgeRows,
        ) {
        ListColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { hasFocus = it.hasFocus }
                // One press at the top leads out; a key held through the list stops there.
                .onKeyEvent { e ->
                    val once = e.isUpPress && e.nativeKeyEvent.repeatCount == 0
                    if (onNavigateUp == null || !once) return@onKeyEvent false
                    val moved = focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
                    if (!moved && listState.firstVisibleItemIndex == 0) onNavigateUp()
                    true
                }
                .focusProperties {
                    onEnter = {
                        val pos = visible.indexOf(selectedIndex)
                        val target = rowFocusers.getOrNull(pos) ?: heads.openFocus ?: searchFocus
                        if (!runCatching { target.requestFocus() }.getOrDefault(false)) {
                            scope.launch {
                                // Folded, the open playlist's line is the last over the groups: with many of them, far
                                // under the first screen.
                                val head = if (heads.openFocus != null) firstRow - 1 else 0
                                val row = if (pos >= 0) pos + firstRow else head
                                runCatching { listState.scrollToItem(row) }
                                withFrameNanos { }
                                runCatching { target.requestFocus() }
                            }
                        }
                    }
                }
                .trapVerticalFocusExit()
                .focusGroup(),
            contentPadding = PaddingValues(listSide, 4.mpx, listSide, if (edgeRows) ListFoot else 8.mpx),
        ) {
            if (searchShown) item(key = "__search__") {
                StageSearchField(
                    query = query,
                    onQueryChange = setQuery,
                    placeholder = stringResource(R.string.content_search_categories).trimEnd('…'),
                    onEditingChange = onSearchEditingChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = searchSide, vertical = 0.mpx).padding(bottom = if (sheet) 14.mpx else 16.mpx)
                        .focusRequester(searchFocus)
                        .then(if (query.isEmpty()) rightKey else Modifier),
                    height = if (sheet) 54.mpx else 48.mpx,
                    radius = 4.mpx,
                    horizontalPadding = if (sheet) 16.mpx else 18.mpx,
                )
            }
            heads.rows(this, above = true, sheet = sheet, modifier = rightKey)
            visible.forEachIndexed { pos, index ->
                val entry = entries[index]
                if (index == firstGroup && query.isBlank()) {
                    item(key = "__groups__") {
                        if (sheet) StageGroupLabel(groupsHeading, sheet = true)
                        else Text(
                            groupsHeading, style = stageText(12.5f, 800, 0.13.em), color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 14.mpx, top = 8.mpx, bottom = 8.mpx),
                        )
                    }
                }
                item(key = entry.item.key.toString()) {
                    val rowModifier = Modifier.focusRequester(rowFocusers[pos]).then(rightKey).then(Modifier.reportOkHeld { okHeld = it })
                        .onFocusChanged {
                            if (it.hasFocus) { onRowFocus(index); dwellIndex = index } else if (dwellIndex == index) dwellIndex = null
                        }
                    val selected = index == selectedIndex
                    val counting = countdown > 0 && dwellIndex == index
                    // Not beside a row the focus has gone to instead.
                    val lit = litAhead && selected && (dwellIndex ?: index) == index
                    if (sheet) androidx.compose.runtime.CompositionLocalProvider(LocalLitAhead provides lit) {
                        StageSheetItem(
                            text = entry.label,
                            onClick = { onSelect(index) },
                            // TV-box look: every group carries the TV mark, so the list reads as channel groups.
                            icon = entry.icon ?: if (tv.own.owntv.features.shell.TvBoxNav) tv.own.owntv.ui.components.OwnTVIcon.LIVE_TV else null,
                            count = if (counting) null else entry.count?.let { tv.own.owntv.ui.components.formatCount(it) },
                            selected = selected,
                            maxLines = 2,
                            tags = if (entry.name?.tags.isNullOrEmpty()) null else { focused ->
                                entry.name.tags.forEach { StageTag(it, onAccent = if (focused) tv.own.owntv.ui.theme.stageAccent.onAccent else null) }
                            },
                            trailing = categoryTrailing(counting, countdown, entry.mark),
                            onLongClick = { onLongSelect(index) },
                            modifier = rowModifier,
                        )
                    } else {
                        LiveColumnItem(entry, selected, onClick = { onSelect(index) }, onLongClick = { onLongSelect(index) }, modifier = rowModifier)
                    }
                }
            }
            heads.rows(this, above = false, sheet = sheet, modifier = rightKey)
        }
        }
    }
    }
}

/**
 * `.fcat` (the Separate column): 52 high, radius 15, 18.5/600, gap 12, 2 px between rows; the
 * selected one is accent text with the 4 px glowing bar at its left edge; one tag, the count 15/700
 * dim, and the playlist's 7 px dot. Focused = FILLED.
 */
@Composable
private fun LiveColumnItem(
    entry: LiveCategoryEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val a = stageAccent
    StageSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        radius = 4.mpx,
        modifier = modifier.fillMaxWidth().padding(bottom = 2.mpx).heightIn(min = 52.mpx)
            .then(if (selected) Modifier.stageSelectedBar(a.accent, 14.mpx) else Modifier),
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.mpx, vertical = 7.mpx),
            horizontalArrangement = Arrangement.spacedBy(12.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val on = if (focused) tv.own.owntv.ui.theme.stageAccent.onAccent else null
            entry.icon?.let { OwnTVIcon(it, on ?: StageColors.Muted, Modifier.size(textIcon(20.mpx))) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.mpx)) {
                Text(
                    entry.label, style = stageText(18.5f, 600),
                    color = on ?: if (selected) a.accent else stageTone(Color(0xFFCDD7D3), StageColors.ItemText),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                // Tags on their own line, so a long name is never cut for them.
                val tags = entry.name?.tags.orEmpty()
                if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.mpx)) { tags.forEach { StageTag(it, onAccent = on) } }
            }
            entry.count?.let { Text(tv.own.owntv.ui.components.formatCount(it), style = stageText(15, 700), color = on ?: StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            entry.mark?.let { m -> Box(Modifier.size(7.mpx).background(m.shownColor, RoundedCornerShape(50))) }
        }
    }
}

/** The preview's placeholder while a channel starts: a dark card with a slow, soft light sweep. Cheap: one brush. */
@Composable
private fun PreviewSkeleton(modifier: Modifier) {
    // On a weak TV the placeholder stands still: a sweeping light redraws the picture's area every frame.
    val sweep: androidx.compose.runtime.State<Float> = if (tv.own.owntv.ui.theme.DevicePerf.lite) androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(2f) } else androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = -1f, targetValue = 2f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(1300, easing = androidx.compose.animation.core.LinearEasing)),
        label = "skeletonSweep",
    )
    Box(
        modifier
            .background(SkeletonBase)
            .drawBehind {
                val w = size.width
                val x = sweep.value * w
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.07f), 1f to Color.Transparent,
                        start = androidx.compose.ui.geometry.Offset(x - w * 0.4f, 0f),
                        end = androidx.compose.ui.geometry.Offset(x + w * 0.4f, size.height),
                    ),
                )
            },
    )
}

private val SkeletonBase = Color(0xFF1A1C1F)

/** Bars standing in for the programme's title, time and synopsis while they load. */
@Composable
private fun TextSkeleton() {
    val pulse: androidx.compose.runtime.State<Float> = if (tv.own.owntv.ui.theme.DevicePerf.lite) androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0.08f) } else androidx.compose.animation.core.rememberInfiniteTransition(label = "textSkeleton").animateFloat(
        initialValue = 0.05f, targetValue = 0.11f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween<Float>(900), androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "textSkeletonPulse",
    )
    // The pulse only fades one layer: the bars themselves stay put, so nothing recomposes every frame.
    val bar = StageColors.Text
    Column(Modifier.graphicsLayer { alpha = pulse.value }, verticalArrangement = Arrangement.spacedBy(14.mpx)) {
        Box(Modifier.fillMaxWidth(0.7f).height(40.mpx).background(bar, RoundedCornerShape(4.mpx)))
        Box(Modifier.fillMaxWidth(0.25f).height(16.mpx).background(bar, RoundedCornerShape(4.mpx)))
        Box(Modifier.fillMaxWidth().height(6.mpx).background(bar, RoundedCornerShape(3.mpx)))
        Box(Modifier.fillMaxWidth(0.95f).height(14.mpx).background(bar, RoundedCornerShape(4.mpx)))
        Box(Modifier.fillMaxWidth(0.8f).height(14.mpx).background(bar, RoundedCornerShape(4.mpx)))
    }
}

/** A channel with no programme guide: a short note at the top, then three quiet bars where the
 *  programme, time and synopsis would be — the layout keeps its shape instead of going blank. */
@Composable
internal fun NoGuideCard() {
    val bar = StageColors.Text.copy(alpha = 0.06f)
    Column(verticalArrangement = Arrangement.spacedBy(14.mpx)) {
        GuideStatusText(stringResource(R.string.content_no_guide), stageText(22, 700), StageColors.Muted)
        Box(Modifier.fillMaxWidth(0.45f).height(16.mpx).background(bar, RoundedCornerShape(4.mpx)))
        Box(Modifier.fillMaxWidth().height(14.mpx).background(bar, RoundedCornerShape(4.mpx)))
        Box(Modifier.fillMaxWidth(0.75f).height(14.mpx).background(bar, RoundedCornerShape(4.mpx)))
    }
}

/** The hairline between channel rows. */
private val RowLine = Color(0x14000000)

/** The hairline between rows, as in a table: light on the dark theme, dark on the light one. */
@Composable
internal fun litFill(): Color = Color.White.copy(alpha = 0.10f)

@Composable
internal fun rowRule(): Color = stageTone(Color.White.copy(alpha = 0.08f), RowLine)

/** One table line for every list (channels, the player panel, the programme), so they never look apart. */
@Composable
internal fun Modifier.tableRule(show: Boolean = true): Modifier {
    if (!show) return this
    val line = rowRule()
    return drawBehind {
        val h = 1.mpx.toPx()
        val inset = ROW_RULE_INSET.mpx.toPx()
        drawRect(line, topLeft = androidx.compose.ui.geometry.Offset(inset, size.height - h), size = androidx.compose.ui.geometry.Size(size.width - inset * 2, h))
    }
}

private const val ROW_RULE_INSET = 20

/** Channel rows standing in while the list loads. */
@Composable
internal fun ChannelListSkeleton(modifier: Modifier = Modifier) {
    val pulse: androidx.compose.runtime.State<Float> = if (tv.own.owntv.ui.theme.DevicePerf.lite) androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0.075f) } else androidx.compose.animation.core.rememberInfiniteTransition(label = "listSkeleton").animateFloat(
        initialValue = 0.05f, targetValue = 0.10f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(900), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "listSkeletonPulse",
    )
    // The pulse only fades one layer: the bars themselves stay put, so nothing recomposes every frame.
    val bar = StageColors.Text
    Column(modifier.graphicsLayer { alpha = pulse.value }) {
        repeat(8) {
            Row(Modifier.fillMaxWidth().height(84.mpx).padding(horizontal = 20.mpx), horizontalArrangement = Arrangement.spacedBy(18.mpx), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(40.mpx).height(16.mpx).background(bar, RoundedCornerShape(4.mpx)))
                Box(Modifier.size(76.mpx, 54.mpx).background(bar, RoundedCornerShape(4.mpx)))
                Column(verticalArrangement = Arrangement.spacedBy(8.mpx)) {
                    Box(Modifier.width(220.mpx).height(18.mpx).background(bar, RoundedCornerShape(4.mpx)))
                    Box(Modifier.width(300.mpx).height(12.mpx).background(bar, RoundedCornerShape(4.mpx)))
                }
            }
        }
    }
}

/** A profile with no channels: a calm message in the middle of the list. */
@Composable
internal fun NoChannelsNote(text: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.mpx)) {
        tv.own.owntv.ui.components.OwnTVIcon(
            tv.own.owntv.ui.components.OwnTVIcon.LIVE_TV, StageColors.Dim, Modifier.size(72.mpx),
        )
        Text(text, style = stageText(22, 600), color = StageColors.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Below this many entries the categories need no search field. */
private const val CATEGORY_SEARCH_MIN = 20

/** After the first picture: long enough for the stream to settle into its real size, short enough not to feel slow. */
private const val PICTURE_SETTLE_MS = 250L

/** Playing with no load seen: how long to wait for one before taking the stream as this channel's. */
private const val NO_LOAD_WAIT_MS = 700L

/**
 * The row's progress under the programme. A weak TV draws it only on the focused row (a bar on every row
 * cost each frame); the others keep its room, so the text does not move when focus arrives.
 */
@Suppress("FunctionNaming")
@Composable
private fun RowProgress(now: XtEpgEntry, focused: Boolean, tvBox: Boolean, lite: Boolean) {
    Spacer(Modifier.height(8.mpx))
    if (lite && !focused) {
        Spacer(Modifier.height(ROW_PROGRESS_HEIGHT.mpx))
    } else {
        // TV-box look: the bar runs the whole width of the row's text, to the row's end.
        StageProgress(progressOf(now), if (tvBox) Modifier.fillMaxWidth() else Modifier.width(300.mpx), flat = true)
    }
}

private const val ROW_NUMBER_TEXT = 22

/** The flat progress bar's height ([StageProgress]), kept as room on rows that do not draw it. */
private const val ROW_PROGRESS_HEIGHT = 4

/** The squeezed list's cell: the number on its own line, the logo, and the programme's progress the full width under it. */
@Composable
internal fun LogoCell(number: Int?, progress: Float?, logo: @Composable () -> Unit) {
    // Every number from one edge, 6 in, in figures of one width: 1, 2, 3 read down the column.
    Column(Modifier.fillMaxSize().padding(start = 6.mpx, end = 6.mpx, top = 4.mpx, bottom = 4.mpx)) {
        Text(
            number?.toString().orEmpty(), style = stageText(LOGO_ONLY_NUMBER, 800).copy(fontFeatureSettings = Tabular), color = StageColors.Dim,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { logo() }
        if (progress != null) StageProgress(progress, Modifier.padding(top = 4.mpx).fillMaxWidth(), flat = true)
        else Spacer(Modifier.height(ROW_PROGRESS_HEIGHT.mpx))
    }
}

/** A channel's name in its row: one line, scrolling to its end while the row has focus. */
@Composable
private fun rowName(type: ChannelRowType, scale: Float, text: String, focused: Boolean) {
    val color = if (focused) StageColors.FxText else StageColors.Text
    Text(
        text, style = stageText((type.name * scale).toInt(), type.nameWeight), color = color,
        maxLines = 1, overflow = marqueeOverflow(focused), modifier = Modifier.focusMarquee(focused),
    )
}

/** The playlist a channel is from, after its name in the TV-box look. */
@Composable
internal fun rowPlaylistName(name: String, scale: Float, color: Color) = Text(
    name, style = stageText((ROW_FROM_TEXT * scale).toInt(), 500), color = color,
    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = PLAYLIST_NAME_WIDTH.mpx),
)

private const val ROW_FROM_TEXT = 18

/** The search field's side room on the TV-box strip, where the strip itself has none. */
private const val EDGE_SEARCH_SIDE = 28

/** How far the picture steps left while the settings sheet (the right 37 % of the screen) is over it. */
private const val PANE_ASIDE_X = 648

/** The text under the picture ends this far above the screen's edge, as the panels beside it do. */
private const val PANE_FOOT = 24
