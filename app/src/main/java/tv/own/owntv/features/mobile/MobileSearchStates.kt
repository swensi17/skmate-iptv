@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.ChipMark
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileArtwork
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.live.ListPrefs
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

private val WidestArt = 176.dp
private val LeastArt = 72.dp
private const val ART_SHARE = 0.42f

/** The drawing takes its part of what the keyboard leaves, and where that is too little it stays away. */
internal fun artSize(room: Dp): Dp? = (room * ART_SHARE).coerceAtMost(WidestArt).takeIf { it >= LeastArt }

/** Nothing typed yet: what was looked for before, and what can be found here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchStart(recent: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val room = maxHeight
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.search_recent), Modifier.weight(1f), style = MobileType.Button, color = StageColors.Muted)
                MobileIconButton(OwnTVIcon.TRASH, stringResource(R.string.search_clear_recent), onClear, tint = StageColors.Muted)
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recent.take(SearchViewModel.RECENT_SHOWN).forEach { term ->
                    MobileChip(term, selected = false, { onPick(term) }, mark = ChipMark(icon = OwnTVIcon.HISTORY))
                }
            }
        }
        Said(stringResource(R.string.tel_search_start), room, Modifier.padding(top = if (recent.isEmpty()) room * TOP_SHARE else 20.dp))
    }
}

@Composable
internal fun SearchNothing(query: String) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val room = maxHeight
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Said(stringResource(R.string.search_nothing_found, query), room, Modifier.padding(top = room * TOP_SHARE))
    }
}

private const val TOP_SHARE = 0.1f

@Composable
private fun Said(text: String, room: Dp, modifier: Modifier) = Column(modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    artSize(room)?.let { MobileArtwork(MobileArt.SEARCH, it) }
    Text(text, Modifier.padding(top = 12.dp).widthIn(max = 420.dp), style = MobileType.Body, color = StageColors.Muted, textAlign = TextAlign.Center)
}

private const val PULSE_MS = 850
private const val PULSE_LOW = 0.45f
private const val WAIT_ROWS = 12
private const val LONG_LINE = 0.62f
private const val SHORT_LINE = 0.4f
private const val LINE_STEP = 0.08f
private const val LINES = 3

/** Shares of one slow breath, still where nothing moves. */
@Composable
private fun rememberBreath(): State<Float> {
    if (!MotionPrefs.active) return remember { mutableFloatStateOf(1f) }
    return rememberInfiniteTransition(label = "wait").animateFloat(
        1f, PULSE_LOW, infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
    )
}

/** Looking: the rows to come are there already, without their names. */
@Composable
internal fun SearchWait() {
    val breath by rememberBreath()
    Column(Modifier.fillMaxSize().clipToBounds()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnTVIcon(OwnTVIcon.SEARCH, StageColors.Muted, Modifier.padding(end = 10.dp).size(18.dp).graphicsLayer { alpha = breath })
            Text(stringResource(R.string.tel_search_busy), style = MobileType.Line, color = StageColors.Muted)
        }
        Column(Modifier.weight(1f).graphicsLayer { alpha = breath }) { repeat(WAIT_ROWS) { WaitingRow(it % LINES) } }
    }
}

@Composable
private fun WaitingRow(at: Int) {
    val ink = StageColors.Ink.copy(alpha = 0.08f)
    Row(Modifier.fillMaxWidth().heightIn(min = ListPrefs.size.height).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(ListPrefs.size.logoWidth, ListPrefs.size.logoHeight).background(ink, RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.fillMaxWidth(LONG_LINE - at * LINE_STEP).height(13.dp).background(ink, CircleShape))
            Box(Modifier.fillMaxWidth(SHORT_LINE + at * LINE_STEP).height(10.dp).background(ink, CircleShape))
        }
    }
}

/** The list is being read, not typed for: the keyboard makes room. */
@Composable
internal fun KeyboardAway(state: LazyListState) {
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress) keyboard?.hide() }
}
