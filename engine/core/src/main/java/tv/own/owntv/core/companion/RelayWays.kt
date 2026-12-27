package tv.own.owntv.core.companion

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray

/**
 * One address of the service that gives the codes, [base] without a scheme. [id] belongs to it for good and goes into the
 * QR: the phone's page asks the same address.
 */
data class RelayWay(val id: String, val base: String) {
    /** Over plain HTTP where HTTPS gives no answer (see [PhoneRelay.Code.plain]). */
    fun url(plain: Boolean): String = (if (plain) "http://" else "https://") + base

    companion object {
        /** The address every version knew before there were several: a code or a QR without an id belongs to it. */
        val FIRST = RelayWay("1", "nutrokstore.xyz/skmate/tv/pair")
    }
}

/**
 * The addresses of the service: some networks close one of them whole. The site's list ([LIST]) is kept from one
 * opening to the next, the built-in one stands until it has come once, and the address that gave a code last goes first.
 */
class RelayWays(private val prefs: SharedPreferences) {

    fun known(): List<RelayWay> {
        val all = (prefs.getString(KEY_LIST, null)?.let(::parse).orEmpty() + BUILT_IN).distinctBy { it.id }
        val last = prefs.getString(KEY_LAST, null)
        return all.sortedByDescending { it.id == last }
    }

    /**
     * The MQTT brokers of the kept list (`{"id":"m1","mqtt":"host:port/path"}`). Versions before 2.9.24 and the phone's old
     * page read only entries with a `base` and pass these by. None is built in: the phone's page learns to use a broker
     * when the site names one.
     */
    fun brokers(): List<MailWay> = prefs.getString(KEY_LIST, null)?.let(::parseBrokers).orEmpty()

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
        private val ID = Regex("[A-Za-z0-9]{1,8}")
        private val BASE = Regex("""[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+(:\d{1,5})?(/[A-Za-z0-9_~-][A-Za-z0-9._~-]*)*""")

        /**
         * `[{"id":"1","base":"host/path"}]` in the order they are asked; anything else in it is left out. The same file
         * serves LG and Samsung and the phone's page.
         */
        internal fun parse(text: String): List<RelayWay> {
            val all = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
            return (0 until all.length()).mapNotNull { all.optJSONObject(it) }
                .map { RelayWay(it.optString("id"), it.optString("base")) }
                .filter { ID.matches(it.id) && BASE.matches(it.base) }
                .distinctBy { it.id }.distinctBy { it.base }.take(MOST)
        }

        internal fun parseBrokers(text: String): List<MailWay> {
            val all = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
            return (0 until all.length()).mapNotNull { all.optJSONObject(it) }
                .map { MailWay(it.optString("id"), it.optString("mqtt")) }
                .filter { ID.matches(it.id) && BASE.matches(it.at) }
                .distinctBy { it.id }.take(MOST)
        }
    }
}
