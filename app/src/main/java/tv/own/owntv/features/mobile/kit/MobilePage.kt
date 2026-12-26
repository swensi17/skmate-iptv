@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** The bar at the top of a page: the way back, its name with the section it belongs to [over] it, and what can be done on it. */
@Composable
internal fun MobileTopBar(title: String, modifier: Modifier = Modifier, over: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) MobileIconButton(OwnTVIcon.BACK, stringResource(R.string.common_back), onBack, mirrored = true)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            if (over != null) MobileFitText(over, MobileType.Line, StageColors.Muted, least = 11.sp)
            MobileFitText(title, if (onBack == null) MobileType.Title else MobileType.Heading, StageColors.Text, least = 13.sp)
        }
        actions()
    }
}

/**
 * A page of its own over the whole window, clear of the system bars, the camera hole and the keyboard. A swipe
 * takes it off unless [swipes] is false; without [slides] Back only changes what is on it.
 */
@Composable
internal fun MobileFullPage(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    swipes: Boolean = true,
    slides: Boolean = true,
    over: String? = null,
    content: @Composable () -> Unit,
) = SwipeBack(swipes, slides, onBack) { back ->
    Column(
        Modifier.fillMaxSize().background(LocalStagePalette.current.page).swallowTouches()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        MobileTopBar(title, over = over, onBack = back, actions = actions)
        // Its own page: the list it was opened from has no say in it.
        Box(Modifier.weight(1f)) { CompositionLocalProvider(LocalRowsArea provides null, content = content) }
    }
}
