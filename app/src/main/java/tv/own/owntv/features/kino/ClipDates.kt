package tv.own.owntv.features.kino

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import tv.own.owntv.core.kino.KinoItem

/** When a clip came out, under its name. */
@Composable
internal fun clipDate(film: KinoItem): String? {
    val locale = LocalConfiguration.current.locales[0]
    return remember(film.cameOut, locale) {
        clipDateOnce(film.cameOut, locale) { DateFormat.getBestDateTimePattern(locale, "yLLLL") }
    }
}

/** A month is worked out for the first clip of it: with every card of a row it took a frame. */
internal fun clipDateOnce(cameOut: String, locale: Locale, pattern: () -> String): String? {
    if (cameOut.isEmpty()) return null
    val key = cameOut to locale
    return Dates[key] ?: clipDate(cameOut, pattern(), locale)?.also { Dates[key] = it }
}

/** The dates of the clips seen last. On the main thread alone. */
private val Dates = object : LinkedHashMap<Pair<String, Locale>, String>() {
    override fun removeEldestEntry(eldest: Map.Entry<Pair<String, Locale>, String>) = size > DATES_KEPT
}

private const val DATES_KEPT = 200

/** "2026-12" by [pattern], without the Russian word for a year at its end; an old clip has the year alone. */
internal fun clipDate(cameOut: String, pattern: String, locale: Locale): String? {
    val month = try {
        SimpleDateFormat("yyyy-MM", Locale.ROOT).parse(cameOut)
    } catch (_: ParseException) {
        null
    }
    if (month == null) return cameOut.ifEmpty { null }
    return SimpleDateFormat(pattern.withoutYearWord(), locale).format(month)
}

internal fun String.withoutYearWord(): String = replace(YearWord, "")

private val YearWord = Regex("""\s*'?г'?\.?'?$""")
