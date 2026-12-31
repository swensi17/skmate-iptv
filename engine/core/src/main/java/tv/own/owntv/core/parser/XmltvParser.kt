package tv.own.owntv.core.parser

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream

/** One `<programme>`. The same object is filled again for the next one: take from it what is to be kept. */
class XmltvProgramme {
    /** Trimmed and lowercased, as the guide tables keep it. */
    var channelKey = ""
        internal set
    var startMs = 0L
        internal set
    var stopMs = 0L
        internal set
    var title = ""
        internal set

    /** Cleaned ([EpgText]); null when there is none or [XmltvWanted.TITLE] was asked for. */
    var description: String? = null
        internal set

    /** The feed has a text for it, given here or not. */
    var hasText = false
        internal set
    var details = EpgDetails.NONE
        internal set
}

/** How much of a programme is worth reading, decided from its channel and times. */
enum class XmltvWanted { NOTHING, TITLE, ALL }

/** What a feed looked like. */
class XmltvFeed(
    /**
     * Every programme belongs to a `<channel>` listed before it, so the list of the feed's channels tells whose
     * programmes it has.
     */
    val listsItsChannels: Boolean,
)

/**
 * Streaming XMLTV guide parser: each `<channel>` and `<programme>` goes to a callback, the caller stores them in
 * chunks and filters to a time window.
 *
 * A feed is hundreds of thousands of programmes of which most are left out, and a general XML reader spends as much
 * on each of those as on the rest. [XmltvScanner] finds where an element ends without taking it apart, and reads the
 * usual shape of one itself. Whatever is unusual in an element, that element alone goes through [XmltvElement].
 */
object XmltvParser {
    private const val TAG = "XmltvParser"

    /** Elements between two calls of `onPortion`: a fraction of a second on a weak TV. */
    private const val PORTION = 500

    /**
     * Parse an XMLTV stream. [onChannel] gets (id, displayName, iconUrl — the feed's `<icon src>` channel logo, null
     * when absent or not an http(s) URL). If [channelFilter] is present, programmes whose normalized channel id is
     * not in the set are skipped unread, as are those [wanted] has no use for. [onPortion] is called every
     * [PORTION] elements, skipped ones too. Gzip is detected from the magic bytes.
     */
    suspend fun parse(
        input: InputStream,
        onChannel: suspend (id: String, displayName: String?, iconUrl: String?) -> Unit,
        onProgramme: suspend (XmltvProgramme) -> Unit,
        channelFilter: Set<String>? = null,
        wanted: (channelKey: String, startMs: Long, stopMs: Long) -> XmltvWanted = { _, _, _ -> XmltvWanted.ALL },
        onPortion: suspend () -> Unit = {},
    ): XmltvFeed {
        val startedAt = SystemClock.elapsedRealtime()
        val filter = channelFilter?.mapTo(HashSet(channelFilter.size * 2)) { it.trim().lowercase() }
        val listed = HashSet<String>()
        val context = currentCoroutineContext()
        val scanner = XmltvScanner(xmltvReader(input))
        val reader = XmltvElementReader(scanner)
        val programme = XmltvProgramme()
        var listsItsChannels = true
        var channels = 0
        var programmes = 0
        var skipped = 0
        var elements = 0
        while (true) {
            val kind = scanner.next() ?: break
            if (++elements % PORTION == 0) {
                context.ensureActive()
                onPortion()
            }
            if (kind == XmltvScanner.Kind.CHANNEL) {
                val channel = reader.channel() ?: continue
                val key = channel.id.trim().lowercase()
                if (key.isEmpty() || !listed.add(key)) continue
                onChannel(channel.id, channel.name, channel.icon)
                channels++
                continue
            }
            val answer = reader.programme(programme, filter, wanted)
            if (listsItsChannels && programme.channelKey.isNotEmpty() && programme.channelKey !in listed) {
                listsItsChannels = false
            }
            when (answer) {
                XmltvElementReader.Answer.READ -> {
                    onProgramme(programme)
                    programmes++
                }
                XmltvElementReader.Answer.OTHER_CHANNEL, XmltvElementReader.Answer.LEFT_OUT -> skipped++
            }
        }
        context.ensureActive()
        Log.d(
            TAG,
            "parse end channels=$channels programmes=$programmes skipped=$skipped unusual=${reader.unusual} " +
                "filter=${filter?.size ?: -1} listed=$listsItsChannels totalMs=${SystemClock.elapsedRealtime() - startedAt}",
        )
        return XmltvFeed(listsItsChannels)
    }
}
