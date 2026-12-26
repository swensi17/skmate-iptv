package tv.own.owntv.core.live

/**
 * Whether the provider can tell whose viewing a stream address is: a login or the viewer's own key stands in it.
 * What is opened with one key is counted together, and too many at once stop the picture, so nothing is opened by
 * such an address that the viewer did not ask for.
 */
object PersonalAddress {
    private val ADDRESS = Regex("^https?://([^/?#]+)(/[^?#]*)?(\\?[^#]*)?", RegexOption.IGNORE_CASE)
    private val XTREAM_KIND = Regex("^/(live|movie|series|timeshift)/", RegexOption.IGNORE_CASE)
    private val XTREAM_SHORT = Regex("^/[^/]+/[^/]+/\\d+(\\.\\w+)?$", RegexOption.IGNORE_CASE)
    private val LOGIN = Regex("[?&](username|password|mac|token|key|auth|hash|sid|uid|user|u|t)=", RegexOption.IGNORE_CASE)

    /** Long with digits in it, or in capitals. */
    private val KEY = Regex("(?=.*\\d)[\\w-]{8,}|[A-Z][A-Z0-9]{5,}|.{24,}")

    /** True for an address that cannot be read, too. */
    fun isPersonal(url: String): Boolean {
        val (host, path, query) = ADDRESS.find(url)?.destructured ?: return true
        return '@' in host || XTREAM_KIND.containsMatchIn(path) || XTREAM_SHORT.matches(path) || LOGIN.containsMatchIn(query) ||
            path.split('/').dropLast(1).any(KEY::matches) || query.drop(1).split('&').any { KEY.matches(it.substringAfter('=')) }
    }
}
