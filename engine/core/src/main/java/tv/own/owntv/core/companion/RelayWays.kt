package tv.own.owntv.core.companion

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONObject

/** One address of the service that gives the codes. [id] goes into the QR: the phone's page asks the same address. */
data class RelayWay(val id: String, val url: String) {
    /** The address itself: over plain HTTP where HTTPS gives no answer (see [PhoneRelay.Code.plain]). */
    fun base(plain: Boolean): String = if (plain) url.replaceFirst("https://", "http://") else url

    companion object {
        /** The address every version knew before there were several: a code or a QR without an id belongs to it. */
        val FIRST = RelayWay("1", "https://nutrokstore.xyz/skmate/tv/pair")
    }
}

/**
 * The addresses of the service: some networks close one of them whole. The site's list ([LIST]) is kept from one
 * opening to the next, the built-in one stands until it has come once, and the address that gave a code last goes first.
 */
class RelayWays(private val prefs: SharedPreferences) {

    fun known(): List<RelayWay> {
        val all = prefs.getString(KEY_LIST, null)?.let(::parse).orEmpty().ifEmpty { BUILT_IN }
        val last = prefs.getString(KEY_LAST, null)
        return all.sortedByDescending { it.id == last }
    }

    /** The site's list has come. An answer that holds no address (a provider's page, an empty file) changes nothing. */
    fun came(text: String): List<RelayWay> {
        val ways = parse(text)
        if (ways.isNotEmpty()) prefs.edit { putString(KEY_LIST, text) }
        return ways
    }

    fun answered(way: RelayWay) = prefs.edit { putString(KEY_LAST, way.id) }

    companion object {
        const val LIST = "https://skmate.uz/ways.json"
        val BUILT_IN = listOf(RelayWay.FIRST)

        private const val KEY_LIST = "list"
        private const val KEY_LAST = "last"
        private const val MOST = 8
        private val ID = Regex("[a-z0-9]{1,8}")
        private val URL = Regex("""https://[A-Za-z0-9.-]+(:\d{1,5})?(/[A-Za-z0-9._~-]+)*""")

        /** `{"pair":[{"id":"1","url":"https://…"}]}` in the order they are asked; anything else is left out. */
        internal fun parse(text: String): List<RelayWay> {
            val all = runCatching { JSONObject(text) }.getOrNull()?.optJSONArray("pair") ?: return emptyList()
            return (0 until all.length()).mapNotNull { all.optJSONObject(it) }
                .map { RelayWay(it.optString("id"), it.optString("url").trimEnd('/')) }
                .filter { ID.matches(it.id) && URL.matches(it.url) }
                .distinctBy { it.id }.take(MOST)
        }
    }
}
