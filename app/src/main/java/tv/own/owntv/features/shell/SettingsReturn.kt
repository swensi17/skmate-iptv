package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.core.nav.MainSection

/**
 * Settings opened with the player's own button dock the picture in a corner. Leaving them for the channels
 * brings it back to full screen on the same channel, as it was, instead of leaving it to be found again.
 */
internal object SettingsReturn {
    /** Set by the player's Settings button, cleared once Settings are left. */
    var armed by mutableStateOf(false)
}

@Suppress("FunctionNaming")
@Composable
internal fun SettingsReturnEffect(section: MainSection, docked: Boolean, onExpand: () -> Unit) {
    LaunchedEffect(section) {
        val inSettings = section == MainSection.SETTINGS || section == MainSection.MORE
        if (!SettingsReturn.armed || inSettings) return@LaunchedEffect
        SettingsReturn.armed = false
        if (docked && section == MainSection.LIVE_TV) onExpand()
    }
}

/** The player's Settings button: the picture docks, Settings open, and leaving them brings it back. */
internal fun settingsFromPlayer(dock: () -> Unit, openSettings: () -> Unit) {
    dock()
    SettingsReturn.armed = true
    openSettings()
}
