package tv.own.owntv.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.i18n.SupportedLocale
import tv.own.owntv.core.i18n.SupportedLocales
import java.util.Locale

/**
 * Thin ViewModel for the in-app language picker. [LocaleStore] owns persistence and process-level
 * locale application; this only exposes the current tag, English-name-sorted picker rows, and a write entry point.
 */
class LanguageSettingsViewModel(
    private val localeStore: LocaleStore,
) : ViewModel() {

    val currentTag: StateFlow<String> = localeStore.currentTag

    /** Packaged + picker-visible catalogue rows, A–Z by English name. System default is not in this list. */
    val pickerRows: List<SupportedLocale> =
        SupportedLocales.pickerRows.sortedBy { it.englishName.lowercase(Locale.ROOT) }

    /** The first screens open in the TV's language, or Russian — once: then "as the TV has it" is a choice too. */
    fun startInFirstRunLanguage() {
        if (!languageChosen && currentTag.value == SupportedLocales.SYSTEM_DEFAULT_TAG) setLocale(firstRunLanguage())
    }

    fun setLocale(tag: String) {
        languageChosen = true
        viewModelScope.launch { localeStore.set(tag) }
    }

    private companion object {
        /** For this run of the app; every first screen has a view model of its own. */
        var languageChosen = false
    }
}
