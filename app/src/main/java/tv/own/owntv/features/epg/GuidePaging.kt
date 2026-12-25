package tv.own.owntv.features.epg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.ChNavLimits
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.PageView
import tv.own.owntv.ui.components.PagedList
import tv.own.owntv.ui.components.chNavPaging

/** CH+/CH− page through the guide's channels, with the same step as the channel lists. */
@Composable
internal fun Modifier.guidePaging(
    focused: () -> Boolean,
    lastIndex: () -> Int,
    current: () -> Int,
    view: () -> PageView,
    onJump: (Int) -> Unit,
): Modifier {
    val prefs: SettingsRepository = koinInject()
    val paging by prefs.chNavEnabled.collectAsStateWithLifecycle(true)
    val up by prefs.chNavUpSkip.collectAsStateWithLifecycle(ChNavLimits.PAGE)
    val down by prefs.chNavDownSkip.collectAsStateWithLifecycle(ChNavLimits.PAGE)
    return chNavPaging(
        enabled = paging,
        upSkip = up,
        downSkip = down,
        list = PagedList(
            isFocused = focused,
            lastIndex = lastIndex,
            current = current,
            onJump = onJump,
            view = view,
        ),
    )
}
