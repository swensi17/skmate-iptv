package tv.own.owntv.features.settings

import kotlinx.coroutines.flow.Flow
import org.koin.core.context.GlobalContext
import tv.own.owntv.core.settings.SettingsRepository

/** The "looping lists" choice, for lists that have no view model of their own to ask. */
fun cyclicScrollFlow(): Flow<Boolean> = GlobalContext.get().get<SettingsRepository>().cyclicScroll
