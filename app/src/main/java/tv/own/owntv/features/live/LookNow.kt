package tv.own.owntv.features.live

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import tv.own.owntv.core.settings.SettingsRepository.LiveView

/**
 * What the channels screen shows now, over what is stored: a look just picked is there before the settings are
 * written, and Back from the hours shows the channels for this visit only. The hours stay the chosen look.
 */
internal class LookNow(storedView: Flow<LiveView>, storedColumns: Flow<Boolean>) {
    private class Shown(val view: LiveView, val columns: Boolean?)

    private val visit = MutableStateFlow<Shown?>(null)

    val view: Flow<LiveView> = combine(storedView, visit) { stored, now -> now?.view ?: stored }.distinctUntilChanged()

    val columns: Flow<Boolean> = combine(storedColumns, visit) { stored, now -> now?.columns ?: stored }
        .distinctUntilChanged()

    /** Before [look] is written. The hours leave the look of the channels alone. */
    fun picked(look: ChannelsLook) {
        val isGrid = look == ChannelsLook.GRID
        visit.value = Shown(
            if (isGrid) LiveView.GUIDE else LiveView.LIST,
            if (isGrid) visit.value?.columns else look == ChannelsLook.COLUMNS,
        )
    }

    /** Back from the hours. */
    fun left() {
        visit.value = Shown(LiveView.LIST, visit.value?.columns)
    }

    /** The channels were left, or the settings say something new: what is stored holds again. */
    fun over() {
        visit.value = null
    }
}
