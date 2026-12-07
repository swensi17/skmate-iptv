package tv.own.owntv.features.epg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.ChNavLimits
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.chNavPaging

/** CH+/CH− page through the guide's channels, with the same step as the channel lists. */
@Composable
internal fun Modifier.guidePaging(
    focused: () -> Boolean,
    lastIndex: () -> Int,
    current: () -> Int,
    onJump: (Int) -> Unit,
): Modifier {
    val prefs: SettingsRepository = koinInject()
    val paging by prefs.chNavEnabled.collectAsStateWithLifecycle(true)
    val up by prefs.chNavUpSkip.collectAsStateWithLifecycle(ChNavLimits.DEFAULT_SKIP)
    val down by prefs.chNavDownSkip.collectAsStateWithLifecycle(ChNavLimits.DEFAULT_SKIP)
    return chNavPaging(
        enabled = paging,
        upSkip = up,
        downSkip = down,
        isFocused = focused,
        lastIndex = lastIndex,
        currentTargetIndex = current,
        onJumpToIndex = onJump,
    )
}
