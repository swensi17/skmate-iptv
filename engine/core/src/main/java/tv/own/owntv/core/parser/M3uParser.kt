package tv.own.owntv.core.parser

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import tv.own.owntv.core.network.StreamHeaders
import java.io.BufferedReader
import java.io.InputStream

/** A single entry parsed from an M3U playlist — can be a live channel or a VOD movie/series. */
data class M3uEntry(
    val name: String,
    val streamUrl: String,
    val logo: String?,
    val groupTitle: String?,
    val tvgId: String?,
    val tvgChno: Int?,
    /** `type` attribute — "vod" / "series" / "movie" — tells us whether this is VOD content. */
    val type: String?,
    /** `tvg-type` attribute — alternative VOD type marker used by some playlists. */
    val tvgType: String?,
    /** `catchup` type (e.g. "default"/"append"/"shift") — its presence marks the channel as having archive. */
    val catchup: String?,
    /** `catchup-source` URL template (placeholders like `${start}`/`{utc}` filled at playback). */
    val catchupSource: String?,
    /** `catchup-days` — how many days back the archive goes. */
    val catchupDays: Int?,
    /** Per-channel HTTP request headers — from `#EXTVLCOPT` / `#EXTHTTP` / `#KODIPROP` or the
     *  `url|Key=Value` pipe suffix. Empty when the entry carries none. */
    val headers: Map<String, String> = emptyMap(),
    /** Widevine/ClearKey licence details from the entry's `#KODIPROP:inputstream.adaptive.license_*`
     *  lines; null for the overwhelming majority of entries, which carry no DRM. */
    val drm: tv.own.owntv.core.drm.DrmConfig? = null,
    /** The container the entry declares for itself via `#KODIPROP:…manifest_type` — see
     *  [tv.own.owntv.core.player.ManifestType]. Independent of [drm]: an unprotected entry may declare
     *  one too. Null when the entry says nothing, which is the overwhelming majority. */
    val manifestType: tv.own.owntv.core.player.ManifestType? = null,
    /** `catchup-correction` in minutes — the entry's own, else the `#EXTM3U` line's; 0 when neither. */
    val catchupCorrectionMin: Int = 0,
    /** `tvg-shift` in minutes — the entry's own, else the `#EXTM3U` line's; 0 when neither. */
    val guideShiftMin: Int = 0,
) {
    /** Tagged as series content — per-episode entries like "Show S01E05" grouped into shows. */
    val isSeries: Boolean get() = type == "series" || tvgType == "series"

    /**
     * True for VOD (movie or series), not a live channel: tagged as such, or carrying no tag at all
     * and pointing at a single video file ([ProgressiveVideoUrl]). Any tag wins over the URL, so an
     * entry tagged `tvg-type="live"` stays live whatever its extension.
     */
    val isVod: Boolean get() =
        isSeries || type == "vod" || type == "movie" || tvgType == "vod" || tvgType == "movie" ||
            (type == null && tvgType == null && ProgressiveVideoUrl.matches(streamUrl))
}

/** Header info from the `#EXTM3U` line (notably the `url-tvg` EPG URL). */
data class M3uHeader(
    val urlTvg: String?,
    /** Whether the text was a playlist at all: an `#EXTM3U` or `#EXTINF` line was in it. */
    val isPlaylist: Boolean = true,
)

/**
 * Streaming M3U / M3U8 parser. Reads line-by-line (never loads the whole file) and invokes [onEntry]
 * for each channel, so the sync layer can batch-insert without buffering 340k items in memory.
 * Returns the parsed header.
 *
 * Recognized per-channel attributes on `#EXTINF`: `tvg-id`, `tvg-name`, `tvg-logo`, `tvg-chno`,
 * `group-title`, `tvg-rec` (archive days), plus the display name after the comma and the following URL
 * line. The group may also come on its own `#EXTGRP:` line (many providers write groups only that way):
 * after the `#EXTINF` it belongs to that channel, before it to the next one; `group-title` wins.
 */
class M3uParser {

    suspend fun parse(input: InputStream, onEntry: suspend (M3uEntry) -> Unit): M3uHeader {
        // Per-line timing costs millions of elapsedRealtime() syscalls on a 100k+ playlist, so the
        // detailed metrics only run when the tag is debuggable (`setprop log.tag.M3uParser DEBUG`).
        val debug = Log.isLoggable(TAG, Log.DEBUG)
        val startedAt = SystemClock.elapsedRealtime()
        var lastLogAt = startedAt
        var lastParseOrReadMs = 0L
        var lastCallbackMs = 0L
        var entries = 0
        val metrics = ParseMetrics()
        var header = M3uHeader(urlTvg = null)
        // `catchup-correction` on the #EXTM3U line is the default for every entry that has none.
        var headerCorrectionMin = 0
        // `tvg-shift` on the #EXTM3U line, the same way.
        var headerShiftMin = 0
        // `user-agent="…"` / `referer="…"` on the #EXTM3U line: defaults for every entry.
        var headerAttrHeaders: Map<String, String> = emptyMap()
        // The archive written once on the #EXTM3U line (Televizo lists): every entry without its own.
        var headerArchive: Map<String, String> = emptyMap()
        var pending: PendingExtInf? = null
        // Per-channel HTTP options arrive on their own lines BETWEEN the #EXTINF and the URL, so they
        // are collected separately and consumed by the URL line.
        var pendingHeaders: MutableMap<String, String>? = null
        // Same story for the `#KODIPROP` stream properties: several lines describe one entry's licence
        // and its manifest type, and only the URL line knows the entry is complete.
        var pendingKodiProps: MutableMap<String, String>? = null
        // `#EXTGRP:` written above an #EXTINF instead of under it: kept for the next entry.
        var nextGroup: String? = null
        var firstLine = true
        var isPlaylist = false
        if (debug) Log.d(TAG, "parse start")

        decodedReader(input).forEachLineSafe({ isPlaylist || it < NOT_A_LIST_CHARS }) { read ->
            // A UTF-8 byte-order mark decodes to U+FEFF at the start of the first line. trim() keeps it
            // (it is not whitespace), so the #EXTM3U header, and with it url-tvg, was not recognised.
            val raw = if (firstLine) { firstLine = false; if (read.startsWith('\uFEFF')) read.substring(1) else read } else read
            val parseStart = if (debug) SystemClock.elapsedRealtime() else 0L
            // A stray NUL (a list saved with a wider encoding, or cut in the middle) is not text.
            val line = raw.replace("\u0000", "").trim()
            var callbackHandled = false
            when {
                line.isEmpty() -> Unit

                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    isPlaylist = true
                    val attrs = parseAttrs(line)
                    // Lists glued together carry this line more than once: a later one without a guide keeps the first's.
                    header = M3uHeader(urlTvg = attrs.attr("url-tvg") ?: attrs.attr("x-tvg-url") ?: header.urlTvg)
                    headerCorrectionMin = correctionMinutes(attrs.attr("catchup-correction")) ?: 0
                    headerShiftMin = shiftMinutes(attrs.attr("tvg-shift")) ?: 0
                    headerAttrHeaders = attrHeaders(attrs)
                    headerArchive = attrs.filterKeys { it in ARCHIVE_ATTRS }
                }

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    isPlaylist = true
                    val own = parseAttrs(line)
                    // An entry that says nothing of its archive takes the list's; one that says anything keeps its own.
                    val attrs = if (headerArchive.isEmpty() || own.keys.any { it in ARCHIVE_ATTRS && own.attr(it) != null }) {
                        own
                    } else {
                        headerArchive + own
                    }
                    // Option lines may stand above their #EXTINF: only an entry that never got an address is dropped.
                    if (pending != null) {
                        pendingHeaders = null
                        pendingKodiProps = null
                    }
                    val catchup = attrs.attr("catchup") ?: attrs.attr("catchup-type")
                    // Legacy SIPTV `timeshift="N"`: N days of archive in the `shift` convention. Only when
                    // the entry says nothing in the newer attributes, which win.
                    val timeshiftDays = attrs.attr("timeshift")?.toIntOrNull()?.takeIf { catchup == null && it > 0 }
                    pending = PendingExtInf(
                        name = displayName(line, attrs),
                        logo = attrs.attr("tvg-logo"),
                        groupTitle = attrs.attr("group-title") ?: nextGroup,
                        tvgId = attrs.attr("tvg-id"),
                        tvgChno = attrs.attr("tvg-chno")?.toIntOrNull(),
                        type = attrs.attr("type")?.trim()?.lowercase(),
                        tvgType = attrs.attr("tvg-type")?.trim()?.lowercase(),
                        // `tvg-rec="N"` alone (no catchup type) is N days of archive in the `shift` convention
                        // (?utc=…&lutc=…), as the players that set it read it; it used to mean no archive at all.
                        catchup = catchup ?: timeshiftDays?.let { "shift" }
                            ?: attrs.attr("tvg-rec")?.toIntOrNull()?.takeIf { it > 0 }?.let { "shift" },
                        catchupSource = attrs.attr("catchup-source"),
                        catchupDays = attrs.attr("catchup-days")?.toIntOrNull() ?: timeshiftDays
                            ?: attrs.attr("tvg-rec")?.toIntOrNull()?.takeIf { it > 0 },
                        catchupCorrectionMin = correctionMinutes(attrs.attr("catchup-correction")) ?: headerCorrectionMin,
                        guideShiftMin = shiftMinutes(attrs.attr("tvg-shift")) ?: headerShiftMin,
                        headers = attrHeaders(attrs),
                    )
                    nextGroup = null
                }

                line.startsWith(EXTGRP, ignoreCase = true) -> {
                    val group = line.substring(EXTGRP.length).trim().takeIf { it.isNotEmpty() }
                    val p = pending
                    when {
                        group == null -> Unit
                        // Under its #EXTINF (the usual place): this channel's group, unless group-title set one.
                        p != null -> if (p.groupTitle == null) pending = p.copy(groupTitle = group)
                        else -> nextGroup = group
                    }
                }

                line.startsWith("#") -> {
                    // Per-channel HTTP options. Every other directive (e.g. #EXTGRP) is ignored,
                    // and the three prefixes are checked only inside this branch so a playlist without
                    // them pays one startsWith("#") as before.
                    parseHttpDirective(line)?.let { parsed ->
                        val map = pendingHeaders ?: LinkedHashMap<String, String>(4).also { pendingHeaders = it }
                        map.putAll(parsed)
                    }
                    parseKodiStreamProp(line)?.let { (key, value) ->
                        val map = pendingKodiProps ?: LinkedHashMap<String, String>(3).also { pendingKodiProps = it }
                        map[key] = value
                    }
                }

                else -> {
                    // A URL line completes the pending channel. It may carry a `|Key=Value&Key=Value`
                    // suffix, which belongs to the request, not to the URL.
                    val pipe = HeaderSuffix.at(line)
                    val url = if (pipe > 0) line.substring(0, pipe) else line
                    if (pipe > 0) {
                        val fromUrl = HeaderSuffix.parse(line.substring(pipe + 1))
                        if (fromUrl.isNotEmpty()) {
                            // The suffix sits on the URL itself, so it wins over a directive above it.
                            val map = pendingHeaders ?: LinkedHashMap<String, String>(4).also { pendingHeaders = it }
                            map.putAll(fromUrl)
                        }
                    }
                    val p = pending
                    if (p != null && p.name.isNotEmpty()) {
                        if (debug) metrics.parseOrReadMs += SystemClock.elapsedRealtime() - parseStart
                        val callbackStart = if (debug) SystemClock.elapsedRealtime() else 0L
                        try {
                            onEntry(
                                M3uEntry(
                                    name = p.name,
                                    streamUrl = url,
                                    logo = p.logo,
                                    groupTitle = p.groupTitle,
                                    tvgId = p.tvgId,
                                    tvgChno = p.tvgChno,
                                    type = p.type,
                                    tvgType = p.tvgType,
                                    // Only `catchup-days`: the address alone says how its archive is asked for.
                                    catchup = p.catchup ?: tv.own.owntv.core.epg.CatchupUrl.daysOnlyType(url, p.catchupDays),
                                    catchupSource = p.catchupSource,
                                    catchupDays = p.catchupDays,
                                    headers = mergeHeaders(headerAttrHeaders, p.headers, pendingHeaders),
                                    drm = pendingKodiProps?.let { tv.own.owntv.core.drm.DrmConfig.fromKodiProps(it) },
                                    manifestType = pendingKodiProps?.let {
                                        tv.own.owntv.core.player.ManifestType.fromKodiProps(it)
                                    },
                                    catchupCorrectionMin = p.catchupCorrectionMin,
                                    guideShiftMin = p.guideShiftMin,
                                ),
                            )
                        } finally {
                            if (debug) metrics.callbackMs += SystemClock.elapsedRealtime() - callbackStart
                        }
                        entries++
                        callbackHandled = true
                    }
                    pending = null
                    pendingHeaders = null
                    pendingKodiProps = null
                }
            }

            if (debug) {
                if (!callbackHandled) {
                    metrics.parseOrReadMs += SystemClock.elapsedRealtime() - parseStart
                }

                if (entries > 0 && entries % STREAM_LOG_ITEM_STEP == 0) {
                    val now = SystemClock.elapsedRealtime()
                    val parseOrReadDelta = metrics.parseOrReadMs - lastParseOrReadMs
                    val callbackDelta = metrics.callbackMs - lastCallbackMs
                    Log.d(
                        TAG,
                        "parse progress entries=$entries deltaMs=${now - lastLogAt} " +
                            "parseOrReadMs=$parseOrReadDelta callbackMs=$callbackDelta " +
                            "totalParseOrReadMs=${metrics.parseOrReadMs} totalCallbackMs=${metrics.callbackMs} " +
                            "totalMs=${now - startedAt}",
                    )
                    lastLogAt = now
                    lastParseOrReadMs = metrics.parseOrReadMs
                    lastCallbackMs = metrics.callbackMs
                }
            }
        }
        Log.i(TAG, "parse end entries=$entries totalMs=${SystemClock.elapsedRealtime() - startedAt}")
        return header.copy(isPlaylist = isPlaylist)
    }

    private data class PendingExtInf(
        val name: String,
        val logo: String?,
        val groupTitle: String?,
        val tvgId: String?,
        val tvgChno: Int?,
        val type: String?,
        val tvgType: String?,
        val catchup: String?,
        val catchupSource: String?,
        val catchupDays: Int?,
        val catchupCorrectionMin: Int,
        val guideShiftMin: Int,
        val headers: Map<String, String> = emptyMap(),
    )

    /** `user-agent` / `http-user-agent` / `referer` / `http-referrer` attributes of an #EXTM3U or
     *  #EXTINF line as request headers. */
    private fun attrHeaders(attrs: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>(2)
        for (key in ATTR_HEADER_KEYS) {
            val value = attrs.attr(key)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val name = StreamHeaders.canonicalName(key.removePrefix("http-")) ?: continue
            out.putIfAbsent(name, value)
        }
        return out
    }

    /** Playlist-wide defaults, then the entry's attributes, then its directives and URL suffix: the
     *  closer to the URL, the stronger. */
    private fun mergeHeaders(vararg layers: Map<String, String>?): Map<String, String> {
        val present = layers.filter { !it.isNullOrEmpty() }
        if (present.isEmpty()) return emptyMap()
        if (present.size == 1) return present[0]!!
        val out = LinkedHashMap<String, String>(4)
        present.forEach { out.putAll(it!!) }
        return out
    }

    /** `catchup-correction` is in hours and may be fractional or negative ("-1.5"); null when it is
     *  not a number. Rounded to whole minutes, which is all a guide time ever needs. */
    private fun correctionMinutes(hours: String?): Int? =
        hours?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { Math.round(it * 60).toInt() }

    /** `tvg-shift`, written as [correctionMinutes] is; more than a day either way is a mistake in the list. */
    private fun shiftMinutes(hours: String?): Int? = correctionMinutes(hours)?.takeIf { it in -MAX_SHIFT_MIN..MAX_SHIFT_MIN }

    private data class ParseMetrics(
        var parseOrReadMs: Long = 0L,
        var callbackMs: Long = 0L,
    )

    /**
     * Extracts every `key="value"` attribute from an EXTINF/EXTM3U line in one left-to-right scan
     * (the old per-key `indexOf` re-scanned the line ~10× per entry — the dominant parse cost on huge
     * playlists — and could also mis-match a key that is a suffix of another, e.g. `type` inside
     * `tvg-type="…"`). Keys come in lower case, whatever the list wrote.
     */
    private fun parseAttrs(line: String): Map<String, String> {
        var eq = line.indexOf("=\"")
        if (eq < 0) return emptyMap()
        val map = HashMap<String, String>(12)
        while (eq >= 0) {
            val valueEnd = line.indexOf('"', eq + 2)
            if (valueEnd < 0) break
            var keyStart = eq
            while (keyStart > 0) {
                val c = line[keyStart - 1]
                if (c.isLetterOrDigit() || c == '-' || c == '_') keyStart-- else break
            }
            if (keyStart < eq) map[line.substring(keyStart, eq).lowercase()] = line.substring(eq + 2, valueEnd)
            eq = line.indexOf("=\"", valueEnd + 1)
        }
        return map
    }

    private fun Map<String, String>.attr(key: String): String? = this[key]?.takeIf { it.isNotBlank() }

    /** The attributes that describe an entry's archive, which the #EXTM3U line may give for all of them. */
    private val ARCHIVE_ATTRS = setOf("catchup", "catchup-type", "catchup-days", "catchup-source", "tvg-rec", "timeshift")

    /**
     * The display name: everything after the first comma that sits outside a quoted attribute value.
     *
     * This used to be `substringAfterLast(',')`, which cut every name that contains a comma of its
     * own — `Movie, The (1999)` came out as `The (1999)`. The ugly title is the smaller problem: the
     * M3U stable key is derived from the name, so a truncated name re-keys the row and its favourites,
     * history and resume position are orphaned at the next sync. Quoted values are skipped, so a
     * `group-title="News, Politics"` still cannot be mistaken for the separator — the one case the
     * last-comma rule did get right.
     *
     * A line with no separator, or with nothing after it, falls back to `tvg-name` instead of taking
     * the whole `#EXTINF…` line, or an empty string, as the title; then to the words left on a line
     * that has no comma ([tailName]). An entry with none of these is dropped at its URL line as before.
     */
    private fun displayName(line: String, attrs: Map<String, String>): String {
        var inQuote = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuote = !inQuote
                ',' -> if (!inQuote) return line.substring(i + 1).trim().ifBlank { attrs.attr("tvg-name").orEmpty() }
            }
        }
        // Only an unbalanced quote arrives here with a comma still on the line. That line is
        // malformed either way, so it keeps the last-comma reading it always had rather than being
        // dropped. Without any comma, `tvg-name` is the only name there is.
        val last = line.lastIndexOf(',')
        return if (last >= 0) {
            line.substring(last + 1).trim().ifBlank { attrs.attr("tvg-name").orEmpty() }
        } else {
            attrs.attr("tvg-name") ?: tailName(line)
        }
    }

    /** A line written without its comma, `#EXTINF:-1 Channel One`: what follows the length and the attributes. */
    private fun tailName(line: String): String {
        val afterQuotes = line.lastIndexOf('"') + 1
        val tail = if (afterQuotes > 0) line.substring(afterQuotes) else LENGTH.replaceFirst(line, "")
        // An attribute without its quotes is no name.
        return tail.trim().takeUnless { '=' in it }.orEmpty()
    }

    /**
     * Per-channel HTTP headers from the three conventions playlists use. Returns null for every
     * other `#` directive, which is the overwhelmingly common case.
     *
     *  - `#EXTVLCOPT:http-user-agent=Foo` / `http-referrer=` / `http-origin=` / `http-cookie=`
     *  - `#EXTHTTP:{"cookie":"a=b","User-Agent":"Foo"}`
     *  - `#KODIPROP:inputstream.adaptive.stream_headers=User-Agent=Foo&Referer=Bar`
     *    (also `manifest_headers`, and the legacy `inputstream.adaptive.stream_header`)
     */
    private fun parseHttpDirective(line: String): Map<String, String>? = when {
        line.startsWith(EXTVLCOPT) -> {
            val opt = line.substring(EXTVLCOPT.length).trim()
            val eq = opt.indexOf('=')
            if (eq <= 0) {
                null
            } else {
                val key = opt.substring(0, eq).trim().lowercase()
                val value = opt.substring(eq + 1).trim().trim('"')
                // `http-` options map 1:1 onto request headers; every other VLC option (network-caching,
                // deinterlace, …) is a player setting we deliberately don't honour.
                val name = if (key.startsWith("http-")) StreamHeaders.canonicalName(key.removePrefix("http-")) else null
                if (name == null || value.isEmpty()) null else mapOf(name to value)
            }
        }

        line.startsWith(EXTHTTP) -> runCatching {
            val json = JSONObject(line.substring(EXTHTTP.length).trim())
            val out = LinkedHashMap<String, String>(4)
            json.keys().forEach { key ->
                val name = StreamHeaders.canonicalName(key) ?: return@forEach
                val value = json.optString(key).trim()
                if (value.isNotEmpty()) out[name] = value
            }
            out.takeIf { it.isNotEmpty() }
        }.getOrNull()

        line.startsWith(KODIPROP) -> {
            val prop = line.substring(KODIPROP.length).trim()
            val eq = prop.indexOf('=')
            val key = if (eq > 0) prop.substring(0, eq).trim().lowercase() else ""
            if (eq > 0 && (key.endsWith(".stream_headers") || key.endsWith(".stream_header") || key.endsWith(".manifest_headers"))) {
                HeaderSuffix.parse(prop.substring(eq + 1)).takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }

        else -> null
    }

    /**
     * The `license_type` / `license_key` and `manifest_type` half of a `#KODIPROP` line, as a
     * short key and its raw value; null for every other line, which is nearly all of them. Kept
     * separate from [parseHttpDirective] because these describe the stream and its licence rather than
     * the HTTP request, and because only [tv.own.owntv.core.drm.DrmConfig] /
     * [tv.own.owntv.core.player.ManifestType] decide whether what they find is usable.
     *
     * The key is matched by suffix so both the `inputstream.adaptive.` and the older bare
     * `inputstream.` spellings work — playlists in the wild mix them.
     */
    private fun parseKodiStreamProp(line: String): Pair<String, String>? {
        if (!line.startsWith(KODIPROP)) return null
        val prop = line.substring(KODIPROP.length).trim()
        val eq = prop.indexOf('=')
        if (eq <= 0) return null
        val key = prop.substring(0, eq).trim().lowercase().substringAfterLast('.')
        if (!tv.own.owntv.core.drm.DrmConfig.isDrmProp(key) &&
            !tv.own.owntv.core.player.ManifestType.isManifestProp(key)
        ) {
            return null
        }
        val value = prop.substring(eq + 1).trim()
        return if (value.isEmpty()) null else key to value
    }

    private companion object {
        private const val TAG = "M3uParser"
        private const val STREAM_LOG_ITEM_STEP = 10_000
        private val LENGTH = Regex("^#EXTINF\\s*:?\\s*-?[\\d.]*", RegexOption.IGNORE_CASE)
        private val ATTR_HEADER_KEYS = listOf("http-user-agent", "user-agent", "http-referrer", "http-referer", "referer", "referrer")
        private const val EXTVLCOPT = "#EXTVLCOPT:"
        private const val EXTGRP = "#EXTGRP:"
        private const val EXTHTTP = "#EXTHTTP:"
        private const val KODIPROP = "#KODIPROP:"
    }
}

/**
 * The list as text, whatever it was saved as: UTF-16 with a byte-order mark (what Windows Notepad writes),
 * UTF-16 without one (told by the zero byte beside every Latin letter), Windows-1251 ([isWindows1251]), or UTF-8
 * with or without a mark.
 * Read as UTF-8 a UTF-16 list is a string of letters with holes in it, and not one channel came out.
 * [sniff] is how much is read to tell: the marks need four bytes, the names more.
 * A gzipped file served as it is (`list.m3u.gz`, no Content-Encoding) is unpacked first.
 */
internal fun decodedReader(input: InputStream, sniff: Int = SNIFF_BYTES): BufferedReader {
    val stream = java.io.PushbackInputStream(input, sniff)
    val head = ByteArray(sniff)
    var n = 0
    while (n < sniff) {
        val r = stream.read(head, n, sniff - n)
        if (r <= 0) break
        n += r
    }
    if (n > 0) stream.unread(head, 0, n)
    if (n >= 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()) return decodedReader(java.util.zip.GZIPInputStream(stream), sniff)
    val charset = when {
        n >= 2 && head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte() -> Charsets.UTF_16LE
        n >= 2 && head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte() -> Charsets.UTF_16BE
        n >= 2 && head[0] != 0.toByte() && head[1] == 0.toByte() && head.getOrElse(3) { 0 } == 0.toByte() -> Charsets.UTF_16LE
        n >= 2 && head[0] == 0.toByte() && head[1] != 0.toByte() && head.getOrElse(2) { 0 } == 0.toByte() -> Charsets.UTF_16BE
        isWindows1251(head, n) -> java.nio.charset.Charset.forName("windows-1251")
        else -> Charsets.UTF_8
    }
    val reader = stream.bufferedReader(charset)
    // The mark itself decodes to U+FEFF in both widths; the caller drops it from the first line.
    return reader
}

/**
 * Whether the first [n] bytes of [head] are Russian text in the old Windows encoding: letters that stand side by side
 * and make no UTF-8. A single broken byte in a UTF-8 list, or one accented letter among Latin ones, is not that.
 */
private fun isWindows1251(head: ByteArray, n: Int): Boolean {
    fun at(i: Int) = head[i].toInt() and 0xFF
    var good = 0
    var bad = 0
    var beside = 0
    var i = 0
    while (i < n) {
        val more = when (at(i)) {
            in 0xC2..0xDF -> 1
            in 0xE0..0xEF -> 2
            in 0xF0..0xF4 -> 3
            else -> 0
        }
        when {
            at(i) < 0x80 -> i++
            i + more >= n -> i = n // cut by the end of what was read
            more > 0 && (1..more).all { at(i + it) in 0x80..0xBF } -> { good++; i += more + 1 }
            else -> {
                bad++
                if (i + 1 < n && at(i + 1) >= 0xC0) beside++
                i++
            }
        }
    }
    return bad > good && beside * 2 >= bad
}

/** Whether [input] starts as a list the parser takes; reads no more of it than that needs. */
internal suspend fun startsAsPlaylist(input: InputStream): Boolean {
    val reader = decodedReader(input, MARK_BYTES)
    val head = CharArray(PROBE_CHARS)
    var n = 0
    while (n < head.size) {
        val read = reader.read(head, n, head.size - n)
        if (read < 0) break
        n += read
        val text = String(head, 0, n).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (text.startsWith("#EXTM3U", ignoreCase = true)) return true
    }
    return M3uParser().parse(String(head, 0, n).byteInputStream()) {}.isPlaylist
}

/** More than a day of `tvg-shift` either way is a mistake in the list. */
private const val MAX_SHIFT_MIN = 24 * 60

/** Enough of a list to meet names that are not Latin. */
private const val SNIFF_BYTES = 64 * 1024
private const val MARK_BYTES = 4
private const val PROBE_CHARS = 1024

/** A text this long with neither `#EXTM3U` nor `#EXTINF` in it is no playlist: a video, or a stream that never ends. */
private const val NOT_A_LIST_CHARS = 4L * 1024 * 1024

/** Longer than any line of a real list, a logo written into it as data included. */
private const val LONGEST_LINE = 1024 * 1024
private const val READ_CHARS = 16 * 1024

/** The lines of a text that comes in pieces; of one longer than [LONGEST_LINE] only the start is kept. */
private class LineCutter {
    val line = StringBuilder()
    private var afterReturn = false

    suspend inline fun cut(piece: CharArray, size: Int, action: suspend (String) -> Unit) {
        var from = 0
        for (i in 0 until size) {
            val c = piece[i]
            if (c != '\n' && c != '\r') continue
            keep(piece, from, i)
            // "\r\n" cut in two by the pieces is still one end of a line.
            if (c == '\r' || i > from || !afterReturn) {
                action(line.toString())
                line.setLength(0)
            }
            afterReturn = c == '\r'
            from = i + 1
        }
        keep(piece, from, size)
        if (from < size) afterReturn = false
    }

    fun keep(piece: CharArray, from: Int, to: Int) {
        val room = LONGEST_LINE - line.length
        if (room > 0 && to > from) line.append(piece, from, minOf(to - from, room))
    }
}

/**
 * Hands [action] the text line by line, as `readLine` would, but never a line that fills the memory: an address that
 * answers with a video has no line ends for megabytes. Stops once [wanted] says no to the count of characters read.
 */
private suspend inline fun BufferedReader.forEachLineSafe(wanted: (Long) -> Boolean, action: suspend (String) -> Unit) {
    val ctx = currentCoroutineContext()
    val piece = CharArray(READ_CHARS)
    val lines = LineCutter()
    var total = 0L
    try {
        var size = read(piece)
        while (size >= 0 && wanted(total)) {
            ctx.ensureActive()
            lines.cut(piece, size, action)
            total += size
            size = read(piece)
        }
        if (lines.line.isNotEmpty()) action(lines.line.toString())
    } finally {
        close()
    }
}
