package tv.own.owntv.core.live

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity

/**
 * Live rewind sequencing — the half of the feature that decides *where* in the archive the user is,
 * with no player, no database and no view model, exactly as [CatchupJumps] tests the offsets it offers.
 *
 * What is pinned here is what the rewind gets wrong when it breaks in the field: a rapid burst of
 * button presses loading the archive more than once, a jump stacking on top of the previous one
 * instead of replacing it, an offset that outlives the stream it was counting against, and the
 * "behind live" figure surviving an error screen.
 *
 * Time is injected, so a "second" costs a millisecond here.
 */
class LiveTimeshiftTest {

    private val channel = ChannelEntity(
        sourceId = 1, categoryId = null, name = "Sports 1", streamUrl = "http://x/1.ts", remoteId = "1",
        catchup = true, catchupDays = 2,
    )
    private val noArchive = channel.copy(catchup = false)

    /** A stream that is playing, at a position the test can move. */
    private class FakePlayback(
        override var positionMs: Long = 0,
        override var hasError: Boolean = false,
        override var hasActiveStream: Boolean = true,
    ) : LiveTimeshift.Playback

    private class Harness(
        val playback: FakePlayback = FakePlayback(),
        val loadSucceeds: Boolean = true,
        /** The instant the opened archive really starts at, given the one asked for. */
        val effectiveStart: (Long) -> Long = { it },
        /** How far the live picture trails the clock. */
        var liveLagMs: Long? = null,
        coalesceMs: Long = 20,
    ) {
        val scope = CoroutineScope(Dispatchers.Default)
        var now = 1_000_000_000L
        val loads = mutableListOf<Pair<Long, Int>>() // startMs to offsetSec
        var liveEdgeRequests = 0

        /** The load under way: until it is over, a stop of the archive is not a new one. */
        @Volatile private var opening: Job? = null

        val timeshift = LiveTimeshift(
            scope = scope,
            playback = playback,
            loadArchive = { _, startMs, offsetSec ->
                opening = currentCoroutineContext().job
                loads += startMs to offsetSec
                if (loadSucceeds) effectiveStart(startMs) else null
            },
            onLiveEdge = { liveEdgeRequests++ },
            nowMs = { now },
            coalesceMs = coalesceMs,
            tickMs = 10,
            liveLagMs = { liveLagMs },
        )

        /** Wait until [condition] holds, or fail the test. Real time, but only milliseconds of it. */
        fun await(what: String, condition: () -> Boolean) = runBlocking {
            repeat(200) {
                if (condition()) return@runBlocking
                delay(5)
            }
            throw AssertionError("timed out waiting for $what")
        }

        fun awaitOpened(count: Int) = await("load $count") {
            loads.size == count && opening?.isCompleted == true && timeshift.watchingWallMs.value != null
        }

        fun stop() = scope.cancel()
    }

    @Test
    fun `a channel without an archive cannot be rewound`() {
        val h = Harness()
        h.timeshift.beginAt(noArchive, 600)
        h.timeshift.scrub(noArchive, 30)
        assertNull(h.timeshift.offsetSec.value)
        assertFalse(h.timeshift.isRewound)
        assertEquals(emptyList<Int>(), h.timeshift.jumpOptions(noArchive))
        h.stop()
    }

    @Test
    fun `a burst of presses loads the archive once, at the final point`() {
        val h = Harness()
        repeat(5) { h.timeshift.scrub(channel, 30) }
        // The counter follows every press; the first one lands on the archive's one-minute minimum.
        assertEquals(180, h.timeshift.offsetSec.value)
        h.await("the coalesced load") { h.loads.isNotEmpty() }
        runBlocking { delay(40) }
        assertEquals(1, h.loads.size)
        assertEquals(180, h.loads.single().second)
        assertEquals(h.now - 180_000L, h.loads.single().first)
        h.stop()
    }

    @Test
    fun `a rewind from live counts back from the frame on screen, not the clock`() {
        val h = Harness(liveLagMs = 18_000L)
        h.timeshift.beginAt(channel, 60)
        h.await("the load") { h.loads.isNotEmpty() }
        // A minute before the picture the viewer saw, which itself trailed the clock by 18 s.
        assertEquals(h.now - 78_000L, h.loads.single().first)
        // The lag is kept for the whole rewind: a later lag reading does not move it.
        h.liveLagMs = 40_000L
        h.timeshift.scrub(channel, 60)
        h.await("the second load") { h.loads.size == 2 }
        assertEquals(h.now - 138_000L, h.loads.last().first)
        // And "behind live" is measured against that picture: the archive at its start is 2 min behind it.
        h.await("the counter") { h.timeshift.offsetSec.value == 120 }
        h.stop()
    }

    @Test
    fun `a return to a channel's archive opens it without waiting for more presses`() {
        val h = Harness(coalesceMs = 60_000)
        h.timeshift.beginAt(channel, 900, atOnce = true)
        h.await("the load") { h.loads.isNotEmpty() }
        assertEquals(h.now - 900_000L, h.loads.single().first)
        h.stop()
    }

    @Test
    fun `a jump aims at an offset rather than stacking on the previous one`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 900)
        h.timeshift.beginAt(channel, 1_800)
        assertEquals(1_800, h.timeshift.offsetSec.value)
        h.await("the load") { h.loads.isNotEmpty() }
        assertEquals(1_800, h.loads.last().second)
        h.stop()
    }

    @Test
    fun `a jump is clamped to the depth of the archive`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 30 * 24 * 3600) // a month back, on a 2-day archive
        assertEquals(2 * 24 * 3600, h.timeshift.offsetSec.value)
        h.stop()
    }

    @Test
    fun `a short rewind never asks the archive for the live edge itself`() {
        val h = Harness()
        h.timeshift.scrub(channel, 30)
        h.await("the load") { h.loads.isNotEmpty() }
        assertEquals(CatchupJumps.MIN_OFFSET_SEC, h.loads.single().second)
        assertEquals(h.now - CatchupJumps.MIN_OFFSET_SEC * 1000L, h.loads.single().first)
        assertEquals(CatchupJumps.MIN_OFFSET_SEC, h.timeshift.offsetSec.value) // the counter says where it really is
        h.stop()
    }

    @Test
    fun `a step forward inside the last minute goes live rather than back to the minimum`() {
        val h = Harness()
        h.timeshift.beginAt(channel, CatchupJumps.MIN_OFFSET_SEC)
        h.timeshift.scrub(channel, -30)
        assertEquals(1, h.liveEdgeRequests)
        h.stop()
    }

    @Test
    fun `scrubbing forward to the live edge hands back instead of loading an archive`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 60)
        h.timeshift.scrub(channel, -60)
        assertEquals(1, h.liveEdgeRequests)
        assertEquals(60, h.timeshift.offsetSec.value) // the caller decides; nothing is cleared here
        h.stop()
    }

    @Test
    fun `the counters follow playback, and the offset shrinks as the archive plays forward`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 600)
        h.await("the archive to load") { h.loads.isNotEmpty() }
        val startMs = h.loads.single().first
        h.playback.positionMs = 300_000 // five minutes into a ten-minute rewind
        h.await("the counters") { h.timeshift.offsetSec.value == 300 }
        assertEquals(startMs + 300_000, h.timeshift.watchingWallMs.value)
        h.stop()
    }

    /**
     * An Xtream archive starts on the minute, up to 59 s before the instant asked for. Both counters
     * must be measured from where it really starts, or "behind live" and the HUD clock are a minute off.
     */
    @Test
    fun `the counters are measured from where the archive really starts`() {
        val h = Harness(effectiveStart = { it - Math.floorMod(it, 60_000L) })
        h.now = 1_000_000_010_000L // hh:mm:50
        h.timeshift.beginAt(channel, 600)
        h.await("the archive to load") { h.loads.isNotEmpty() }
        val floored = h.loads.single().first - 50_000L
        // Ten minutes asked for, ten minutes and fifty seconds served: that is what the picture shows.
        h.await("the counters") { h.timeshift.offsetSec.value == 650 }
        assertEquals(floored, h.timeshift.watchingWallMs.value)
        h.playback.positionMs = 50_000
        h.await("the counters to follow") { h.timeshift.offsetSec.value == 600 }
        assertEquals(floored + 50_000, h.timeshift.watchingWallMs.value)
        h.stop()
    }

    /** Which archives start on the minute: Xtream, and an M3U `xc` channel unless a template wins. */
    @Test
    fun `xtream archives start on the minute`() {
        val xtream = tv.own.owntv.core.model.SourceType.XTREAM
        val m3u = tv.own.owntv.core.model.SourceType.M3U
        assertTrue(LiveArchiveUrls.startsOnTheMinute(xtream, null, null))
        assertTrue(LiveArchiveUrls.startsOnTheMinute(m3u, " XC ", null))
        assertFalse(LiveArchiveUrls.startsOnTheMinute(m3u, "xc", "?utc={utc}"))
        assertFalse(LiveArchiveUrls.startsOnTheMinute(m3u, "shift", null))
        assertFalse(LiveArchiveUrls.startsOnTheMinute(tv.own.owntv.core.model.SourceType.STALKER, null, null))
    }

    @Test
    fun `an archive that fails ends the rewind rather than counting against an error screen`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 600)
        h.await("the archive to load") { h.loads.isNotEmpty() }
        h.playback.hasError = true
        h.await("the rewind to end") { !h.timeshift.isRewound }
        assertNull(h.timeshift.watchingWallMs.value)
        h.stop()
    }

    /** Rewinds an hour, watches ten minutes, then the archive fails. Returns the moment it broke off at. */
    private fun Harness.breakOff(): Long {
        timeshift.beginAt(channel, 3_600)
        await("the archive to load") { loads.size == 1 && timeshift.watchingWallMs.value != null }
        playback.positionMs = 600_000
        now += 600_000
        val moment = loads[0].first + 600_000
        await("the clock to follow") { timeshift.watchingWallMs.value == moment }
        playback.hasError = true
        await("the rewind to end") { !timeshift.isRewound }
        playback.hasError = false
        playback.positionMs = 0
        return moment
    }

    @Test
    fun `an archive that broke off is opened again where it broke off, not at live`() {
        val h = Harness()
        try {
            val moment = h.breakOff()
            h.now += 60_000 // the error screen for a minute
            assertTrue(h.timeshift.resume(channel, played = false))
            h.await("the second load") { h.loads.size == 2 }
            assertEquals(moment, h.loads[1].first)
            assertEquals(0, h.liveEdgeRequests)
        } finally { h.stop() }
    }

    @Test
    fun `whoever sees the rewind end can open the archive again right then`() {
        val h = Harness()
        val answers = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        try {
            // Unconfined: told inside the very line that ends the rewind, not some time after it.
            h.scope.launch(Dispatchers.Unconfined) {
                h.timeshift.offsetSec.collect { offset ->
                    val over = offset == null && h.playback.hasError
                    if (over && answers.isEmpty()) answers += h.timeshift.resume(channel, played = false)
                }
            }
            h.timeshift.beginAt(channel, 3_600)
            h.await("the archive to load") { h.loads.size == 1 && h.timeshift.watchingWallMs.value != null }
            h.playback.positionMs = 600_000
            h.now += 600_000
            val moment = h.loads[0].first + 600_000
            h.await("the clock to follow") { h.timeshift.watchingWallMs.value == moment }
            h.playback.hasError = true
            h.await("the answer") { answers.isNotEmpty() }
            assertTrue(answers.first())
            h.await("the second load") { h.loads.size == 2 }
            assertEquals(moment, h.loads[1].first)
        } finally { h.stop() }
    }

    @Test
    fun `a step on the error screen counts from the broken moment`() {
        val h = Harness()
        try {
            val moment = h.breakOff()
            h.timeshift.scrub(channel, 60)
            h.await("the second load") { h.loads.size == 2 }
            assertEquals(moment - 60_000, h.loads[1].first)
        } finally { h.stop() }
    }

    @Test
    fun `an archive that never comes back gives way to live after three tries`() {
        val h = Harness()
        try {
            h.breakOff()
            h.playback.hasError = true
            repeat(3) { n ->
                assertTrue(h.timeshift.resume(channel, played = false))
                h.await("try ${n + 1}") { h.loads.size == n + 2 && !h.timeshift.isRewound }
            }
            assertFalse(h.timeshift.resume(channel, played = false))
        } finally { h.stop() }
    }

    @Test
    fun `another channel does not take the broken moment`() {
        val h = Harness()
        try {
            h.breakOff()
            assertFalse(h.timeshift.resume(channel.copy(id = 9), played = false))
        } finally { h.stop() }
    }

    @Test
    fun `a stream that goes away stops the counters but keeps the offset for a reload`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 600)
        h.await("the archive to load") { h.loads.isNotEmpty() }
        h.playback.hasActiveStream = false
        runBlocking { delay(60) }
        assertTrue(h.timeshift.isRewound)
        h.stop()
    }

    /**
     * An archive that never opened must not leave the rewind standing. The offset used to survive a
     * failed load, so the HUD reported "10 minutes behind live" over a picture that had never left the
     * live edge, [LiveTimeshift.isRewound] stayed true (hiding the live engine toggle), and entering
     * from the browse list named a channel that was never tuned. Failure now hands back to live.
     */
    @Test
    fun `a failed load ends the rewind and returns to live`() {
        val h = Harness(loadSucceeds = false)
        h.timeshift.beginAt(channel, 600)
        h.await("the attempted load") { h.loads.isNotEmpty() }
        h.playback.positionMs = 300_000
        h.await("the return to live") { h.liveEdgeRequests == 1 }
        runBlocking { delay(60) }
        assertNull(h.timeshift.watchingWallMs.value)
        assertNull(h.timeshift.offsetSec.value)
        assertFalse(h.timeshift.isRewound)
        assertEquals(1, h.liveEdgeRequests) // once — not once per tick
        h.stop()
    }

    @Test
    fun `a guide catch-up programme runs the watching clock without a rewind offset`() {
        val h = Harness()
        val airedAt = 1_700_000_000_000L
        h.timeshift.followArchiveFrom(airedAt)
        h.await("the clock") { h.timeshift.watchingWallMs.value == airedAt }
        assertNull(h.timeshift.offsetSec.value) // a fixed programme is not the live rewind
        h.playback.positionMs = 60_000
        h.await("the clock to advance") { h.timeshift.watchingWallMs.value == airedAt + 60_000 }
        assertNull(h.timeshift.offsetSec.value)
        h.stop()
    }

    @Test
    fun `an archive that stopped goes on from the moment on screen, not from its start`() {
        val h = Harness()
        try {
            h.timeshift.beginAt(channel, 7_200)
            h.awaitOpened(1)
            val start = h.loads[0].first
            h.playback.positionMs = 1_800_000 // half an hour in
            h.now += 1_800_000

            assertTrue(h.timeshift.resume(channel, played = true))
            h.await("the second load") { h.loads.size == 2 }
            assertEquals(start + 1_800_000, h.loads[1].first)
        } finally { h.stop() }
    }

    @Test
    fun `a second stop at one moment steps over the hole, a dead network does not`() {
        val h = Harness()
        try {
            h.timeshift.beginAt(channel, 7_200)
            h.awaitOpened(1)
            val start = h.loads[0].first
            h.timeshift.resume(channel, played = true)
            h.awaitOpened(2)
            h.timeshift.resume(channel, played = false) // nothing came: the same moment again
            h.awaitOpened(3)
            assertEquals(start, h.loads[2].first)
            h.timeshift.resume(channel, played = true) // it played and stopped there again
            h.await("the fourth load") { h.loads.size == 4 }
            assertEquals(start + 60_000, h.loads[3].first)
        } finally { h.stop() }
    }

    @Test
    fun `a stop while the archive is on its way moves nothing`() {
        val h = Harness(coalesceMs = 60)
        try {
            h.timeshift.beginAt(channel, 7_200)
            h.awaitOpened(1)
            val start = h.loads[0].first
            h.playback.positionMs = 1_800_000
            h.now += 1_800_000
            assertTrue(h.timeshift.resume(channel, played = true))
            assertTrue(h.timeshift.resume(channel, played = true)) // the old stream breaks off meanwhile: no hole
            h.await("the second load") { h.loads.size == 2 }
            assertEquals(start + 1_800_000, h.loads[1].first)
        } finally { h.stop() }
    }

    @Test
    fun `a stop does not undo the step the viewer has just made`() {
        val h = Harness(coalesceMs = 60)
        try {
            h.timeshift.beginAt(channel, 7_200)
            h.awaitOpened(1)
            h.timeshift.scrub(channel, 600)
            assertTrue(h.timeshift.resume(channel, played = true))
            h.await("the second load") { h.loads.size == 2 }
            assertEquals(h.loads[0].first - 600_000, h.loads[1].first)
        } finally { h.stop() }
    }

    /** Ten seconds forward inside the same minute opened that minute's start again: forward went back. */
    @Test
    fun `a step forward in an archive that starts on the minute never goes back`() {
        val h = Harness(effectiveStart = { it - Math.floorMod(it, 60_000L) })
        h.now = 1_000_000_010_000L // hh:mm:50
        try {
            h.timeshift.beginAt(channel, 600)
            h.await("the archive") { h.timeshift.offsetSec.value == 650 }
            val start = h.loads.single().first - 50_000L
            h.playback.positionMs = 5_000
            h.timeshift.scrub(channel, -10)
            h.await("the next load") { h.loads.size == 2 }
            assertEquals(start + 60_000L, h.loads.last().first)
        } finally { h.stop() }
    }

    @Test
    fun `nothing is resumed without a rewind on screen`() {
        val h = Harness()
        try {
            assertFalse(h.timeshift.resume(channel, played = true))
            assertEquals(0, h.loads.size)
        } finally { h.stop() }
    }

    @Test
    fun `clearing drops the offset, the clock and any pending load`() {
        val h = Harness()
        h.timeshift.beginAt(channel, 600)
        h.timeshift.clear()
        runBlocking { delay(60) }
        assertNull(h.timeshift.offsetSec.value)
        assertNull(h.timeshift.watchingWallMs.value)
        assertEquals(emptyList<Pair<Long, Int>>(), h.loads) // the coalesced load never fired
        h.stop()
    }
}
