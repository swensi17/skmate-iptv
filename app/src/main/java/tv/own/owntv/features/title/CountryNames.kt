@file:Suppress("MaxLineLength")

package tv.own.owntv.features.title

import android.content.res.Resources
import android.icu.text.DisplayContext
import android.icu.text.LocaleDisplayNames
import android.icu.util.ULocale
import androidx.annotation.StringRes
import java.util.Locale
import tv.own.owntv.R

/** A country by its code, one that is no more among them: the system has no names for those. */
internal fun Resources.countryOf(code: String, locale: Locale): String = goneCountry(code)?.let(::getString) ?: countryName(code, locale)

@StringRes
internal fun goneCountry(code: String): Int? = when (code) {
    "SU" -> R.string.kino_ussr
    "XG" -> R.string.kino_east_germany
    "XC" -> R.string.kino_czechoslovakia
    "YU" -> R.string.kino_yugoslavia
    else -> null
}

/** The short name ("США") where the system has one. */
internal fun countryName(code: String, locale: Locale): String {
    val short = runCatching { LocaleDisplayNames.getInstance(ULocale.forLocale(locale), DisplayContext.LENGTH_SHORT).regionDisplayName(code) }.getOrNull()
    return short?.ifBlank { null }
        ?: runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(locale) }.getOrNull()?.ifBlank { null }
        ?: code
}
