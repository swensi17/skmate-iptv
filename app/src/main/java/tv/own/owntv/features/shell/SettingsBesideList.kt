package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import tv.own.owntv.features.more.SettingsPlace
import tv.own.owntv.features.more.startOfLine
import tv.own.owntv.features.settings.LocalSettingsColumn
import tv.own.owntv.features.shell.components.LocalSectionPage
import tv.own.owntv.features.shell.components.SettingsStart

/**
 * A page of Settings with the settings list on its left. A line touched there opens at once ([onStart]); one that is
 * More's own brings the list back with the cursor on it ([onList]).
 */
@Suppress("FunctionNaming")
@Composable
internal fun SettingsBesideList(onStart: (SettingsStart) -> Unit, onList: () -> Unit, page: @Composable () -> Unit) {
    val pick: (Int) -> Unit = { line ->
        val start = startOfLine(line)
        if (start != null) {
            onStart(start)
        } else {
            SettingsPlace.line = line
            onList()
        }
    }
    CompositionLocalProvider(LocalSettingsColumn provides pick, content = page)
}

/** The settings list with [page] beside it: the page of the section the cursor is on. */
@Suppress("FunctionNaming")
@Composable
internal fun MoreWithPages(page: @Composable (group: Int) -> Unit, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSectionPage provides page, content = content)
}
