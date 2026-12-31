package tv.own.owntv.core.sync

import android.content.res.Resources
import android.icu.text.CompactDecimalFormat
import tv.own.owntv.core.R

/**
 * The words that go with an import's numbers: how much arrived, what went wrong on the way, and what
 * is still queued. Both apps show the same sentences over the same [SyncCounts], so they are written
 * once here and each app decides only where to put them.
 */

/** "12K channels · 4.1K movies" — the parts a caller wants, joined. Empty when nothing arrived. */
fun SyncCounts.breakdownText(res: Resources, includeEpg: Boolean = false): String {
    val parts = buildList {
        if (channels > 0) add(res.getQuantityString(R.plurals.sync_count_channels, tv.own.owntv.core.sync.compactPluralQuantity(channels), compactCount(res, channels)))
        if (movies > 0) add(res.getQuantityString(R.plurals.sync_count_movies, tv.own.owntv.core.sync.compactPluralQuantity(movies), compactCount(res, movies)))
        if (series > 0) add(res.getQuantityString(R.plurals.sync_count_series, tv.own.owntv.core.sync.compactPluralQuantity(series), compactCount(res, series)))
        if (includeEpg && epg > 0) add(res.getQuantityString(R.plurals.sync_count_epg, tv.own.owntv.core.sync.compactPluralQuantity(epg), compactCount(res, epg)))
    }
    return parts.joinToString(res.getString(R.string.sync_counts_separator))
}

/** The one line under "All set!". A sync that reports no numbers still succeeded, and says so. */
fun SyncCounts.summaryText(res: Resources, includeEpg: Boolean = false): String {
    val breakdown = breakdownText(res, includeEpg)
    return if (breakdown.isBlank()) {
        res.getString(R.string.sync_counts_success)
    } else {
        res.getString(R.string.sync_counts_synced, breakdown)
    }
}

/** The live tally while the import runs — only the phases that are actually running. */
fun SyncProgressCounts.displayText(res: Resources): String {
    val parts = buildList {
        if (liveActive && live > 0) add(res.getQuantityString(R.plurals.sync_count_channels, tv.own.owntv.core.sync.compactPluralQuantity(live), compactCount(res, live)))
        if (moviesActive && movies > 0) add(res.getQuantityString(R.plurals.sync_count_movies, tv.own.owntv.core.sync.compactPluralQuantity(movies), compactCount(res, movies)))
        if (seriesActive && series > 0) add(res.getQuantityString(R.plurals.sync_count_series, tv.own.owntv.core.sync.compactPluralQuantity(series), compactCount(res, series)))
    }
    return parts.joinToString(res.getString(R.string.sync_counts_separator))
}

/** Android ICU compact notation keeps the pill readable without losing the raw plural quantity. */
/**
 * The quantity a plural should agree with when [value] is shown through [compactCount]. From a thousand
 * the number on screen is "1,4 тыс." / "1.4K", which always takes the many-form ("каналов"), while the
 * exact 1371 picked the one-form ("канал").
 */
fun compactPluralQuantity(value: Int): Int = if (value >= COMPACT_FROM) COMPACT_FROM else value

private const val COMPACT_FROM = 1000

fun compactCount(res: Resources, value: Int): String {
    val locale = res.configuration.locales[0] ?: java.util.Locale.getDefault()
    return CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
        .format(value.toLong())
}

fun SyncProgressDisplay.primaryText(res: Resources): String = when (phase) {
    SyncProgressPhase.PREPARING -> res.getString(R.string.sync_progress_preparing)
    SyncProgressPhase.CONNECTING -> res.getString(R.string.sync_progress_connecting)
    // Said plainly, with the position in it: this runs before a single row is written and can take
    // two minutes, and a silent spinner for that long reads as a hung app.
    SyncProgressPhase.MEASURING_CONNECTIONS -> res.getString(
        R.string.settings_sources_probe_running,
        counts?.measuringStream ?: 1,
        counts?.measuringOf ?: 1,
    )
    SyncProgressPhase.SYNCING ->
        counts?.displayText(res).orEmpty().ifBlank { res.getString(R.string.sync_progress_preparing) }
}

fun SyncProgressDisplay.detailText(res: Resources): String = when (phase) {
    SyncProgressPhase.SYNCING -> res.getString(R.string.sync_progress_syncing)
    SyncProgressPhase.MEASURING_CONNECTIONS, SyncProgressPhase.PREPARING, SyncProgressPhase.CONNECTING ->
        res.getString(R.string.sync_progress_connecting)
}

fun SyncWarning.labelText(res: Resources): String = when (phase.trim().uppercase()) {
    SyncPhase.LIVE.name -> res.getString(R.string.sync_phase_live)
    SyncPhase.MOVIES.name -> res.getString(R.string.sync_phase_movies)
    SyncPhase.SERIES.name -> res.getString(R.string.sync_phase_series)
    else -> phase.replaceFirstChar { it.uppercase() }
}

/** Everything the sync survived but wants to mention, as one sentence. Null when it was clean. */
fun List<SyncWarning>.warningText(res: Resources): String? {
    val (lost, others) = partition { it.kind == SyncWarningKind.NOT_LOADED }
    val lines = listOfNotNull(lost.notLoadedText(res), others.survivedText(res))
    return lines.joinToString("\n").ifEmpty { null }
}

/** "Not loaded: Live TV · Movies", or null when every section came. */
fun List<SyncWarning>.notLoadedText(res: Resources): String? {
    val sections = filter { it.kind == SyncWarningKind.NOT_LOADED }.map { it.labelText(res) }.distinct()
    if (sections.isEmpty()) return null
    return res.getString(R.string.sync_warning_not_loaded, sections.joinToString(res.getString(R.string.sync_counts_separator)))
}

private fun List<SyncWarning>.survivedText(res: Resources): String? {
    if (isEmpty()) return null
    val rendered = ArrayList<String>(size)
    for (warning in this) {
        rendered += when (val kind = warning.kind) {
            SyncWarningKind.NOT_LOADED -> warning.labelText(res)
            SyncWarningKind.PAGE_FAILURE ->
                res.getQuantityString(R.plurals.sync_warning_page_failures, warning.count, warning.count)
            SyncWarningKind.GENERIC -> if (warning.message.isBlank()) {
                warning.labelText(res)
            } else {
                res.getString(R.string.sync_warning_phase_error, warning.labelText(res), warning.message)
            }
            // Two sentences, not one with a number in it: what the user can act on is
            // whether anything is actually missing, not how many items arrived before the cut.
            is SyncWarningKind.BULK_TRUNCATED -> res.getString(
                if (kind.recovered) {
                    R.string.sync_warning_bulk_truncated
                } else {
                    R.string.sync_warning_bulk_truncated_partial
                },
            )
            is SyncWarningKind.CATALOG_SHRINK -> res.getQuantityString(
                R.plurals.sync_warning_catalog_shrink,
                kind.stored,
                kind.stored,
                kind.percentFewer,
            )
        }
    }
    return res.getString(
        R.string.sync_import_warnings,
        rendered.joinToString(res.getString(R.string.sync_counts_separator)),
    )
}

fun SyncContentTypes.remainderText(res: Resources): String? =
    if (!hasAny) null else res.getString(R.string.sync_remainder_note)

/** "Every day" for one, "Every 3 days" otherwise: the plural's one-form read "Каждый 1 день". */
fun refreshDaysText(res: Resources, days: Int): String =
    if (days == 1) res.getString(R.string.settings_sources_refresh_daily)
    else res.getQuantityString(R.plurals.settings_sources_refresh_days, days, days)
