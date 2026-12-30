package tv.own.owntv.features.epg

import tv.own.owntv.ui.theme.LocalStagePalette
import androidx.compose.ui.graphics.drawscope.DrawScope
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.ui.theme.StageColors
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.stage.drawBoxShadow
import tv.own.owntv.ui.components.drawStageGlyph

internal object GuideGridDefaults {
    /** The channel column when the guide widths are not customised: number, logo and a readable name (420 of 1920). */
    const val ChannelColShare = 420f / 1920f
    /** `.gcell` rows: 60 high, 68 apart. */
    val RowHeight = 60.mpx
    val RowGap = 8.mpx
    /** 3.5 hours across the 1512 px timeline. */
    val PxPerMin = 7.2.mpx
    const val SlotMin = 30
}

/**
 * One channel's programmes as Stage cells (`.gcell`): white 4.5%, the one on now 8.5%, past ones
 * at half opacity, radius 14, 3 px apart; title 18/700, then the recording ● / reminder bell / catch-up
 * ↺ icons and the time in 14 dim. The cell at [focusTime] is the focused one: accent fill, 2 px focus
 * ring and glow. One Canvas per row rather than a node per programme, so a week of guide scrolls light.
 */
@Composable
internal fun ProgrammeStripCanvas(
    programmes: List<EpgProgrammeEntity>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    focusTime: Long?,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    /** How far the timeline is scrolled, shared by every row and the ruler. Read only while drawing. */
    scrollPx: () -> Int,
    /** The whole row stands on the TV-box's light focus bar: dark text and dark washes, or white text vanishes on it. */
    onLightBar: Boolean = false,
    /** Time for the lit tile's running title (TV-box look), read only while drawing; 0 = still. */
    marqueeMs: () -> Long = { 0L },
) {
    val emptyText = stringResource(R.string.content_epg_no_programme)
    val tvBox = tv.own.owntv.features.shell.TvBoxNav
    // Before anything below: these tiles carry no time, so a new row must not write it out for all its programmes.
    if (tvBox) {
        TileStripCanvas(programmes, windowStart, windowEnd, now, focusTime, recordingStarts, reminderStarts, scrollPx, marqueeMs, emptyText)
        return
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val a = tv.own.owntv.ui.theme.stageAccent
    val px = with(density) { 1.mpx.toPx() }
    val pxPerMin = with(density) { GuideGridDefaults.PxPerMin.toPx() }
    val titleStyle = tv.own.owntv.ui.theme.stageText(18, 700).copy(textDirection = TextDirection.Content)
    val timeStyle = tv.own.owntv.ui.theme.stageText(14, 400).copy(fontFeatureSettings = "tnum", textDirection = TextDirection.Content)
    val formatTime = rememberSystemTimeFormatter()
    val rangeTemplate = stringResource(R.string.content_live_time_range_plain)
    val labels = remember(programmes, formatTime, rangeTemplate) {
        programmes.map { String.format(java.util.Locale.ROOT, rangeTemplate, formatTime(it.startMs), formatTime(it.stopMs)) }
    }
    val recRed = Color(0xFFFF5B5B)
    val onBar = onLightBar && tv.own.owntv.features.shell.TvBoxNav
    val textColor = if (onBar) BarInk else tv.own.owntv.ui.theme.StageColors.Text
    val dimColor = if (onBar) BarInk.copy(alpha = 0.62f) else tv.own.owntv.ui.theme.StageColors.Dim
    val ink = if (onBar) Color.Black else tv.own.owntv.ui.theme.StageColors.Ink
    val palette = tv.own.owntv.ui.theme.LocalStagePalette.current
    // Clipped at the timeline's left edge only, so a focused cell's glow still spills up and down.
    val liveC = tv.own.owntv.ui.theme.liveAccent
    val frame = LocalFocusFrame.current
    Canvas(Modifier.fillMaxSize()) {
        val scrollPx = scrollPx()
        clipRect(left = 0f, top = -size.height, right = size.width + 40 * px, bottom = size.height * 2) {
        // The focused cell's ring. In light the focus colour is the accent, the cell's own fill, so the
        // ring stands off it with a page-coloured gap first (`.mine.light .gcell.f`: 2.5 page + 2.5 accent).
        fun focusRing(x0: Float, w: Float, h: Float, r: CornerRadius) {
            if (palette.isLight) {
                for ((colour, out) in listOf(palette.page to 1.25f * px, a.accent to 3.75f * px)) {
                    drawRoundRect(colour, Offset(x0 - out, -out), Size(w + 2 * out, h + 2 * out), CornerRadius(r.x + out), style = Stroke(2.5f * px))
                }
            } else {
                drawRoundRect(a.focus, Offset(x0 - px, -px), Size(w + 2 * px, h + 2 * px), CornerRadius(r.x + px), style = Stroke(2 * px))
            }
        }
        val viewW = size.width
        val h = size.height
        val r = CornerRadius((if (tvBox) 4 else 14) * px)
        // Feeds sometimes carry two programmes for the same time. Each one is drawn from where the one
        // before it ends, so they never sit on top of each other; one hidden completely is left out.
        var shownUntil = windowStart
        var drawnAny = false
        // The cursor on a stretch with nothing on (a feed that stops): that gap is the focused cell.
        if (focusTime != null && programmes.none { focusTime in it.startMs until it.stopMs }) {
            val gapStart = (programmes.lastOrNull { it.stopMs <= focusTime }?.stopMs ?: windowStart).coerceAtLeast(windowStart)
            val gapEnd = (programmes.firstOrNull { it.startMs > focusTime }?.startMs ?: windowEnd).coerceAtMost(windowEnd)
            val gx0 = (((gapStart - windowStart) / 60_000f) * pxPerMin - scrollPx + 3 * px).coerceAtLeast(0f)
            val gx1 = (((gapEnd - windowStart) / 60_000f) * pxPerMin - scrollPx - 3 * px).coerceAtMost(viewW)
            if (gx1 > gx0) {
                val box = androidx.compose.ui.geometry.Rect(gx0, 0f, gx1, h)
                if (tvBox) {
                    drawRoundRect(liveC.copy(alpha = 0.16f), Offset(gx0, 0f), Size(gx1 - gx0, h), r)
                    if (frame != null) drawCellFrame(frame.color ?: liveC, frame.width.toPx(), gx0, gx1, r)
                } else {
                    drawBoxShadow(a.accent.copy(alpha = 0.4f), 34 * px, r.x, dy = 12 * px, bounds = box)
                    drawRoundRect(a.accent, Offset(gx0, 0f), Size(gx1 - gx0, h), r)
                    focusRing(gx0, gx1 - gx0, h, r)
                }
                val label = measurer.measure(emptyText, timeStyle.copy(color = if (tvBox) textColor else a.onAccent), maxLines = 1, softWrap = false)
                drawText(label, topLeft = Offset(gx0 + 14 * px, (h - label.size.height) / 2f))
                drawnAny = true
            }
        }
        programmes.forEachIndexed { i, p ->
            val s0 = p.startMs.coerceIn(windowStart, windowEnd).coerceAtLeast(shownUntil)
            val e0 = p.stopMs.coerceIn(windowStart, windowEnd)
            if (e0 <= s0) return@forEachIndexed
            shownUntil = e0
            val x = ((s0 - windowStart) / 60_000f) * pxPerMin - scrollPx.toFloat() + 3 * px
            val w = ((e0 - s0) / 60_000f) * pxPerMin - 6 * px
            if (w <= 0f || x + w <= 0f || x >= viewW) return@forEachIndexed
            drawnAny = true
            val focused = focusTime != null && focusTime in p.startMs until p.stopMs
            val isNow = now in p.startMs until p.stopMs
            val fade = if (!focused && p.stopMs <= now) 0.5f else 1f
            val box = androidx.compose.ui.geometry.Rect(x, 0f, x + w, h)
            if (tvBox) {
                val fill = when {
                    focused -> liveC.copy(alpha = 0.16f)
                    isNow -> ink.copy(alpha = 0.06f)
                    else -> ink.copy(alpha = 0.035f * fade)
                }
                drawRoundRect(fill, Offset(x, 0f), Size(w, h), r)
                if (focused && frame != null) drawCellFrame(frame.color ?: liveC, frame.width.toPx(), x, x + w, r)
            } else if (focused) {
                drawBoxShadow(a.accent.copy(alpha = 0.4f), 34 * px, r.x, dy = 12 * px, bounds = box)
                drawRoundRect(a.accent, Offset(x, 0f), Size(w, h), r)
                focusRing(x, w, h, r)
            } else {
                drawRoundRect(ink.copy(alpha = (if (isNow) 0.085f else 0.045f) * fade), Offset(x, 0f), Size(w, h), r)
            }
            // Text starts at the visible part of a cell that began before the timeline's left edge.
            val tx = maxOf(x, 0f)
            val textW = (x + w - tx - 28 * px).toInt()
            // A sliver of a programme says nothing readable. A run of them (ten-minute local news) drawn empty
            // read as a broken row, so each carries a small dot: a short programme, focus it to read it.
            if (textW <= (if (tvBox) 44 * px else 4f)) {
                if (tvBox && w > 8 * px) {
                    val dot = dimColor.copy(alpha = SHORT_DOT_ALPHA * fade)
                    drawCircle(dot, SHORT_DOT_RADIUS * px, Offset(x + w / 2f, h / 2f))
                }
                return@forEachIndexed
            }
            val onFocus = if (tvBox) textColor else a.onAccent
            val titleColor = if (focused) onFocus else textColor.copy(alpha = fade)
            val smallColor = if (focused) (if (tvBox) dimColor else Color.Black.copy(alpha = 0.6f)) else dimColor.copy(alpha = fade)
            val iconColor = if (focused) onFocus else a.accent.copy(alpha = fade)
            val title = measurer.measure(p.title, titleStyle.copy(color = titleColor), overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = textW))
            drawText(title, topLeft = Offset(tx + 14 * px, 8 * px))
            // The small line: icons first, 8 apart, then the time.
            var cx = tx + 14 * px
            val lineTop = 8 * px + title.size.height + 3 * px
            val icon = 14 * px
            fun glyph(g: OwnTVIcon, c: Color, filled: Boolean = false) {
                if (cx + icon > x + w - 14 * px) return
                drawStageGlyph(g, c, Offset(cx, lineTop + 2 * px), icon, filled)
                cx += icon + 8 * px
            }
            if (p.startMs in recordingStarts) glyph(OwnTVIcon.REC, if (focused) a.onAccent else recRed.copy(alpha = fade), filled = true)
            if (p.startMs in reminderStarts) glyph(OwnTVIcon.BELL, iconColor)
            if (p.id in catchupIds) glyph(OwnTVIcon.REWIND, iconColor)
            val timeW = (x + w - 14 * px - cx).toInt()
            if (timeW > 4) {
                val time = measurer.measure(labels[i], timeStyle.copy(color = smallColor), overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = timeW))
                drawText(time, topLeft = Offset(cx, lineTop))
            }
        }
        // Nothing on anywhere in view: say so, rather than a row that looks broken.
        if (!drawnAny) {
            drawRoundRect(ink.copy(alpha = 0.03f), Offset(3 * px, 0f), Size(viewW - 6 * px, h), r)
            val label = measurer.measure(emptyText, timeStyle.copy(color = dimColor), maxLines = 1, softWrap = false)
            drawText(label, topLeft = Offset(17 * px, (h - label.size.height) / 2f))
        }
    } }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ProgrammeDetailDialog(
    channelName: String,
    programme: EpgProgrammeEntity,
    loadDescription: suspend (Long) -> String?,
    canCatchup: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onWatch: () -> Unit,
    onPlayCatchup: () -> Unit,
    onDismiss: () -> Unit,
    // Where "Watch from start" sends the archive. ASK shows a chooser popup on top of this dialog;
    // INTERNAL/EXTERNAL go straight there. Defaulted so non-catch-up callers can ignore it.
    catchupPlayer: SettingsRepository.CatchupPlayer = SettingsRepository.CatchupPlayer.INTERNAL,
    onPlayCatchupExternal: () -> Unit = {},
    // Denser variant for the Live TV catch-up picker, which opens this on top of an already-small
    // popup chain — full-size chrome dwarfed the picker it came from. Guide keeps the roomy layout.
    compact: Boolean = false,
    // --- Recording. All defaulted, so the Live TV catch-up picker — which opens
    // this dialog on top of the player and has no business scheduling anything — is unchanged.
    /** Whether Record can be offered at all: still to come, or on a catch-up channel and already aired. */
    canRecord: Boolean = false,
    /** The recording already covering this programme, which decides what the button says. */
    recording: RecordingEntity? = null,
    /** The title of a recording this one would contend with, shown as a warning before committing. */
    clashWith: String? = null,
    onRecord: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onCancelRecording: () -> Unit = {},
    /** Non-null when a standing "record every showing" rule already covers this title. */
    seriesRuleActive: Boolean = false,
    onRecordSeries: () -> Unit = {},
    onStopSeries: () -> Unit = {},
) {
    val formatTime = rememberSystemTimeFormatter()
    // The grid load drops `description` to stay under the CursorWindow limit, so fetch it on demand
    // here (fall back to the row's own value when it was loaded by the lazy per-row path).
    val description by produceState(programme.description, programme.id) {
        value = programme.description ?: loadDescription(programme.id)
    }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    // "Always ask" → a second, small popup asking which player takes the archive.
    var showPlayerChooser by remember { mutableStateOf(false) }
    if (showPlayerChooser) {
        CatchupPlayerChooser(
            onInternal = { showPlayerChooser = false; onPlayCatchup() },
            onExternal = { showPlayerChooser = false; onPlayCatchupExternal() },
            onDismiss = { showPlayerChooser = false },
        )
    }
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        eyebrow = channelName.uppercase(),
        eyebrowAccent = true,
        title = programme.title,
        body = stringResource(R.string.content_epg_time_range, formatTime(programme.startMs), formatTime(programme.stopMs)),
        width = 1008.mpx,
        modifier = Modifier.longPressMenuGuard(),
    ) {
        BackHandler { onDismiss() }
                if (!description.isNullOrBlank()) {
                    Text(description.orEmpty(), style = stageText(18, 400), color = StageColors.Muted)
                }
                // The clash, said before the user commits to anything. A live programme cannot wait
                // its turn — "start when the other finishes" would mean "start half-way through"
                // so this is a warning at the moment of choosing, not a failure afterwards.
                if (canRecord && clashWith != null && recording == null) {
                    Spacer(Modifier.height(14.mpx))
                    Text(
                        stringResource(R.string.recording_clash_with, clashWith),
                        style = if (compact) tv.own.owntv.ui.theme.stageText(15, 500) else tv.own.owntv.ui.theme.stageText(18, 400),
                        color = StageColors.Danger,
                    )
                }
                Spacer(Modifier.height(24.mpx))
                // FlowRow so the actions wrap to a second line on narrower screens instead of the last
                // button being clipped off the dialog edge (4 buttons don't fit one row when catch-up adds
                // "Watch from start" + "Watch channel").
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.mpx, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(14.mpx),
                ) {
                    // Catch-up channels: replay this programme from its start (seekable archive playback).
                    if (canCatchup) {
                        val startCatchup = {
                            when (catchupPlayer) {
                                SettingsRepository.CatchupPlayer.ASK -> showPlayerChooser = true
                                SettingsRepository.CatchupPlayer.INTERNAL -> onPlayCatchup()
                                SettingsRepository.CatchupPlayer.EXTERNAL -> onPlayCatchupExternal()
                            }
                        }
                        tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.content_epg_watch_start), onClick = startCatchup, modifier = Modifier.focusRequester(fr), icon = OwnTVIcon.PLAY, compact = compact)
                        tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.content_epg_watch_channel), onClick = onWatch, primary = false, compact = compact)
                    } else {
                        tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.content_epg_watch_channel), onClick = onWatch, modifier = Modifier.focusRequester(fr), icon = OwnTVIcon.PLAY, compact = compact)
                    }
                    // Record. What it offers depends on what is already true of this programme, so
                    // the button never lies: nothing yet → Record (or "from catch-up" when the
                    // programme has already been on); running → Stop; scheduled → Cancel.
                    if (canRecord) {
                        when (recording?.status) {
                            RecordingStatus.RECORDING -> tv.own.owntv.ui.stage.StagePopupButton(
                                stringResource(R.string.recording_stop),
                                onClick = onStopRecording,
                                primary = false,
                                compact = compact,
                            )
                            RecordingStatus.SCHEDULED -> tv.own.owntv.ui.stage.StagePopupButton(
                                stringResource(R.string.common_cancel),
                                onClick = onCancelRecording,
                                primary = false,
                                compact = compact,
                            )
                            // Already recorded, or failed and worth another go: Record again is the
                            // honest offer, and the Recordings screen is where the result lives.
                            else -> tv.own.owntv.ui.stage.StagePopupButton(
                                stringResource(
                                    if (programme.stopMs <= System.currentTimeMillis()) {
                                        R.string.recording_from_archive
                                    } else {
                                        R.string.recording_record
                                    },
                                ),
                                onClick = onRecord,
                                primary = false,
                                compact = compact,
                            )
                        }
                    }
                    // "Every showing" only for a programme still to come — a rule is a standing
                    // instruction about the future, and offering it on last night's repeat would
                    // promise something it cannot do.
                    if (canRecord && programme.stopMs > System.currentTimeMillis()) {
                        tv.own.owntv.ui.stage.StagePopupButton(
                            stringResource(
                                if (seriesRuleActive) R.string.recording_stop_series
                                else R.string.recording_record_series,
                            ),
                            onClick = if (seriesRuleActive) onStopSeries else onRecordSeries,
                            primary = false,
                            compact = compact,
                        )
                    }
                    // Favourite the channel without leaving the guide; the label flips in place.
                    tv.own.owntv.ui.stage.StagePopupButton(
                        stringResource(if (isFavorite) R.string.content_epg_unfavourite else R.string.content_epg_favourite),
                        onClick = onToggleFavorite,
                        primary = false,
                        icon = OwnTVIcon.FAVORITE,
                        compact = compact,
                    )
                    tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.settings_close), onClick = onDismiss, primary = false, compact = compact)
                }
    }
}

/** The "Always ask" chooser: which player takes this catch-up archive. Deliberately tiny — it sits on
 *  top of the programme dialog, so it only asks the one question and gets out of the way. */
@Composable
internal fun CatchupPlayerChooser(
    onInternal: () -> Unit,
    onExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.settings_catchup_player),
        body = stringResource(R.string.content_epg_player_choice_description),
        width = 700.mpx,
        buttons = { tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false) },
    ) {
        BackHandler { onDismiss() }
        tv.own.owntv.ui.stage.StagePopupOption(
            title = stringResource(R.string.content_epg_own_player), onClick = onInternal,
            modifier = Modifier.focusRequester(fr), leading = { tv.own.owntv.ui.stage.StagePopupIcon(OwnTVIcon.PLAY) },
        )
        tv.own.owntv.ui.stage.StagePopupOption(
            title = stringResource(R.string.content_epg_external_player), onClick = onExternal,
            leading = { tv.own.owntv.ui.stage.StagePopupIcon(OwnTVIcon.EXTERNAL) },
        )
    }
}

/**
 * The TV-box guide row: each programme a separate rounded tile (radius 10, 8 apart), one bold 22 px title with no
 * time (the ruler says it). Tiles are ink 11%, the one on now 15%, past ones 6% with their text at half; only the
 * programme at [focusTime] is lit, white with dark text (dark with white text on a light page), and its title runs
 * to its end when it does not fit.
 */
@Composable
private fun TileStripCanvas(
    programmes: List<EpgProgrammeEntity>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    focusTime: Long?,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    scrollPx: () -> Int,
    marqueeMs: () -> Long,
    emptyText: String,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val px = with(density) { 1.mpx.toPx() }
    val pxPerMin = with(density) { GuideGridDefaults.PxPerMin.toPx() }
    val titleStyle = stageText(TILE_TITLE, 700).copy(textDirection = TextDirection.Content)
    val noneStyle = stageText(TILE_NONE, 600)
    val palette = LocalStagePalette.current
    val ink = StageColors.Ink
    val text = StageColors.Text
    val dim = StageColors.Dim
    val accent = tv.own.owntv.ui.theme.stageAccent.accent
    val litFill = if (palette.isLight) LitDark else Color.White
    val litText = if (palette.isLight) Color.White else LitInk
    val recRed = Color(0xFFFF5B5B)
    val frame = LocalFocusFrame.current
    Canvas(Modifier.fillMaxSize()) {
        val scroll = scrollPx()
        clipRect(left = 0f, top = 0f, right = tilesEnd(size.width, 40 * px, layoutDirection), bottom = size.height) {
            val viewW = size.width
            val h = size.height
            val r = CornerRadius(TILE_RADIUS * px)
            val half = TILE_GAP / 2f * px
            fun xOf(t: Long) = ((t - windowStart) / 60_000f) * pxPerMin - scroll
            var shownUntil = windowStart
            var drawnAny = false
            // The cursor on a stretch with nothing on (a feed that stops): that gap is the lit tile.
            if (focusTime != null && programmes.none { focusTime in it.startMs until it.stopMs }) {
                val gapStart = (programmes.lastOrNull { it.stopMs <= focusTime }?.stopMs ?: windowStart).coerceAtLeast(windowStart)
                val gapEnd = (programmes.firstOrNull { it.startMs > focusTime }?.startMs ?: windowEnd).coerceAtMost(windowEnd)
                val gx0 = (xOf(gapStart) + half).coerceAtLeast(0f)
                val gx1 = (xOf(gapEnd) - half).coerceAtMost(viewW)
                if (gx1 > gx0) {
                    drawRoundRect(litFill, Offset(gx0, 0f), Size(gx1 - gx0, h), r)
                    if (frame != null) drawCellFrame(frame.color ?: litText, frame.width.toPx(), gx0, gx1, r)
                    val label = measurer.measure(emptyText, noneStyle.copy(color = litText), maxLines = 1, softWrap = false)
                    drawText(label, topLeft = Offset(gx0 + 16 * px, (h - label.size.height) / 2f))
                    drawnAny = true
                }
            }
            programmes.forEach { p ->
                val s0 = p.startMs.coerceIn(windowStart, windowEnd).coerceAtLeast(shownUntil)
                val e0 = p.stopMs.coerceIn(windowStart, windowEnd)
                if (e0 <= s0) return@forEach
                shownUntil = e0
                val x = xOf(s0) + half
                val w = xOf(e0) - xOf(s0) - 2 * half
                if (w <= 0f || x + w <= 0f || x >= viewW) return@forEach
                drawnAny = true
                val lit = focusTime != null && focusTime in p.startMs until p.stopMs
                val isNow = now in p.startMs until p.stopMs
                val past = !lit && p.stopMs <= now
                val fill = when {
                    lit -> litFill
                    isNow -> ink.copy(alpha = 0.15f)
                    past -> ink.copy(alpha = 0.06f)
                    else -> ink.copy(alpha = 0.11f)
                }
                val from = tileFrom(x)
                drawRoundRect(fill, Offset(from, 0f), Size(x + w - from, h), r)
                if (lit && frame != null) drawCellFrame(frame.color ?: litText, frame.width.toPx(), from, x + w, r)
                // Text starts at the visible part of a tile that began before the timeline's left edge.
                val textW = x + w - from - 40 * px
                if (textW <= 44 * px) {
                    if (x + w - from > 8 * px) {
                        val dot = if (lit) litText.copy(alpha = 0.62f) else dim.copy(alpha = if (past) 0.35f else SHORT_DOT_ALPHA)
                        drawCircle(dot, SHORT_DOT_RADIUS * px, Offset((from + x + w) / 2f, h / 2f))
                    }
                    return@forEach
                }
                val fade = if (past) 0.5f else 1f
                val titleColor = if (lit) litText else text.copy(alpha = fade)
                var cx = from + 16 * px
                val right = x + w - 16 * px
                val icon = TILE_ICON * px
                fun glyph(g: OwnTVIcon, c: Color, filled: Boolean = false) {
                    if (cx + icon > right) return
                    drawStageGlyph(g, c, Offset(cx, (h - icon) / 2f), icon, filled)
                    cx += icon + 10 * px
                }
                if (p.startMs in recordingStarts) glyph(OwnTVIcon.REC, if (lit) litText else recRed.copy(alpha = fade), filled = true)
                if (p.startMs > now && p.startMs in reminderStarts) glyph(OwnTVIcon.BELL, if (lit) litText else accent.copy(alpha = fade))
                val room = (right - cx).toInt()
                if (room <= 4) return@forEach
                // Only the lit title can run, so only it is measured in full: the rest take one measuring, not two.
                val style = titleStyle.copy(color = titleColor)
                val whole = if (lit) measurer.measure(p.title, style, maxLines = 1, softWrap = false) else null
                if (whole != null && whole.size.width > room) {
                    val ty = (h - whole.size.height) / 2f
                    // The lit title runs to its end and comes round again, with a pause at the start.
                    val travel = whole.size.width + MARQUEE_GAP * px
                    val t = (marqueeMs() - MARQUEE_DELAY_MS).coerceAtLeast(0L)
                    val shift = ((t * MARQUEE_SPEED * px / 1000f) % (travel + MARQUEE_PAUSE * px)).coerceAtMost(travel)
                    clipRect(left = cx, top = 0f, right = right, bottom = h) {
                        drawText(whole, topLeft = Offset(cx - shift, ty))
                        drawText(whole, topLeft = Offset(cx - shift + travel, ty))
                    }
                } else {
                    val title = measurer.measure(
                        p.title, style, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false,
                        constraints = Constraints(maxWidth = room),
                    )
                    drawText(title, topLeft = Offset(cx, (h - title.size.height) / 2f))
                }
            }
            if (!drawnAny) {
                drawRoundRect(ink.copy(alpha = 0.06f), Offset(half, 0f), Size(viewW - 2 * half, h), r)
                val label = measurer.measure(emptyText, noneStyle.copy(color = dim), maxLines = 1, softWrap = false)
                drawText(label, topLeft = Offset(16 * px + half, (h - label.size.height) / 2f))
            }
        }
    }
}

/** The frame chosen in Appearance, inside the programme under the cursor. */
private fun DrawScope.drawCellFrame(color: Color, width: Float, from: Float, to: Float, corner: CornerRadius) {
    val room = Size(to - from - width, size.height - width)
    if (room.width <= 0f) return
    drawRoundRect(color, Offset(from + width / 2f, width / 2f), room, corner, style = Stroke(width))
}

private val LitDark = Color(0xFF1D2026)
private val LitInk = Color(0xFF121418)
private const val TILE_TITLE = 22
private const val TILE_NONE = 20
private const val TILE_ICON = 18
private const val TILE_RADIUS = 10
private const val TILE_GAP = 8
private const val MARQUEE_GAP = 60
private const val MARQUEE_PAUSE = 0
private const val MARQUEE_SPEED = 60f
private const val MARQUEE_DELAY_MS = 900L

/** The dark text the light focus bar carries, as everywhere else on the TV. */
private val BarInk = Color(0xFF16181D)

/** The dot in a programme too short to name. */
private const val SHORT_DOT_ALPHA = 0.7f
private const val SHORT_DOT_RADIUS = 2.5f
