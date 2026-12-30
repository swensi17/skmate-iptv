@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.mobile.kit.ChipMark
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileChipStrip
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileRisingWindow
import tv.own.owntv.features.mobile.kit.MobileSearchField
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.Neighbour
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.kit.SwipePages
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.theme.StageColors

/** The categories of a section: channels, films or series, and what a long touch on one may do. */
internal data class MobileCategories(
    val type: MediaType,
    val items: List<LiveRailItem>,
    val counts: Map<LiveKey, Int>,
    val selected: LiveKey,
    @param:StringRes val allLabel: Int,
    /** The way to the page where they are shown and hidden. */
    val manage: () -> Unit,
)

/** The categories as this phone shows them, and the way out of the chosen one once it is gone from them. */
@Composable
internal fun shownCategories(
    type: MediaType,
    rail: List<LiveRailItem>,
    counts: Map<LiveKey, Int>,
    selected: LiveKey,
    @StringRes allLabel: Int,
    onManage: () -> Unit,
    onSelect: (LiveKey) -> Unit,
): MobileCategories {
    val look = tagLook()
    val items = remember(rail, look) { look.arrange(rail) }
    LeaveHiddenGroup(items, selected, onSelect)
    return MobileCategories(type, items, counts, selected, allLabel, onManage)
}

/** The colour of each category that was given one, the playlist's and the fixed ones alike. */
@Composable
private fun categoryColors(type: MediaType): Map<LiveKey, String> {
    val vm: GroupsViewModel = koinViewModel()
    val groups by remember(type) { vm.colors(type) }.collectAsStateWithLifecycle(emptyMap())
    return groups + tagLook().colors
}

/** The menu of a category. What takes its place is on screen before it goes, so the list never jumps to its top. */
@Composable
private fun CategoryMenu(item: LiveRailItem, categories: MobileCategories, onSelect: (LiveKey) -> Unit, onManage: () -> Unit, onDismiss: () -> Unit) {
    val name = item.displayLabel(categories.allLabel)
    fun leave() {
        if (item.key == categories.selected) instead(categories.items, categories.items.filter { it.key != item.key }, item.key)?.let(onSelect)
    }
    if (item.key.isFixed) FixedTagMenu(item.key, name, categories.items.map { it.key }, onDismiss, ::leave, onManage)
    else GroupMenu(GroupRef.InList(categories.type, item.key), name, onDismiss, ::leave, onManage)
}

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
    var held by remember { mutableStateOf<LiveRailItem?>(null) }
    val look = tagLook()
    val colors = categoryColors(categories.type)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MobileIconButton(OwnTVIcon.LIST, stringResource(R.string.content_category_browser_title), { all = true }, Modifier.padding(start = 4.dp))
        MobileChipStrip(
            categories.items, categories.items.indexOfFirst { it.key == categories.selected }, { it.displayLabel(categories.allLabel) }, { onSelect(it.key) },
            Modifier.weight(1f), PaddingValues(start = 4.dp, end = 16.dp), onHold = { held = it },
            look = look.chip, mark = { tagMark(it.key, look, colors[it.key]) },
        ) { it.key.toString() }
    }
    if (all) {
        MobileRisingWindow(stringResource(R.string.content_category_browser_title), { all = false }, widest = RowsWidth) { close ->
            MobileCategoryList(categories, onSelect = { key -> close { onSelect(key) } }, Modifier.fillMaxSize(), onLeave = onSelect) { close(categories.manage) }
        }
    }
    held?.let { CategoryMenu(it, categories, onSelect, categories.manage) { held = null } }
}

/** What stands on the tag of [key] by [look]: its colour, and the sign of the two lists that are the viewer's own. */
internal fun tagMark(key: LiveKey, look: TagLook, color: String?): ChipMark? {
    val icon = when (key) {
        LiveKey.Favorites -> OwnTVIcon.FAVORITE
        LiveKey.History -> OwnTVIcon.HISTORY
        else -> null
    }?.takeIf { look.icons }
    val own = tagColor(color)
    return if (icon == null && own == null) null else ChipMark(own, icon)
}

/**
 * Every category with its count, and a search over their names: a playlist can have hundreds. [onManage] opens the page
 * that hides them; [onLeave] moves on from a category that was hidden here, without closing anything.
 */
@Composable
internal fun MobileCategoryList(
    categories: MobileCategories,
    onSelect: (LiveKey) -> Unit,
    modifier: Modifier = Modifier,
    onLeave: (LiveKey) -> Unit = onSelect,
    onManage: () -> Unit = categories.manage,
) {
    var held by remember { mutableStateOf<LiveRailItem?>(null) }
    var query by remember { mutableStateOf("") }
    val labelled = categories.items.map { it to it.displayLabel(categories.allLabel) }
    val shown = if (query.isBlank()) labelled else labelled.filter { it.second.contains(query.trim(), ignoreCase = true) }
    val colors = categoryColors(categories.type)
    val start = remember { categories.items.indexOfFirst { it.key == categories.selected }.coerceAtLeast(0) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            MobileSearchField(query, { query = it }, Modifier.weight(1f), hint = stringResource(R.string.content_search_categories))
            MobileIconButton(OwnTVIcon.EYE_OFF, stringResource(R.string.content_live_groups), onManage)
        }
        MobileList(state = rememberLazyListState((start - 2).coerceAtLeast(0)), contentPadding = PaddingValues(8.dp)) {
            items(shown, key = { it.first.key.toString() }) { (item, label) ->
                CategoryRow(label, item.providerName, categories.counts[item.key], item.key == categories.selected, colors[item.key], onHold = { held = item }) { onSelect(item.key) }
            }
        }
    }
    held?.let { CategoryMenu(it, categories, onLeave, onManage) { held = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryRow(label: String, provider: String?, count: Int?, selected: Boolean, color: String?, onHold: () -> Unit, onClick: () -> Unit) {
    val accent = mobileAccent
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .then(if (selected) Modifier.background(accent.copy(alpha = 0.14f)) else Modifier)
            .combinedClickable(onLongClick = onHold, onClick = felt(action = onClick)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) ColorDot(color, Modifier.padding(end = 12.dp))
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
