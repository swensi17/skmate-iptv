package tv.own.owntv.core.companion

/**
 * What a phone may send as a playlist, checked softly: rubbish never reaches the TV's form, and real data is never
 * turned away. The same rules as the SkMate service and the phone page (skmate_pair.py, skmate.uz/add).
 */
object PlaylistInput {
    private const val MAX_URL = 2048
    private const val MAX_LOGIN = 128
    private const val MAX_NAME = 60
    private val BAD_CHARS = setOf(' ', '<', '>', '"', '\\')
    private const val SCHEME_END = 3

    /** Marks that a copied link brings along and no one sees. */
    private val INVISIBLE = setOf('\u200B', '\u200E', '\u200F', '\uFEFF')
    private val FOREIGN = Regex("^(?:[a-z][a-z0-9_-]*::|\\[|key:(?!\\d{1,5}(?:/|$))|(?!https?://)[a-z][a-z0-9+.-]*://)", RegexOption.IGNORE_CASE)
    private val HOST_PORT = Regex("^[A-Za-z0-9.-]+:\\d{1,5}(/.*)?$")

    /**
     * An address as it can be fetched: http(s) with a host, at most 2048 long, no spaces, control characters or
     * `< > " \`. A port, a login in the address, a local server and a `|User-Agent=…` tail pass. Without a scheme it
     * passes only as a host with a dot, localhost or host:port (http is then assumed); null for anything else.
     */
    fun url(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || s.length > MAX_URL) return null
        val address = s.substringBefore('|')
        if (address.any { it.isISOControl() || it in BAD_CHARS }) return null
        val scheme = address.substringBefore("://", "").lowercase()
        val full = when {
            scheme == "http" || scheme == "https" -> s
            scheme.isNotEmpty() -> return null
            address.contains(':') && !HOST_PORT.matches(address) -> return null // javascript:, data:, mailto: …
            else -> {
                val host = address.substringBefore('/').substringBefore(':')
                if (!(host.contains('.') || host.equals("localhost", ignoreCase = true) || HOST_PORT.matches(address))) return null
                "http://$s"
            }
        }
        val host = full.substringAfter("://").substringBefore('/').substringBefore('|').substringAfterLast('@').substringBefore(':')
        return full.takeIf { host.isNotEmpty() }
    }

    /**
     * An address typed with the remote, as it was meant: spaces around it and inside the host (a TV keyboard puts one
     * after a dot) go away, and a host without a scheme gets http. What this does not understand comes back trimmed.
     */
    fun typed(raw: String): String {
        val s = raw.trim { it.isWhitespace() || it in INVISIBLE }
        val start = s.indexOf("://").let { if (it < 0) 0 else it + SCHEME_END }
        val end = s.indexOfAny(charArrayOf('/', '?', '|'), start).let { if (it < 0) s.length else it }
        val host = s.substring(0, end).filterNot(Char::isWhitespace)
        return (url(host) ?: host) + s.substring(end)
    }

    /**
     * True for a link of another player's own kind (`portal::[key:…]http…`, `key:…]http…`, `acestream://…`): it holds
     * an address, so it passed for one, and the import then failed without saying why.
     */
    fun isForeign(raw: String): Boolean {
        val s = raw.trim { it.isWhitespace() || it in INVISIBLE }
        return FOREIGN.containsMatchIn(s)
    }

    /** An Xtream login or password: not empty, at most 128, no control characters. */
    fun login(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LOGIN && it.none(Char::isISOControl) }

    /** A name is never a reason to refuse: control characters out, at most 60. */
    fun name(raw: String?): String = raw.orEmpty().filterNot(Char::isISOControl).trim().take(MAX_NAME)
}
