package tv.own.owntv.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.stalker.StalkerEpgLoader

class ErrorMessagesTest {
    @Test
    fun `known host resolution failure is classified for localized presentation`() {
        assertEquals(
            FriendlySyncFailure.Unreachable,
            classifySyncFailure("Unable to resolve host example.test", online = true),
        )
    }

    @Test
    fun `HTTP 429 is worded, not shown as a code`() {
        assertEquals(FriendlySyncFailure.RateLimited, classifySyncFailure("HTTP 429 for https://a.example/e.xml", online = true))
    }

    /**
     * Both guide sources that can answer perfectly and carry nothing. Before this, the portal's
     * message fell through to [FriendlySyncFailure.Unknown] and was shown as raw English in every
     * language, and the XMLTV one had no message at all so the row showed no error whatsoever.
     */
    @Test
    fun `a guide that answered with nothing is classified rather than shown raw`() {
        assertEquals(
            FriendlySyncFailure.GuideEmpty,
            classifySyncFailure(StalkerEpgLoader.PortalHasNoGuideException().message, online = true),
        )
        assertEquals(
            FriendlySyncFailure.GuideEmpty,
            classifySyncFailure(EpgRepository.NoProgrammesInWindowException().message, online = true),
        )
    }

    /** A guide with programmes for other channels than the playlists' is not "empty, try later". */
    @Test
    fun `a guide that matches no playlist channel is told apart from an empty one`() {
        assertEquals(
            FriendlySyncFailure.GuideMatchesNoChannel,
            classifySyncFailure(EpgRepository.GuideMatchesNoChannelException().message, online = true),
        )
    }

    @Test
    fun `a web page in place of a playlist is said in words`() {
        assertEquals(
            FriendlySyncFailure.NotAPlaylist,
            classifySyncFailure(tv.own.owntv.core.sync.M3uSyncer.NotAPlaylistException().message, online = true),
        )
    }

    @Test
    fun `a playlist with nothing in it is said in words`() {
        assertEquals(
            FriendlySyncFailure.PlaylistEmpty,
            classifySyncFailure(tv.own.owntv.core.sync.M3uSyncer.EmptyPlaylistException().message, online = true),
        )
    }

    @Test
    fun `a refused certificate is said as one, whatever the system calls it`() {
        listOf(
            "java.security.cert.CertPathValidatorException: Trust anchor for certification path not found.",
            "Chain validation failed",
            "Unacceptable certificate: CN=Root YR",
            "Hostname h.tv not verified:",
            "SSL handshake aborted: ssl=0x7f: I/O error during system call",
        ).forEach { assertEquals(it, FriendlySyncFailure.SecureConnectionFailed, classifySyncFailure(it, online = true)) }
    }

    @Test
    fun `the system's no internet does not hide what the server answered`() {
        assertEquals(FriendlySyncFailure.NotFound, classifySyncFailure("HTTP 404 for http://h", online = false))
        assertEquals(FriendlySyncFailure.SecureConnectionFailed, classifySyncFailure("Chain validation failed", online = false))
        assertEquals(FriendlySyncFailure.Offline, classifySyncFailure("Unable to resolve host h.tv", online = false))
        assertEquals(FriendlySyncFailure.Offline, classifySyncFailure(null, online = false))
    }

    @Test
    fun `unmapped external failure preserves its raw text`() {
        val raw = "Provider-specific failure code X17"

        assertEquals(
            FriendlySyncFailure.Unknown(raw),
            classifySyncFailure(raw, online = true),
        )
    }
}
