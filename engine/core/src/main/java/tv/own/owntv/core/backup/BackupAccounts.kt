package tv.own.owntv.core.backup

import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.AccountLink
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.epg.EpgSourceJson
import tv.own.owntv.core.epg.WaitingGuide

/**
 * Keeps the logins and passwords of the device's playlists out of a backup without a password, wherever in it they
 * stand: providers put them into the address of everything they serve. The link of an M3U playlist and a guide's own
 * link stay, there is nothing to restore without them, and the screen says so.
 */
internal class BackupAccounts(private val sources: List<SourceEntity>) {
    private class Account(val login: String?, val secret: String?)

    private val accounts: List<Account> = sources.flatMap { source ->
        if (AccountLink.hasAccount(source)) {
            listOf(Account(source.username, source.password), Account(null, source.mac))
        } else {
            listOf(accountIn(source.url))
        }
    }.filterNot { it.secret.isNullOrBlank() }

    /** The playlist whose account is in [url], and the address without it. */
    fun ownerOf(url: String): Pair<SourceEntity, String>? = sources.asSequence()
        .filter(AccountLink::hasAccount)
        // Two playlists may share an account on different servers: the one the guide is on comes first.
        .sortedByDescending { AccountLink.bareServer(url).startsWith(AccountLink.bareServer(it.url), ignoreCase = true) }
        .firstNotNullOfOrNull { source -> AccountLink.strip(url, source.username, source.password)?.let { source to it } }

    /** The whole file without the accounts, the playlists' and the guides' own links apart. */
    fun clean(root: JSONObject): JSONObject = JSONObject().apply {
        root.keys().forEach { key ->
            val value = root.get(key)
            val kept = when (key) {
                "epgSources", "epgDismissed" -> value
                "sources" -> JSONArray().also { out -> (value as JSONArray).each { out.put(cleanSource(it as JSONObject)) } }
                "settings" -> cleaned(cleanSettings(value as JSONObject))
                else -> cleaned(value)
            }
            put(key, kept)
        }
    }

    private fun cleanSource(source: JSONObject): JSONObject = JSONObject().apply {
        source.keys().forEach { key -> put(key, source.get(key).let { if (key in LINKS) it else cleaned(it) }) }
    }

    /** A server that is written with its own login or key is left to be typed again: without them it does not answer. */
    private fun cleanSettings(settings: JSONObject): JSONObject = JSONObject().apply {
        settings.keys().forEach { key ->
            val value = settings.get(key)
            val secret = key == PROXY_USER || (key == PROXY_HOST && '@' in value.toString()) ||
                (value is String && SECRET_LINK.containsMatchIn(value))
            if (!secret) put(key, value)
        }
    }

    private fun cleaned(value: Any): Any = when (value) {
        is JSONObject -> JSONObject().apply { value.keys().forEach { put(cleaned(it) as String, cleaned(value.get(it))) } }
        is JSONArray -> JSONArray().also { out -> value.each { out.put(cleaned(it)) } }
        is String -> LINK.replace(value) { link ->
            accounts.fold(link.value) { url, account -> AccountLink.strip(url, account.login, account.secret) ?: url }
        }
        else -> value
    }

    companion object {
        private const val PROXY_USER = "proxy_user"
        private const val PROXY_HOST = "proxy_host"
        private val LINKS = setOf("url", "epgUrl", "epgUrlOpen")

        /** Text kept as JSON inside JSON writes `\/` for `/`. */
        private val LINK = Regex("(?i)[a-z][a-z0-9+.-]*:(?:\\\\?/){2}[^\\s\"'<>]+")
        private val SECRET_LINK = Regex(
            "(?i)://[^/?#\\s]*@|[?&](?:user(?:name)?|login|pass(?:word)?|token|(?:api_?)?key|auth|secret|sig(?:nature)?)=[^&\\s]",
        )

        private inline fun JSONArray.each(action: (Any) -> Unit) = repeat(length()) { action(get(it)) }

        private fun accountIn(url: String): Account {
            fun parameter(vararg names: String) = names.firstNotNullOfOrNull { name ->
                Regex("(?i)[?&]$name=([^&#]+)").find(url)?.groupValues?.get(1)
            }
            val before = Regex("://([^/?#@:]+):([^/?#@]+)@").find(url)?.groupValues
            return Account(parameter("username", "user", "login") ?: before?.get(1), parameter("password", "pass") ?: before?.get(2))
        }

        /**
         * Four hex signs of the account's hash: enough to tell two accounts on one server apart when a copy comes back,
         * and too few to find the login by.
         */
        fun markOf(source: SourceEntity): String? = source.username?.takeIf { it.isNotBlank() }?.let { login ->
            val text = "${AccountLink.bareServer(source.url).lowercase()}|$login"
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(2).joinToString("") { "%02x".format(it) }
        }
    }
}

/** The guides as a backup writes them: the ones with an address of their own, and the ones a playlist's account opens. */
internal class BackupGuides(val open: List<EpgSource>, val ofPlaylists: JSONArray, val removed: List<String>, val left: Set<Long>) {
    companion object {
        private const val PLAYLIST = "sourceId"
        private const val PLACE = "place"
        private const val REMOVED = "removed"

        /**
         * [accounts] is null for a backup with a password: it keeps every address whole, and only a guide that still
         * waits for its account goes to [ofPlaylists]. A guide of a playlist outside [linked] is left out.
         */
        fun of(list: List<EpgSource>, removed: Collection<String>, accounts: BackupAccounts?, linked: Set<Long>): BackupGuides {
            val open = ArrayList<EpgSource>()
            val left = HashSet<Long>()
            val own = JSONArray()
            list.forEachIndexed { place, guide ->
                val owner = guide.playlist?.let { it to guide.url } ?: accounts?.ownerOf(guide.url)?.let { (s, url) -> s.id to url }
                when {
                    // What a server answered may quote the address it was asked at; a restore never reads it.
                    owner == null -> open += if (accounts != null) guide.copy(lastError = null) else guide
                    owner.first !in linked -> left += guide.id
                    else -> {
                        val alone = EpgSourceJson.write(listOf(guide.copy(url = owner.second, lastError = null, playlist = null)))
                        own.put(JSONArray(alone).getJSONObject(0).put(PLAYLIST, owner.first).put(PLACE, place))
                    }
                }
            }
            val links = removed.filter { url ->
                val owner = WaitingGuide.playlistOf(url)?.let { it to WaitingGuide.urlOf(url) }
                    ?: accounts?.ownerOf(url)?.let { (s, stripped) -> s.id to stripped }
                    ?: return@filter true
                if (owner.first in linked) own.put(JSONObject().put(PLAYLIST, owner.first).put(REMOVED, owner.second))
                false
            }
            return BackupGuides(open, own, links, left)
        }

        /** The guides of [ofPlaylists] put back between [open] ones, their addresses filled where the playlist has its account. */
        fun read(open: List<EpgSource>, ofPlaylists: JSONArray?, playlist: (Long) -> SourceEntity?): Pair<List<EpgSource>, List<String>> {
            val list = open.toMutableList()
            val removed = ArrayList<String>()
            for (i in 0 until (ofPlaylists?.length() ?: 0)) {
                val entry = ofPlaylists?.optJSONObject(i) ?: continue
                val owner = playlist(entry.optLong(PLAYLIST, -1)) ?: continue
                val known = owner.takeUnless { it.password.isNullOrBlank() }
                entry.optString(REMOVED).takeIf { it.isNotEmpty() }?.let { url ->
                    removed += AccountLink.fill(url, known?.username, known?.password) ?: WaitingGuide.removed(owner.id, url)
                }
                EpgSourceJson.parse("[$entry]").firstOrNull()?.let { guide ->
                    val whole = AccountLink.fill(guide.url, known?.username, known?.password)
                    val back = if (whole != null) guide.copy(url = whole) else guide.copy(playlist = owner.id)
                    list.add(entry.optInt(PLACE, list.size).coerceIn(0, list.size), back)
                }
            }
            return list to removed
        }
    }
}
