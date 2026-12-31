@file:Suppress("FunctionNaming", "LongParameterList", "MagicNumber", "MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.title

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.stage.LocalLitAhead
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.roomFor
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

/** The poster of a title's page, or the app's stand-in for one. */
@Composable
internal fun TitlePoster(url: String?, series: Boolean, width: Dp) {
    Box(Modifier.size(width, width * POSTER_TALL).clip(RoundedCornerShape(StageRadii.Poster))) {
        VodPosterArt(url, if (series) OwnTVIcon.SERIES else OwnTVIcon.MOVIES)
    }
}

/** The name at [most] at the largest, two lines, a long one smaller. */
@Composable
internal fun TitleName(name: String, most: Int, modifier: Modifier = Modifier) {
    BasicText(
        name, modifier.heightIn(max = (most * NAME_ROOM).mpx),
        style = stageText(most, 800, NAME_TRACKING.em).copy(lineHeight = 1.06.em, color = StageColors.Text),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = LEAST_NAME.mpxSp, maxFontSize = most.mpxSp, stepSize = 4.mpxSp),
    )
}

/** Year and countries, over the name. */
@Composable
internal fun TitleOrigin(ui: TitleUi, modifier: Modifier = Modifier, large: Boolean = true) {
    if (ui.origin.isNotEmpty()) Line(ui.origin, stageText(if (large) 26 else 22, 600), modifier)
}

/** Everything between the name and the buttons; [more] goes before the genres ("3 seasons"), [tagline] is how many lines it may take. */
@Composable
internal fun TitleLines(ui: TitleUi, modifier: Modifier = Modifier, more: String? = null, watched: Boolean = false, tagline: Int = 2) {
    // A show's page has its episodes on the first screen: everything there is a size smaller.
    val large = tagline > 1
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (large) 24.mpx else 14.mpx)) {
        ui.tagline?.let { Text(it, style = stageText(if (large) 32 else 24, 500).copy(lineHeight = 1.25.em), color = StageColors.Body, maxLines = tagline, overflow = TextOverflow.Ellipsis) }
        Marks(ui, watched, if (large) 24 else 20)
        val last = listOfNotNull(ui.runtimeSecs?.let { vodRuntime(it) }, ui.views, more, ui.genres.take(MOST_GENRES).joinToString(", ").ifEmpty { null })
        val style = stageText(if (large) 26 else 22, 600)
        if (last.isNotEmpty()) {
            Line(last.joinToString(", "), style)
        } else if (ui.waits) {
            Box(contentAlignment = Alignment.CenterStart) {
                // As tall as the line itself.
                Line(" ", style)
                WaitBlock(Modifier.size(430.mpx, if (large) 26.mpx else 20.mpx))
            }
        }
        ui.brief?.let {
            Text(
                it, Modifier.widthIn(max = 1000.mpx), style = stageText(26, 400).copy(lineHeight = 1.45.em), color = StageColors.Body,
                maxLines = BRIEF_LINES, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Line(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = StageColors.Body) =
    Text(text, modifier, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The rating and whose it is, the age, how far it has come, and what the playlist says of the picture: all of one look. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Marks(ui: TitleUi, watched: Boolean, size: Int) {
    val marks = ui.marks() + listOfNotNull(if (watched) stringResource(R.string.content_episode_watched) else null)
    if (marks.isEmpty() && !ui.waits) return
    val tall = roomFor((size + MARK_ROOM).mpx, size.mpxSp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalArrangement = Arrangement.spacedBy(10.mpx)) {
        marks.forEach { mark ->
            Box(
                Modifier.height(tall).border(2.mpx, StageColors.Dim, MarkShape).padding(horizontal = 14.mpx),
                contentAlignment = Alignment.Center,
            ) { Text(mark, style = stageText(size, 600), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (ui.waits) waitingMarks(marks.isNotEmpty()).forEach { WaitBlock(Modifier.size((it * size / MARK).mpx, tall), MarkShape) }
    }
}

/**
 * Watch or go on, and beside it the rest, always in one line: a long name of the first gives way. While the trailer is
 * asked for ([waits]) its place is kept. The line under them names the one the cursor is on. Until the page [isWhole] the
 * others are places of their size, so that nothing moves when they come; [isLitAhead]: Watch is drawn as chosen.
 */
@Composable
internal fun TitleButtons(actions: TitleActions, play: FocusRequester, trailer: FocusRequester, modifier: Modifier = Modifier, waits: Boolean = false, isLitAhead: Boolean = false, isWhole: Boolean = true) {
    var hint by remember { mutableStateOf("") }
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.mpx)) {
            val resume = actions.resumeMs
            CompositionLocalProvider(LocalLitAhead provides isLitAhead) {
                StageButton(
                    text = playLabel(actions),
                    onClick = { actions.onPlay(resume ?: 0L) },
                    icon = OwnTVIcon.PLAY, iconFilled = true, tinted = true, height = BUTTON.mpx, textSize = 28,
                    modifier = Modifier.weight(1f, fill = false).focusRequester(play), highlighted = isLitAhead,
                )
            }
            if (!isWhole) {
                ButtonPlaces(actions, waits)
                return@Row
            }
            if (resume != null) {
                SquareButton(OwnTVIcon.REFRESH, stringResource(R.string.player_from_start), { h -> hint = h }) { actions.onPlay(0L) }
            }
            val trailerName = stringResource(R.string.home_trending_trailer)
            if (actions.onTrailer != null) {
                StageButton(
                    text = trailerName, onClick = actions.onTrailer, icon = OwnTVIcon.MOVIES, height = BUTTON.mpx, textSize = 28,
                    modifier = Modifier.focusRequester(trailer),
                )
            } else if (waits) {
                WaitingButton(trailerName)
            }
            actions.onFavourite?.let {
                SquareButton(OwnTVIcon.FAVORITE, favouriteLabel(actions.favourite), { h -> hint = h }, filled = actions.favourite, onClick = it)
            }
            actions.watched?.let { SquareButton(OwnTVIcon.CHECK, watchedLabel(it), { h -> hint = h }, onClick = actions.onWatched) }
        }
        // In the gap under the buttons, taking no room of its own.
        Box(Modifier.height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
            Text(
                hint, style = stageText(19, 600), color = StageColors.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.mpx),
            )
        }
    }
}

/** Where the buttons beside Watch will be. */
@Composable
private fun ButtonPlaces(actions: TitleActions, waits: Boolean) {
    val square = Modifier.size(roomFor(BUTTON.mpx, SQUARE_ICON.mpxSp))
    if (actions.resumeMs != null) Spacer(square)
    if (actions.onTrailer != null || waits) ButtonName(stringResource(R.string.home_trending_trailer))
    if (actions.onFavourite != null) Spacer(square)
    if (actions.watched != null) Spacer(square)
}

/** As large as the button called [name] that may come here. */
@Composable
private fun WaitingButton(name: String) = Box(Modifier.height(roomFor(BUTTON.mpx, 28.mpxSp)).clearAndSetSemantics { }) {
    ButtonName(name)
    WaitBlock(Modifier.matchParentSize(), RoundedCornerShape(StageRadii.Button))
}

@Composable
private fun ButtonName(name: String) = Text(
    // The icon, the gap after it and the button's own edges.
    name, Modifier.clearAndSetSemantics { }.padding(horizontal = 50.mpx), style = stageText(28, 700),
    color = Color.Transparent, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

/** Watch, or go on from where it was left. */
@Composable
internal fun playLabel(actions: TitleActions): String = actions.goOn
    ?: actions.resumeMs?.let { stringResource(R.string.content_resume_episode, formatTimestamp(it)) }
    ?: stringResource(R.string.home_trending_play)

/** An icon alone in a square; while the cursor is on it [onHint] gets its [label]. */
@Composable
internal fun SquareButton(
    icon: OwnTVIcon,
    label: String,
    onHint: (String) -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    var held by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(held, label) { if (held) onHint(label) }
    StageButton(
        text = null, onClick = onClick, icon = icon, iconFilled = filled, round = true, height = BUTTON.mpx, textSize = SQUARE_ICON,
        modifier = modifier.named(label).onFocusChanged {
            if (held && !it.hasFocus) onHint("")
            held = it.hasFocus
        },
    )
}

/** What a button of an icon alone is called aloud. */
internal fun Modifier.named(label: String): Modifier = semantics { contentDescription = label }

private val MarkShape = RoundedCornerShape(4.mpx)
internal const val POSTER_TALL = 1.5f
private const val BUTTON = 84
private const val SQUARE_ICON = 30
private const val MARK = 24
private const val MARK_ROOM = 20
private const val LEAST_NAME = 44
private const val NAME_ROOM = 2.2f
private const val NAME_TRACKING = -0.02f
private const val MOST_GENRES = 3
private const val BRIEF_LINES = 4
