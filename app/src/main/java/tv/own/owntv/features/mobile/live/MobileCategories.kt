@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.collectLatest
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileSearchField
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.Neighbour
import tv.own.owntv.features.mobile.kit.SwipePages
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.theme.StageColors

/** The categories of a section: channels, films or series. */
internal data class MobileCategories(
    val items: List<LiveRailItem>,
    val counts: Map<LiveKey, Int>,
    val selected: LiveKey,
    @param:StringRes val allLabel: Int,
)

private const val WIDEST = 1.4f

/** The column of categories beside a list; it grows with the system font. */
internal val categoriesWidth: Dp
    @Composable
    @ReadOnlyComposable
    get() = 260.dp * LocalDensity.current.fontScale.coerceIn(1f, WIDEST)

/** The list of the chosen category: a swipe goes to the category beside it, and past the last one to the next section. */
@Composable
internal fun CategoryPages(categories: MobileCategories, onSelect: (LiveKey) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val edges = LocalSwipeEdges.current
    val index = categories.items.indexOfFirst { it.key == categories.selected }
    val before = categories.items.getOrNull(index - 1)
    val after = if (index >= 0) categories.items.getOrNull(index + 1) else null
    SwipePages(
        before?.let { Neighbour(it.displayLabel(categories.allLabel)) { onSelect(it.key) } } ?: edges.before,
        after?.let { Neighbour(it.displayLabel(categories.allLabel)) { onSelect(it.key) } } ?: edges.after,
        modifier, content = content,
    )
}

/** The strip of categories over a list; its first button opens all of them with a search. */
@Composable
internal fun MobileCategoryStrip(categories: MobileCategories, onSelect: (LiveKey) -> Unit, modifier: Modifier = Modifier) {
    var all by remember { mutableStateOf(false) }
    val row = rememberLazyListState()
    val index = categories.items.indexOfFirst { it.key == categories.selected }
    // Also when the width changes: a turned phone must not leave the chosen category out of sight.
    LaunchedEffect(index) {
        if (index >= 0) snapshotFlow { row.layoutInfo.viewportSize.width }.collectLatest { if (it > 0) row.animateScrollToItem(index) }
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MobileIconButton(OwnTVIcon.LIST, stringResource(R.string.content_category_browser_title), { all = true }, Modifier.padding(start = 4.dp))
        MobileStrip(
            state = row, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 4.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(categories.items, key = { it.key.toString() }) { item ->
                MobileChip(item.displayLabel(categories.allLabel), item.key == categories.selected, { onSelect(item.key) })
            }
        }
        // A chip that does not fit is not drawn, so something has to say that there are more.
        Box(Modifier.padding(end = 6.dp).size(18.dp)) { if (row.canScrollForward) MobileChevron() }
    }
    if (all) {
        MobileSheet(stringResource(R.string.content_category_browser_title), { all = false }) { close ->
            MobileCategoryList(categories, onSelect = { key -> close { onSelect(key) } }, Modifier.weight(1f, fill = false))
        }
    }
}

/** Every category with its count, and a search over their names: a playlist can have hundreds. */
@Composable
internal fun MobileCategoryList(categories: MobileCategories, onSelect: (LiveKey) -> Unit, modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    val labelled = categories.items.map { it to it.displayLabel(categories.allLabel) }
    val shown = if (query.isBlank()) labelled else labelled.filter { it.second.contains(query.trim(), ignoreCase = true) }
    val start = remember { categories.items.indexOfFirst { it.key == categories.selected }.coerceAtLeast(0) }
    Column(modifier.fillMaxWidth()) {
        MobileSearchField(
            query, { query = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            hint = stringResource(R.string.content_search_categories),
        )
        MobileList(state = rememberLazyListState((start - 2).coerceAtLeast(0)), contentPadding = PaddingValues(8.dp)) {
            items(shown, key = { it.first.key.toString() }) { (item, label) ->
                CategoryRow(label, item.providerName, categories.counts[item.key], item.key == categories.selected) { onSelect(item.key) }
            }
        }
    }
}

@Composable
private fun CategoryRow(label: String, provider: String?, count: Int?, selected: Boolean, onClick: () -> Unit) {
    val accent = mobileAccent
    Row(
        Modifier.wholeRow().fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .then(if (selected) Modifier.background(accent.copy(alpha = 0.14f)) else Modifier)
            .clickable(onClick = felt(action = onClick)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label, style = MobileType.Body, color = if (selected) accent else StageColors.Text,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            if (provider != null) {
                Text(provider, style = MobileType.Label, color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (count != null) {
            Text(localizedInteger(count), style = MobileType.Line, color = StageColors.Dim, modifier = Modifier.padding(start = 12.dp))
        }
    }
}
