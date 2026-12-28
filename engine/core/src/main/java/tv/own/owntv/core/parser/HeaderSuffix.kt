package tv.own.owntv.core.parser

import tv.own.owntv.core.network.StreamHeaders

/** The `|User-Agent=…&Referer=…` tail an address may carry: it belongs to the request, not to the address. */
internal object HeaderSuffix {

    /** An address as it is asked for, and the headers its tail named. */
    data class Split(val url: String, val headers: Map<String, String>)

    fun split(address: String): Split {
        val pipe = at(address)
        return if (pipe < 0) Split(address, emptyMap()) else Split(address.substring(0, pipe).trim(), parse(address.substring(pipe + 1)))
    }

    /**
     * Index of the `|` that starts the tail, or -1. Only a pipe *after* the scheme counts — a `|` inside a path or
     * query is left alone, and a line without one costs a single [String.indexOf].
     */
    fun at(line: String): Int {
        val pipe = line.indexOf('|')
        if (pipe <= 0) return -1
        val scheme = line.indexOf("://")
        return if (scheme in 0 until pipe && line.indexOf('=', pipe) > pipe) pipe else -1
    }

    /** `User-Agent=Foo&Referer=Bar` (percent-encoded values) → header map. `#KODIPROP` headers are written the same way. */
    fun parse(raw: String): Map<String, String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>(4)
        text.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) return@forEach
            val name = StreamHeaders.canonicalName(pair.substring(0, eq)) ?: return@forEach
            val value = decode(pair.substring(eq + 1)).trim()
            if (value.isNotEmpty()) out[name] = value
        }
        return out
    }

    /** Percent-decoding that can never throw: a malformed escape is kept verbatim, because losing the whole header is worse. */
    private fun decode(value: String): String =
        if (value.indexOf('%') < 0 && value.indexOf('+') < 0) {
            value
        } else {
            runCatching { java.net.URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        }
}
