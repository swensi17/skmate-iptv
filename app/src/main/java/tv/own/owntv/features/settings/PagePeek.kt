package tv.own.owntv.features.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.LocalListRoom
import tv.own.owntv.ui.stage.rememberListRoom
import tv.own.owntv.ui.theme.LocalInSettingsSheet
import tv.own.owntv.ui.theme.LocalStageAccentOverride
import tv.own.owntv.ui.theme.sheetAccent

/** The page is only looked at, beside the settings list: the same rows and values, out of reach of the cursor. */
internal val LocalPagePeek = staticCompositionLocalOf { false }

/** A page of Settings as it opens, standing still: its title and as many rows as the screen holds. */
@Suppress("FunctionNaming")
@Composable
internal fun PagePeek(title: String, rows: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().keepsFocusOut()) {
        PageHead(title, tools = null)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            CompositionLocalProvider(
                LocalStageAccentOverride provides sheetAccent,
                LocalInSettingsSheet provides true,
                LocalSettingsSide provides true,
                LocalListRoom provides rememberListRoom(maxHeight),
            ) {
                Column(
                    Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).padding(top = ListFoot),
                    content = rows,
                )
            }
        }
    }
}

/** Neither an arrow nor a page that asks for the focus itself brings the cursor here. */
private fun Modifier.keepsFocusOut(): Modifier =
    focusProperties { onEnter = { cancelFocusChange() } }.focusGroup().focusProperties { canFocus = false }
