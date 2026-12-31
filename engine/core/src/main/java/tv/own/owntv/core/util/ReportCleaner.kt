package tv.own.owntv.core.util

import java.net.URLEncoder
import tv.own.owntv.core.database.entity.SourceEntity

/**
 * What a crash, the live journal and a problem report may say. A viewer sends these on, so an address is cut to its
 * server, and logins, passwords, keys and tokens go, wherever they stand. The one place that decides it: text passes
 * here when it is written and again when it leaves, because an older build wrote its files as they came.
 */
object ReportCleaner {
    private const val GONE = "***"
    private const val MAX_LINE = 4_000
    private const val MIN_KNOWN = 4
    private const val MAX_CAUSES = 8

    /** A link ends at a space only: a password may hold a quote, a bracket or a comma. */
    private val LINK = Regex("([A-Za-z][A-Za-z0-9+.-]*):(?:\\\\?/){2}(\\S+)")
    private val SERVER = Regex("^(?:\\[[0-9A-Fa-f:]+\\]|[A-Za-z0-9._-]+)(?::\\d{1,5})?")

    /** The whole rest of the line: a header's value has parts, and the code stands in the last one. */
    private val HEADER = Regex("(?i)\\b((?:proxy-)?authorization|(?:set-)?cookie)(\"?\\s*[=:]\\s*).*")
    private val SCHEME = Regex("(?i)\\b(bearer|basic|digest)\\s+[A-Za-z0-9+/=._~-]{8,}")
    private val VALUE = Regex(
        "(?i)((?:\\w*(?:password|passwd|token|secret|signature)|\\b(?:username|user|login|pass|pwd|(?:api[_-]?)?key|mac|auth|sig))" +
            "\"?\\s*[=:]\\s*)(\"[^\"]*\"|'[^']*'|[^\\s&]+)",
    )

    /** `/live/login/password/…` and `/login/password/123.ts` without a server before them. */
    private val PATH = Regex("(?i)(^|[\\s\"'(=\\[/])(live|movie|series|vod|timeshift)/[^/\\s]+/[^/\\s]+")
    private val SHORT_PATH = Regex("(^|[\\s\"'(=\\[])/[^/\\s]+/[^/\\s]+/(\\d+(?:\\.\\w+)?)(?!\\S*/)")
    private val BEFORE_SERVER = Regex("[^\\s/:@\"'(]+:\\S+@(?=[\\w-]+\\.[\\w.-]+)")

    /** `at a.b.C.d(File.kt:12)`, `... 12 more`: nothing of the viewer's is in them, and they are what a crash is read by. */
    private val FRAME = Regex("^\\s*(?:at [^\\s(]+(?: [^\\s(]+)*\\([^()\\s]*(?: [^()\\s]+)*\\)|\\.\\.\\. \\d+ (?:more|common frames omitted))\\s*$")

    /** `Caused by: a.b.CException: text`: the class stays as it is. */
    private val THROWN = Regex("^(\\s*(?:Caused by: |Suppressed: )?(?:[\\w$]+\\.)+[\\w$]+)(?:: (.*))?$")

    @Volatile private var known: Regex? = null

    /** The accounts of the saved playlists: what the app knows to be a secret goes even where nothing says so. */
    fun remember(sources: List<SourceEntity>) {
        known = knownIn(sources.flatMap(::secretsOf))
    }

    private fun knownIn(values: List<String>): Regex? = values
        .map { it.trim() }
        .filter { it.length >= MIN_KNOWN }
        .flatMap { listOf(it, URLEncoder.encode(it, "UTF-8"), URLEncoder.encode(it, "UTF-8").replace("+", "%20")) }
        .distinct()
        .sortedByDescending { it.length }
        .takeIf { it.isNotEmpty() }
        ?.joinToString("|", "(?i)(?<![A-Za-z0-9])(?:", ")(?![A-Za-z0-9])") { Regex.escape(it) }
        ?.toRegex()

    private fun secretsOf(source: SourceEntity): List<String> {
        val inLink = VALUE.findAll(source.url.substringAfter('?', "")).map { it.groupValues[2] }
        val before = source.url.substringAfter("://").substringBefore('/').substringBeforeLast('@', "").split(':', limit = 2)
        return listOfNotNull(
            source.username, source.password, source.mac, source.stalkerSerialNumber, source.stalkerDeviceId,
            source.stalkerDeviceId2, source.stalkerSignature,
        ) + inLink + before
    }

    /** [text] with nothing private in it; the lines of a stack trace come through as they are. */
    fun clean(text: String): String = text.lineSequence().joinToString("\n") { whole ->
        val line = if (whole.length > MAX_LINE) whole.take(MAX_LINE) + "…" else whole
        if (FRAME.matches(line)) return@joinToString line
        val thrown = THROWN.matchEntire(line) ?: return@joinToString cleanLine(line)
        val message = thrown.groups[2]?.value ?: return@joinToString line
        "${thrown.groupValues[1]}: ${cleanLine(message)}"
    }

    /** [clean], or the bare trace when the text cannot be read: a crash is written down whatever its message does. */
    fun crash(error: Throwable, trace: (Throwable) -> String): String =
        runCatching { clean(trace(error)) }.getOrElse { bare(error) }

    private fun cleanLine(line: String): String {
        var out = line
        known?.let { out = it.replace(out, GONE) }
        out = LINK.replace(out) { "${it.groupValues[1]}://${serverOf(it.groupValues[2])}${tailOf(it.groupValues[2])}" }
        out = HEADER.replace(out) { it.groupValues[1] + it.groupValues[2] + GONE }
        out = SCHEME.replace(out) { "${it.groupValues[1]} $GONE" }
        out = VALUE.replace(out) { it.groupValues[1] + GONE }
        out = PATH.replace(out) { "${it.groupValues[1]}${it.groupValues[2]}/$GONE/$GONE" }
        out = SHORT_PATH.replace(out) { "${it.groupValues[1]}/$GONE/$GONE/${it.groupValues[2]}" }
        return BEFORE_SERVER.replace(out, "$GONE@")
    }

    /** The server of an address, behind `login:password@` even when the password holds a slash. */
    private fun serverOf(address: String): String {
        val first = address.substringBefore('/').substringBefore('?').substringBefore('#')
        val behind = if ('@' in first || ':' !in first) first else address.substringBefore('?').takeIf { '@' in it } ?: first
        return SERVER.find(behind.substringAfterLast('@'))?.value ?: GONE
    }

    /** What closed the sentence the address stood in. */
    private fun tailOf(address: String): String = if (address.endsWith(':') || address.endsWith(',')) address.takeLast(1) else ""

    /** The classes and the lines of [error] and nothing of its text. */
    private fun bare(error: Throwable): String = buildString {
        val seen = HashSet<Throwable>()
        var next: Throwable? = error
        while (next != null && seen.size < MAX_CAUSES && seen.add(next)) {
            appendLine(if (seen.size == 1) next.javaClass.name else "Caused by: ${next.javaClass.name}")
            next.stackTrace.forEach { appendLine("\tat $it") }
            next = next.cause
        }
    }
}
