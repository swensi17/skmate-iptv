package tv.own.owntv.core.epg

import java.net.URLDecoder
import java.net.URLEncoder
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

/**
 * An address made of a playlist's account (`xmltv.php?username=…&password=…`, `/live/…/…/1.ts`) with the login and
 * the password taken out of it, and put back once the playlist has them again. A backup without a password carries
 * such addresses in this open form.
 */
object AccountLink {
    private const val LOGIN = "{login}"
    private const val PASSWORD = "{password}"
    private const val SHORT = 5

    /** What a login or a password can be in an address: a path segment, a parameter's value, `login:password@`. */
    private val PART = Regex("[^/\\\\?&=#@:,;\\s\"'<>]+")

    /** A server address names its account before the host or in the query, never in the path. */
    private val BEFORE_HOST = Regex("(?<=:(?:\\\\?/){2})[^/?#]*@")

    /** The two ways a panel writes an account into what it serves; `\/` stands for `/` in JSON kept inside JSON. */
    private val NAMED = Regex("(?i)(?<=[?&])(user(?:name)?|login|pass(?:word)?)=[^&#\\\\\\s]*")
    private val IN_PATH = Regex("(?i)(/(?:live|movie|series|timeshift)\\\\?/)[^/\\\\?#]+(\\\\?/)[^/\\\\?#]+(?=\\\\?/\\d)")

    /** Whether [url] still waits for its playlist's account. */
    fun isOpen(url: String): Boolean = LOGIN in url || PASSWORD in url

    /** [url] without the account, or null when the account is not in it. */
    fun strip(url: String, login: String?, password: String?): String? {
        val secret = password?.takeIf { it.isNotBlank() }
        val name = login?.takeIf { it.isNotBlank() }
        if (secret == null && name == null) return null
        // A password written raw may itself hold the signs that divide an address.
        val whole = if (secret != null && !PART.matches(secret)) url.replace(secret, PASSWORD) else url
        var hasSecret = whole != url
        var hasName = false
        val out = PART.replace(whole) { part ->
            val value = part.value
            when {
                name != null && value.means(name) && (!hasName || !value.means(secret.orEmpty())) -> {
                    hasName = true
                    LOGIN
                }
                secret != null && value.means(secret) -> {
                    hasSecret = true
                    PASSWORD
                }
                else -> value
            }
        }
        // A password of a few signs can stand in any address by chance; with the login beside it, it is the account.
        val byChance = name != null && !hasName && secret.orEmpty().length < SHORT
        return out.takeIf { if (secret != null) hasSecret && !byChance else hasName }
    }

    /** [url] without any account, whoever's it is: a deleted playlist leaves addresses behind and no account to look for. */
    fun hide(url: String): String {
        val bare = BEFORE_HOST.replace(url, "$LOGIN:$PASSWORD@")
        val named = NAMED.replace(bare) {
            val name = it.groupValues[1]
            name + "=" + if (name.startsWith("pass", ignoreCase = true)) PASSWORD else LOGIN
        }
        return IN_PATH.replace(named) { it.groupValues[1] + LOGIN + it.groupValues[2] + PASSWORD }
    }

    /** [url] with the account back in its place, or null while there is no login to put there. */
    fun fill(url: String, login: String?, password: String?): String? {
        if (!isOpen(url)) return url
        if (login.isNullOrBlank()) return null
        return url.replace(LOGIN, encoded(login)).replace(PASSWORD, encoded(password.orEmpty()))
    }

    /** A server address without `login:password@` and without its query. */
    fun bareServer(url: String): String =
        BEFORE_HOST.replace(url.trim(), "").substringBefore('?').substringBefore('#').trimEnd('/')

    /** A server address as typed, unless its account is written into it. */
    fun withoutAccount(url: String): String = if ('@' in url || '?' in url) bareServer(url) else url

    /** The kinds of playlist that keep an account beside the address; an M3U link is the account itself. */
    fun hasAccount(source: SourceEntity): Boolean = source.type == SourceType.XTREAM || source.type == SourceType.STALKER

    private fun String.means(secret: String): Boolean =
        secret.isNotEmpty() && (this == secret || runCatching { URLDecoder.decode(this, "UTF-8") }.getOrNull() == secret)

    private fun encoded(value: String): String = URLEncoder.encode(value, "UTF-8")
}
