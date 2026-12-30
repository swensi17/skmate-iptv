package tv.own.owntv.features.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.epg.GuideCandidate
import tv.own.owntv.core.epg.GuidePick
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageMenu
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.sheetBleed
import tv.own.owntv.ui.stage.sheetRowInset
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/** The letters stand beside a list longer than this; a shorter one is walked through at once. */
private const val LETTERS_FROM = 60
private const val LIST_HEIGHT = 400
private const val LETTERS_WIDTH = 52
private const val FOCUS_TRIES = 8
private const val TYPING_PAUSE_MS = 250L
private const val SETTLE_MS = 60L
private const val EMPTY = 18
private const val BUTTON = 19
private const val HEADING = 16
private const val LETTER = 20
private const val PLAIN = 500
private const val BOLD = 700

/** Manual EPG matching: pick which guide channel this channel uses (search across all EPG feeds).
 *  Shared with the Guide screen (long-press a channel → Match EPG). */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun EpgMatchDialog(
    channelName: String,
    currentMatch: String?,
    loadChannels: suspend (String) -> GuidePick,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) = PickByNameDialog(
    look = PickLook(
        title = stringResource(R.string.content_match_epg),
        subtitle = if (currentMatch != null) {
            stringResource(R.string.content_epg_match_prompt_current, channelName, currentMatch)
        } else {
            stringResource(R.string.content_epg_match_prompt, channelName)
        },
        search = stringResource(R.string.content_search_guide_channels).trimEnd('…'),
        all = stringResource(R.string.content_category_all_channels),
        empty = stringResource(R.string.content_no_epg_data),
        nothing = { stringResource(R.string.content_no_guide_channels, it) },
        line = { epg -> epg.epgChannelId.takeIf { epg.displayName != null } },
        logo = { EpgLogoStore.iconForGuideId(it.epgChannelId) },
    ),
    current = currentMatch,
    load = loadChannels,
    onPick = onPick,
    onDismiss = onDismiss,
    second = if (currentMatch != null) R.string.content_clear_match to onClear else null,
)

/** The words of [PickByNameDialog], and what a row of it says and shows. */
@Suppress("LongParameterList")
internal class PickLook(
    val title: String,
    val subtitle: String,
    val search: String,
    /** The heading over the whole list, under the similar ones. */
    val all: String,
    /** Said when there is nothing to pick from, and when nothing answers what was typed. */
    val empty: String,
    val nothing: @Composable (query: String) -> String,
    val line: (GuideCandidate) -> String? = { null },
    val logo: (GuideCandidate) -> String?,
)

/**
 * Pick by name and by sight from a long list: the similar ones first, then all of them from A to Z, with a search.
 * [second] is a button beside Close.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun PickByNameDialog(
    look: PickLook,
    current: String?,
    load: suspend (String) -> GuidePick,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    second: Pair<Int, () -> Unit>? = null,
) {
    var query by remember { mutableStateOf("") }
    val results by produceState<GuidePick?>(initialValue = null, query) {
        // The pause is for typing; the list the window opens with is not kept waiting.
        if (value != null) delay(TYPING_PAUSE_MS)
        value = runCatching { load(query) }.getOrDefault(GuidePick())
    }
    BackHandler { onDismiss() }

    // Pull focus into the dialog once the list first arrives (first result, else the search bar).
    // One-shot, so later search-driven reloads don't steal focus from the field while typing.
    val firstItemFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var didInitialFocus by remember { mutableStateOf(false) }
    LaunchedEffect(results) {
        val list = results
        if (didInitialFocus || list == null) return@LaunchedEffect
        didInitialFocus = true
        delay(SETTLE_MS)
        runCatching { (if (list.isEmpty) searchFocus else firstItemFocus).requestFocus() }
    }

    // The Stage picker: a menu panel over the scrim, focus trapped inside, the list capped so Close stays reachable.
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        Box(
            Modifier.fillMaxSize().overMiniPlayer().background(StageColors.Scrim), contentAlignment = Alignment.Center,
        ) {
            StageMenu(Modifier.width(640.mpx).trapAllFocusExit().focusGroup()) {
                StageMenuHeader(
                    title = look.title,
                    subtitle = look.subtitle,
                )
                StageSearchField(
                    query = query, onQueryChange = { query = it },
                    placeholder = look.search,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.mpx).focusRequester(searchFocus),
                )
                Spacer(Modifier.height(12.mpx))
                GuidePickBody(look, results, query, current, firstItemFocus, onPick)
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.mpx),
                    horizontalArrangement = Arrangement.spacedBy(12.mpx, Alignment.End),
                ) {
                    second?.let { (label, action) -> DialogButton(label, action) }
                    DialogButton(R.string.content_close, onDismiss, tinted = true)
                }
            }
        }
    }
}

private fun Modifier.askedFor(focus: FocusRequester, here: Boolean): Modifier =
    if (here) focusRequester(focus) else this

/** The list itself, or what stands in its place while it loads and when it is empty. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun GuidePickBody(
    look: PickLook,
    pick: GuidePick?,
    query: String,
    currentMatch: String?,
    firstFocus: FocusRequester,
    onPick: (String) -> Unit,
) {
    when {
        pick == null -> Box(Modifier.fillMaxWidth().height(120.mpx), contentAlignment = Alignment.Center) {
            OwnTVSpinner(sizeDp = 24)
        }
        pick.isEmpty -> Text(
            if (query.isBlank()) look.empty else look.nothing(query),
            style = stageText(EMPTY, PLAIN), color = StageColors.Muted,
            modifier = Modifier.padding(horizontal = 14.mpx, vertical = 12.mpx),
        )
        else -> GuidePickList(look, pick, whole = query.isBlank(), currentMatch, firstFocus, onPick)
    }
}

/**
 * Where the list and the letters beside it stand. ▶ goes from any row to its letter, a similar channel's being the one
 * its name begins with; the list follows the letter in focus, and ◀ or OK goes to the first channel of that letter.
 */
@Stable
private class LetterJump(
    val pick: GuidePick,
    headed: Boolean,
    private val list: LazyListState,
    val letters: LazyListState,
    private val scope: CoroutineScope,
) {
    /** The first channel of the alphabetical part, counted with the similar ones and the heading above it. */
    val start = pick.similar.size + if (headed) 1 else 0

    /** The row in focus, in the alphabetical part; -1 on a similar one. */
    var row by mutableIntStateOf(-1)

    /** Another letter was taken since ▶; until then ◀ goes back to the row ▶ was pressed on. */
    var moved = false

    /** The row and the letter focus is being sent to. */
    var landing by mutableIntStateOf(-1)
    var letter by mutableIntStateOf(pick.ownLetter)
    val rowFocus = FocusRequester()
    val letterFocus = FocusRequester()

    fun toLetters() = scope.launch {
        moved = false
        letter = if (row < 0) pick.ownLetter else pick.letters.indexOfLast { it.at <= row }.coerceAtLeast(0)
        letters.scrollToItem((letter - LETTERS_ABOVE).coerceAtLeast(0))
        letterFocus.land()
    }

    fun onLetter(index: Int) = scope.launch {
        moved = true
        letter = index
        list.scrollToItem(start + pick.letters[index].at)
    }

    fun toRows() = scope.launch {
        landing = pick.letters[letter].at
        list.scrollToItem(start + landing)
        rowFocus.land()
    }

    private suspend fun FocusRequester.land() {
        repeat(FOCUS_TRIES) {
            withFrameNanos { }
            if (runCatching { requestFocus() }.isSuccess) return
        }
    }

    private companion object {
        const val LETTERS_ABOVE = 4
    }
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun GuidePickList(
    look: PickLook,
    pick: GuidePick,
    whole: Boolean,
    currentMatch: String?,
    firstFocus: FocusRequester,
    onPick: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val lettersState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val headed = whole && pick.similar.isNotEmpty() && pick.others.isNotEmpty()
    val lettered = whole && pick.others.size > LETTERS_FROM && pick.letters.size > 1
    val jump = remember(pick, headed) { LetterJump(pick, headed, listState, lettersState, scope) }
    Row(Modifier.fillMaxWidth().height(LIST_HEIGHT.mpx)) {
        ListColumn(
            Modifier.weight(1f).fillMaxHeight().onPreviewKeyEvent { e ->
                val across = lettered && e.sideKey == Key.DirectionRight
                if (across && e.type == KeyEventType.KeyDown) jump.toLetters()
                across
            },
            state = listState,
        ) {
            itemsIndexed(pick.similar, key = { _, c -> "~" + c.epgChannelId }) { i, epg ->
                GuidePickRow(
                    look, epg, currentMatch, onPick,
                    Modifier.onFocusChanged { if (it.hasFocus) jump.row = -1 }
                        .askedFor(firstFocus, i == 0),
                )
            }
            if (headed) {
                item(key = "~") {
                    AllHeading(look.all)
                }
            }
            itemsIndexed(pick.others, key = { _, c -> c.epgChannelId }) { i, epg ->
                GuidePickRow(
                    look, epg, currentMatch, onPick,
                    Modifier.onFocusChanged { if (it.hasFocus) jump.row = i }
                        .askedFor(firstFocus, i == 0 && pick.similar.isEmpty())
                        .askedFor(jump.rowFocus, i == jump.landing),
                )
            }
        }
        if (lettered) {
            Spacer(Modifier.width(18.mpx))
            Letters(jump)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DialogButton(label: Int, onClick: () -> Unit, tinted: Boolean = false) =
    StageButton(stringResource(label), onClick = onClick, height = 56.mpx, textSize = BUTTON, tinted = tinted)

@Suppress("FunctionNaming")
@Composable
private fun AllHeading(text: String) = Text(
    text,
    style = stageText(HEADING, BOLD), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.sheetBleed().padding(horizontal = sheetRowInset(14.mpx)).padding(top = 14.mpx, bottom = 8.mpx),
)

@Suppress("FunctionNaming")
@Composable
private fun Letters(jump: LetterJump) {
    ListColumn(
        Modifier.width(LETTERS_WIDTH.mpx).fillMaxHeight().focusGroup().onPreviewKeyEvent { e ->
            val back = e.sideKey == Key.DirectionLeft && jump.moved
            if (back && e.type == KeyEventType.KeyDown) jump.toRows()
            back
        },
        state = jump.letters,
    ) {
        itemsIndexed(jump.pick.letters, key = { _, l -> l.text }) { i, letter ->
            StageSurface(
                onClick = { jump.letter = i; jump.toRows() },
                radius = StageRadii.Corner,
                modifier = Modifier.fillMaxWidth().height(44.mpx)
                    .onFocusChanged { if (it.hasFocus && jump.letter != i) jump.onLetter(i) }
                    .askedFor(jump.letterFocus, i == jump.letter),
                contentAlignment = Alignment.Center,
            ) { focused ->
                Text(
                    letter.text, style = stageText(LETTER, BOLD), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = when {
                        focused -> stageAccent.onAccent
                        i == jump.letter -> StageColors.Text
                        else -> StageColors.Muted
                    },
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun GuidePickRow(
    look: PickLook,
    epg: GuideCandidate,
    currentMatch: String?,
    onPick: (String) -> Unit,
    modifier: Modifier,
) {
    StageMenuItem(
        text = epg.displayName ?: epg.epgChannelId,
        value = look.line(epg),
        checked = epg.epgChannelId == currentMatch,
        onClick = { onPick(epg.epgChannelId) },
        // Its own logo, so the right one is picked by sight.
        leading = {
            ChannelLogoTile(
                logoUrl = look.logo(epg),
                modifier = Modifier.size(width = 56.mpx, height = 40.mpx),
            ) {
                OwnTVIcon(OwnTVIcon.LIVE_TV, tint = StageColors.Dim, modifier = Modifier.size(28.mpx))
            }
        },
        modifier = modifier,
    )
}
