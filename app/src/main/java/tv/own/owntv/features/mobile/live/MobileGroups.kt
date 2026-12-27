@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSearchField
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.start.PinSheet
import tv.own.owntv.ui.components.OwnTVIcon

private const val GONE_MS = 600L

/** What a section lets its groups do: be hidden one by one, or on a page with all of them. */
internal class GroupActions(val hide: (LiveKey) -> Unit, val manage: () -> Unit)

/** A long touch on a group. The lists that are not the playlist's stay, as on the TV, and have only the page. */
@Composable
internal fun GroupMenu(name: String, group: LiveKey, actions: GroupActions, onDismiss: () -> Unit) = MobileListSheet(name, onDismiss) { close ->
    if (group is LiveKey.Folder || group is LiveKey.Custom) {
        item { MobileRow(stringResource(R.string.mobile_group_hide), { close { actions.hide(group) } }, icon = OwnTVIcon.EYE_OFF) }
    }
    item { MobileRow(stringResource(R.string.content_live_groups), { close(actions.manage) }, icon = OwnTVIcon.LIST) }
}

/** The group on screen was hidden, here or on the page of groups: all of the section takes its place. */
@Composable
internal fun LeaveHiddenGroup(rail: List<LiveRailItem>, selected: LiveKey, onSelect: (LiveKey) -> Unit) {
    var seen by remember { mutableStateOf<LiveKey?>(null) }
    LaunchedEffect(rail, selected) {
        if (rail.any { it.key == selected }) seen = selected
        val next = instead(rail, selected)
        if (next == null || seen != selected) return@LaunchedEffect
        // A refresh of the playlist takes its groups off for a moment too.
        delay(GONE_MS)
        onSelect(next)
    }
}

private val Sections = listOf(MediaType.LIVE to R.string.search_channels, MediaType.MOVIE to R.string.common_nav_movies, MediaType.SERIES to R.string.common_nav_series)

/** Every group of a playlist ([playlist] null: of all on screen) with a switch, under the same lock as on the TV. */
@Composable
internal fun MobileGroups(playlist: Long?, name: String?, start: MediaType, onBack: () -> Unit) {
    val vm: GroupsViewModel = koinViewModel()
    val lock by vm.lock.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    MobileFullPage(name ?: stringResource(R.string.content_live_groups), onBack, widest = RowsWidth) {
        val pin = lock.pin
        when {
            !lock.loaded -> MobileLoading()
            pin == null || open -> Groups(vm, playlist, start)
            else -> PinSheet(
                stringResource(R.string.settings_customize_enter_pin), if (wrong) stringResource(R.string.settings_customize_wrong_pin) else null,
                onSubmit = { if (it == pin) open = true else wrong = true }, onDismiss = onBack,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Groups(vm: GroupsViewModel, playlist: Long?, start: MediaType) {
    var type by rememberSaveable { mutableStateOf(start) }
    var query by rememberSaveable { mutableStateOf("") }
    val rows by vm.rows.collectAsStateWithLifecycle()
    LaunchedEffect(playlist, type) { vm.show(playlist, type) }
    val found = rows?.filter { it.name.contains(query.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            Sections.forEach { (section, label) -> MobileChip(stringResource(label), section == type, { type = section }) }
        }
        MobileSearchField(query, { query = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), hint = stringResource(R.string.content_search_categories))
        when {
            found == null -> MobileLoading()
            found.isEmpty() -> MobileEmpty(emptyGroups(type, query), if (query.isBlank()) MobileArt.CHANNELS else MobileArt.SEARCH)
            else -> GroupList(found, vm)
        }
    }
}

@Composable
private fun emptyGroups(type: MediaType, query: String): String = when {
    query.isNotBlank() -> stringResource(R.string.search_nothing_found, query)
    type == MediaType.MOVIE -> stringResource(R.string.content_no_movies_here)
    type == MediaType.SERIES -> stringResource(R.string.content_no_series_here)
    else -> stringResource(R.string.content_no_channels_here)
}

/** The first row turns all of the ones under it: the whole section, or what the search has found. */
@Composable
private fun GroupList(rows: List<GroupRow>, vm: GroupsViewModel) = MobileList(contentPadding = PaddingValues(bottom = 8.dp)) {
    val any = rows.any { it.shown }
    item(key = "all") {
        MobileRow(
            stringResource(if (any) R.string.mobile_groups_hide_all else R.string.mobile_groups_show_all), { vm.set(rows, !any) },
            icon = if (any) OwnTVIcon.EYE_OFF else OwnTVIcon.CHECK,
        )
    }
    items(rows, key = { it.key }) { row ->
        MobileRow(row.name, { vm.set(listOf(row), !row.shown) }, line = row.playlist, touch = if (row.shown) MobileHaptics.OFF else MobileHaptics.ON) { MobileSwitch(row.shown) }
    }
}
