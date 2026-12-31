package tv.own.owntv.core.epg

/** Guides that came from a backup without a password and wait until their playlist has its account again. */
internal object WaitingGuide {
    /** A removed guide is only an address, so the playlist it waits for stands before it. */
    private val REMOVED = Regex("waits:(\\d+) (.+)")

    fun removed(playlist: Long, openUrl: String): String = "waits:$playlist $openUrl"

    fun playlistOf(removed: String): Long? = REMOVED.matchEntire(removed)?.groupValues?.get(1)?.toLongOrNull()

    fun urlOf(removed: String): String = REMOVED.matchEntire(removed)?.groupValues?.get(2) ?: removed

    fun filled(removed: String, login: String?, password: String?): String =
        AccountLink.fill(urlOf(removed), login, password) ?: removed

    /** [list] with the account of [playlist] in its guides; one that turns out to be on the list already goes. */
    fun filled(list: List<EpgSource>, playlist: Long, login: String?, password: String?): List<EpgSource> {
        val here = list.filter { it.playlist != playlist }.mapTo(HashSet()) { GuideKey.of(it.url) }
        return list.mapNotNull { guide ->
            if (guide.playlist != playlist) return@mapNotNull guide
            val url = AccountLink.fill(guide.url, login, password) ?: return@mapNotNull guide
            guide.copy(url = url, playlist = null, lastError = null, retryAt = null, refusals = 0)
                .takeIf { here.add(GuideKey.of(url)) }
        }
    }
}
