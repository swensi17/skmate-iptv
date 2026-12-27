package tv.own.owntv.player

import tv.own.owntv.core.network.HttpClient

/**
 * A server that takes the connection and then says nothing to the player name we send by default, while any other
 * name is answered at once (traced on a panel that never answered `VLC/3.0.20 LibVLC/3.0.20`, 12 requests of 12,
 * and gave the same playlist to a browser's name in 0.25 s). There is no status to go by, only silence, so a
 * channel that stays silent for [SILENT_MS] is asked for once more under [HttpClient.FALLBACK_USER_AGENT]. An
 * answer to that name is kept for the whole server ([LiveStreamQuirks.rememberBlocksDefaultUserAgent]); silence
 * to it too proves nothing about names: the channel has failed, and the next try there has the usual time under the
 * default name alone, for a server that is slow and takes no other name.
 *
 * A server that has answered the default name is only slow when it is silent, and is never asked this way. Nor is
 * one whose name for the player came from the playlist or the settings. Call it from one thread.
 */
internal class SilentServerRetry {
    private var tried = false

    /** The channel is being asked for under the other name, and nothing has come yet. */
    var trying = false
        private set

    /** A channel is being tuned afresh. */
    fun begin() { tried = false; trying = false }

    /** The name to ask for [url] with, when neither the playlist nor the settings give one. */
    fun agent(url: String): String =
        if (trying) HttpClient.FALLBACK_USER_AGENT else LiveStreamQuirks.defaultUserAgent(url)

    /** How long this open may stay silent before it is called lost. */
    fun openTimeoutMs(usual: Long): Long = if (trying) minOf(usual, OTHER_NAME_MS) else usual

    /** True once per tune: [url] has been silent for [silentMs], and is to be opened again under the other name. */
    fun due(url: String, silentMs: Long, ownAgent: Boolean): Boolean {
        if (tried || ownAgent || silentMs < SILENT_MS || !LiveStreamQuirks.defaultUserAgentUnproven(url)) return false
        tried = true
        if (LiveStreamQuirks.takeSilentToEveryName(url)) return false
        trying = true
        return true
    }

    /** This open came to nothing in its time. True when both names have now been tried, and there is no more to ask. */
    fun spent(url: String): Boolean {
        if (trying) LiveStreamQuirks.rememberSilentToEveryName(url)
        return trying
    }

    /** Something came from the server of [url]. */
    fun answered(url: String, ownAgent: Boolean) {
        if (ownAgent) return
        if (trying) LiveStreamQuirks.rememberBlocksDefaultUserAgent(url) else LiveStreamQuirks.rememberAnswersDefaultUserAgent(url)
        trying = false
    }

    /** This open came to nothing: the next one is under the default name again. */
    fun lost() { trying = false }

    companion object {
        /** A server woken by the first request takes 4 s on average, so not sooner. */
        const val SILENT_MS = 4_000L

        /** The other name's share: enough for a server that is merely slow (6 to 7 s). */
        const val OTHER_NAME_MS = 9_000L
    }
}
