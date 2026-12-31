package tv.own.owntv.features.settings

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import tv.own.owntv.R
import tv.own.owntv.features.live.tableRule
import tv.own.owntv.features.more.FIRST_GROUP_LINE
import tv.own.owntv.features.more.GroupLineFace
import tv.own.owntv.features.more.SettingsLines
import tv.own.owntv.features.more.SettingsPlace
import tv.own.owntv.features.shell.ReadingSide
import tv.own.owntv.features.shell.towardsMenu
import tv.own.owntv.ui.stage.FocusBarShape
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.LocalListRoom
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.rememberListRoom
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

/*
 * Settings in two columns: the list of sections stands on the left all the while, and on the right is the section the
 * cursor is on, or the page that is open. On a screen too narrow for both, and in the light look, there is one column
 * in the middle.
 */

/** Where a settings page starts: the open side menu (84) does not cover it. */
internal val SettingsPageStart = PAGE_START.mpx
internal val SectionsWidth = SECTIONS_WIDTH.mpx
private val ColumnsGap = COLUMNS_GAP.mpx

/** Where the right column starts. */
internal val BesideStart = SettingsPageStart + SectionsWidth + ColumnsGap
private val BesideEnd = BESIDE_END.mpx
private val LeastBeside = LEAST_BESIDE.mpx
private val PageColumn = PAGE_COLUMN.mpx

/** Both columns fit a screen [screenW] wide with the right one still wide enough for its rows. */
internal fun fitsTwoColumns(screenW: Dp): Boolean = screenW - BesideStart - BesideEnd >= LeastBeside

/**
 * Two columns are drawn: they fit, and the look is the full one. On two small cores the rows on the right made every
 * step down the list cost three times as much, so the light look keeps the list alone.
 */
internal fun showsTwoColumns(screenW: Dp): Boolean = !DevicePerf.lite && fitsTwoColumns(screenW)

/** How wide the right column is on a screen [screenW] wide. */
internal fun besideWidth(screenW: Dp): Dp = minOf(PageColumn, screenW - BesideStart - BesideEnd).coerceAtLeast(0.mpx)

/** How wide a page's only column is on a screen [screenW] wide: never past its far edge. */
internal fun settingsPageWidth(screenW: Dp, wide: Boolean): Dp {
    val wanted = if (wide) screenW - SettingsPageStart * 2 else PageColumn
    return minOf(wanted, screenW - SettingsPageStart).coerceAtLeast(0.mpx)
}

/** Where that only column starts: in the middle, clear of the menu. */
internal fun settingsPageStart(screenW: Dp, wide: Boolean): Dp =
    maxOf(SettingsPageStart, (screenW - settingsPageWidth(screenW, wide)) / 2)

/** Opens a line of the settings list from its left column; null where a page stands on its own (the setup steps). */
internal val LocalSettingsColumn = staticCompositionLocalOf<((Int) -> Unit)?> { null }

/** The row the left column starts with and how much of it is above the edge: where the list was, [line] in sight. */
internal fun sectionsFrom(scroll: Int, line: Int, row: Int, window: Int): Pair<Int, Int> {
    if (row <= 0) return 0 to 0
    val first = scroll / row
    val seen = (window / row).coerceAtLeast(1)
    val inSight = line * row >= scroll && (line + 1) * row <= scroll + seen * row
    return if (inSight) first to scroll % row else (line - seen / 2).coerceAtLeast(0) to 0
}

/**
 * The left column beside an open page: the sections, the open one marked. The remote does not enter it (◀ goes back to
 * the list itself), a mouse or a finger opens a line at once.
 */
@Suppress("FunctionNaming")
@Composable
internal fun SettingsSections(onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val line = SettingsPlace.line ?: FIRST_GROUP_LINE
    val panel = LocalSettingsPanel.current
    Column(modifier.width(SectionsWidth).fillMaxHeight()) {
        PageHead(stringResource(R.string.common_nav_settings), tools = null)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalListRoom provides rememberListRoom(maxHeight)) {
                val rowH = fittedRow(SECTION_ROW.mpx)
                val from = with(LocalDensity.current) {
                    val window = (maxHeight - ListFoot * 2).roundToPx()
                    remember { sectionsFrom(SettingsPlace.scroll, line, rowH.roundToPx(), window) }
                }
                ListColumn(
                    Modifier.fillMaxSize(),
                    state = rememberLazyListState(from.first, from.second),
                    contentPadding = PaddingValues(vertical = ListFoot),
                ) {
                    itemsIndexed(SettingsLines) { i, item ->
                        val touch = remember { MutableInteractionSource() }
                        val marked = Modifier.background(StageColors.Text.copy(alpha = OPEN_INK), FocusBarShape)
                        Box(
                            Modifier.fillMaxWidth().height(rowH).tableRule()
                                .then(if (i == line) marked else Modifier)
                                .focusProperties { canFocus = false }
                                .clickable(touch, indication = null, role = Role.Button) {
                                    // A row's choices open on the page go with it.
                                    panel?.editor?.onDismiss?.invoke()
                                    onPick(i)
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) { GroupLineFace(item.icon, stringResource(item.title), item.mark, focused = i == line) }
                    }
                }
            }
        }
    }
}

/**
 * ◀ on a page beside the list: to what stands left of the cursor on the page itself, else one step Back. Held, it stops
 * there and does not run on into the side menu.
 */
@Composable
internal fun Modifier.goesBackSideways(): Modifier {
    val focus = LocalFocusManager.current
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    return onKeyEvent { e ->
        if (!e.towardsMenu) return@onKeyEvent false
        val side = if (ReadingSide.fromRight) FocusDirection.Right else FocusDirection.Left
        if (!focus.moveFocus(side) && e.nativeKeyEvent.repeatCount == 0) back?.onBackPressed()
        true
    }
}

/** Focus does not leave sideways by itself: [goesBackSideways] decides. */
internal fun Modifier.keepsSideways(): Modifier = focusProperties {
    onExit = {
        if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
            cancelFocusChange()
        }
    }
}

/** The height of a section's line. */
internal const val SECTION_ROW = 80
private const val OPEN_INK = 0.07f

private const val PAGE_START = 128
private const val SECTIONS_WIDTH = 560
private const val COLUMNS_GAP = 72
private const val BESIDE_END = 64
private const val LEAST_BESIDE = 640
private const val PAGE_COLUMN = 1040
