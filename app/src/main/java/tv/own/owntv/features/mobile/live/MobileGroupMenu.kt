@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

private const val GONE_MS = 600L

private enum class MenuStep { ROWS, NAME, COLOR }

/** Which sheet of a menu is open: the next one comes only when the one before has slid away. */
private class MenuSteps(private val onDismiss: () -> Unit) {
    var at by mutableStateOf(MenuStep.ROWS)
        private set
    private var next: MenuStep? = null

    fun go(to: MenuStep, close: (() -> Unit) -> Unit) {
        next = to
        close {}
    }

    fun left() {
        val to = next
        next = null
        if (to == null) onDismiss() else at = to
    }
}

/**
 * A long touch on a group: its name, colour and place, and whether it is seen. [onHide] comes just before it goes out
 * of the list; [onManage] is the way to the page of all of them, null on that page itself.
 */
@Composable
internal fun GroupMenu(ref: GroupRef, name: String, onDismiss: () -> Unit, onHide: () -> Unit = {}, onManage: (() -> Unit)? = null) {
    val vm: GroupsViewModel = koinViewModel()
    val state by remember(ref) { vm.state(ref) }.collectAsStateWithLifecycle(null)
    val steps = remember { MenuSteps(onDismiss) }
    val group = state
    when (steps.at) {
        MenuStep.ROWS -> MobileListSheet(group?.let { it.ownName ?: it.name } ?: name, steps::left) { close ->
            if (group != null) groupRows(vm, ref, group, onHide, steps, close)
            if (onManage != null) item { MobileRow(stringResource(R.string.content_live_groups), { close(onManage) }, icon = OwnTVIcon.LIST) }
        }
        MenuStep.NAME -> RenameSheet(group?.ownName ?: group?.name ?: name, { vm.rename(ref, it) }, steps::left)
        MenuStep.COLOR -> ColorSheet(group?.color, stringResource(R.string.settings_subtitle_background_none), { vm.paint(ref, it) }, steps::left)
    }
}

private fun LazyListScope.groupRows(vm: GroupsViewModel, ref: GroupRef, group: GroupState, onHide: () -> Unit, steps: MenuSteps, close: (() -> Unit) -> Unit) {
    item { MobileRow(stringResource(R.string.content_rename), { steps.go(MenuStep.NAME, close) }, icon = OwnTVIcon.PENCIL) }
    item {
        val hidden = stringResource(R.string.settings_customize_hidden)
        val back = stringResource(R.string.tel_undo)
        MobileRow(
            stringResource(if (group.shown) R.string.mobile_group_hide else R.string.common_show),
            {
                close {
                    if (group.shown) {
                        onHide()
                        vm.hide(ref) { undo -> saidHidden(hidden, group.ownName ?: group.name, back, undo) }
                    } else {
                        vm.setShown(ref, true)
                    }
                }
            },
            icon = OwnTVIcon.EYE_OFF,
        )
    }
    moveRows(group.up, group.down) { vm.move(ref, it) }
    item { ColorRow(group.color) { steps.go(MenuStep.COLOR, close) } }
    if (!group.kids) {
        item {
            AdultGroupRow(group.adult) { adult ->
                close {
                    if (adult && AdultLock.locked.value) onHide()
                    vm.setAdult(ref, adult)
                }
            }
        }
    }
    if (group.changed) {
        item { MobileRow(stringResource(R.string.tel_group_restore), { close { vm.reset(ref) } }, icon = OwnTVIcon.REFRESH, touch = MobileHaptics.DONE) }
    }
}

/** The menu stays: a group is often moved by more than one place. */
private fun LazyListScope.moveRows(up: Boolean, down: Boolean, onMove: (up: Boolean) -> Unit) {
    if (up) item(key = "up") { MobileRow(stringResource(R.string.settings_row_menu_move_up), { onMove(true) }, icon = OwnTVIcon.CHEVRON_UP) }
    if (down) item(key = "down") { MobileRow(stringResource(R.string.settings_row_menu_move_down), { onMove(false) }, icon = OwnTVIcon.CHEVRON_DOWN) }
}

@Composable
private fun ColorRow(color: String?, onClick: () -> Unit) =
    MobileRow(stringResource(R.string.settings_subtitle_color_short), onClick, icon = OwnTVIcon.PALETTE) { if (color != null) ColorDot(color) }

/** The mark is kept with the lock off too; the row then says that nothing is hidden by it yet. */
@Composable
private fun AdultGroupRow(adult: Boolean, onChange: (Boolean) -> Unit) = MobileRow(
    stringResource(R.string.tel_group_adult), { onChange(!adult) }, icon = OwnTVIcon.WARNING,
    line = if (adult && !AdultLock.isEnabled) stringResource(R.string.tel_group_adult_off) else null,
    touch = if (adult) MobileHaptics.OFF else MobileHaptics.ON,
) { MobileSwitch(adult) }

/** The same for a tag that is not a playlist's: it keeps its name. [seen] are the ones it can be moved among. */
@Composable
internal fun FixedTagMenu(key: LiveKey, name: String, seen: List<LiveKey>, onDismiss: () -> Unit, onHide: () -> Unit = {}, onManage: (() -> Unit)? = null) {
    val look = tagLook()
    val steps = remember { MenuSteps(onDismiss) }
    if (steps.at == MenuStep.COLOR) {
        ColorSheet(look.colors[key], stringResource(R.string.settings_subtitle_background_none), { TagPrefs.set(look.painted(key, it)) }, steps::left)
        return
    }
    MobileListSheet(name, steps::left) { close ->
        if (key != LiveKey.All) {
            val hidden = key in look.hidden
            item {
                MobileRow(
                    stringResource(if (hidden) R.string.common_show else R.string.common_hide),
                    {
                        close {
                            if (!hidden) onHide()
                            TagPrefs.set(look.copy(hidden = if (hidden) look.hidden - key else look.hidden + key))
                        }
                    },
                    icon = OwnTVIcon.EYE_OFF,
                )
            }
        }
        moveRows(look.beside(key, up = true, seen) != null, look.beside(key, up = false, seen) != null) { TagPrefs.set(look.moved(key, it, seen)) }
        item { ColorRow(look.colors[key]) { steps.go(MenuStep.COLOR, close) } }
        if (onManage != null) item { MobileRow(stringResource(R.string.content_live_groups), { close(onManage) }, icon = OwnTVIcon.LIST) }
    }
}

@Composable
private fun RenameSheet(name: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf(name) }
    MobileSheet(stringResource(R.string.content_rename), onDismiss) { close ->
        MobileScroll(Modifier.weight(1f, fill = false)) {
            MobileField(stringResource(R.string.tel_group_name), typed, { typed = it }, Modifier.padding(horizontal = 16.dp), last = true, first = true)
        }
        MobileButton(stringResource(R.string.common_save), { close { if (typed != name) onSave(typed) } }, Modifier.fillMaxWidth().padding(16.dp))
    }
}

/** The palette, with [none] as the way back to no colour of its own. */
@Composable
internal fun ColorSheet(color: String?, none: String, onPick: (String?) -> Unit, onDismiss: () -> Unit) = MobileChoiceSheet(
    stringResource(R.string.settings_subtitle_color_short),
    listOf<Pair<String?, String>>(null to none) + TagColor.entries.map { it.hex to stringResource(it.label) },
    color, onPick, onDismiss, mark = { ColorDot(it, Modifier.padding(end = 14.dp)) },
)

@Composable
internal fun ColorDot(color: String?, modifier: Modifier = Modifier) {
    val fill = tagColor(color)
    Box(modifier.size(22.dp).then(if (fill == null) Modifier.border(1.5.dp, StageColors.Muted, CircleShape) else Modifier.background(fill, CircleShape)))
}

/**
 * The group on screen has left the list, here or on the page of groups: the next one takes its place, or the one
 * over it. [rail] is the list as it is shown.
 */
@Composable
internal fun LeaveHiddenGroup(rail: List<LiveRailItem>, selected: LiveKey, onSelect: (LiveKey) -> Unit) {
    val last = remember { arrayOf(rail) }
    LaunchedEffect(rail, selected) {
        if (rail.any { it.key == selected }) last[0] = rail
        val next = instead(last[0], rail, selected) ?: return@LaunchedEffect
        // A refresh of the playlist takes its groups off for a moment too.
        delay(GONE_MS)
        onSelect(next)
    }
}
