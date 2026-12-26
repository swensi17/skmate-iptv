package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry

class LeftArchiveTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun programme(title: String, startMs: Long) = XtEpgEntry(title, "", startMs, startMs + hour)

    @Test
    fun theArchiveOpensAgainAtTheMomentItWasLeftHoweverLongAgo() {
        val channel = ChannelEntity(id = 7, sourceId = 1, name = "ch", streamUrl = "http://archive.invalid/7.ts")
        val left = LeftArchive(channel, wallMs = now - 5 * hour)
        assertEquals(5 * 3600, left.backSec(now))
        assertEquals(6 * 3600, left.backSec(now + hour))
    }

    @Test
    fun aPlayingArchiveSaysItsMomentItself() {
        val watching = now - 2 * hour - 20_000L // the live picture trails the clock, so the offset is short of it
        assertEquals(watching, recordedMoment(offsetSec = 7200, watchingMs = watching, nowMs = now))
    }

    @Test
    fun aJumpStillLoadingIsTheMomentAimedAtNotTheOneBefore() {
        assertEquals(now - 7_200_000L, recordedMoment(offsetSec = 7200, watchingMs = now - 60_000L, nowMs = now))
        assertEquals(now - 7_200_000L, recordedMoment(offsetSec = 7200, watchingMs = null, nowMs = now))
    }

    private fun left(id: Long, wallMs: Long) = LeftArchive(
        ChannelEntity(id = id, sourceId = 1, name = "ch", streamUrl = "http://archive.invalid/$id.ts"),
        wallMs,
    )

    @Test
    fun switchingToOtherChannelsKeepsThePlaceOfEveryArchiveLeft() {
        var time = now
        val places = ArchivePlaces { time }
        places.leave(left(7, now - 5 * hour))
        time += hour
        places.leave(left(8, now - 2 * hour))
        assertEquals(now - 5 * hour, places.of(7)?.wallMs)
        assertEquals(6 * 3600, places.of(7)?.backSec(time))
        assertEquals(now - 2 * hour, places.of(8)?.wallMs)
        assertNull("never left in an archive", places.of(9))
        places.leave(left(7, now - 4 * hour))
        assertEquals("the last place counts", now - 4 * hour, places.of(7)?.wallMs)
    }

    @Test
    fun aChannelPutLiveOrLeftLongAgoOrBarelyRewoundPlaysLive() {
        var time = now
        val places = ArchivePlaces { time }
        places.leave(left(7, now - 5 * hour))
        places.forget(7)
        assertNull(places.of(7))
        places.leave(left(8, now - 5 * hour))
        places.leave(left(8, now - 60_000L))
        assertNull("a minute back is no place to return to", places.of(8))
        places.leave(left(9, now - 5 * hour))
        time += ArchivePlaces.KEPT_MS + 1
        assertNull("left long ago", places.of(9))
    }

    @Test
    fun atLiveThereIsNoRecordedMoment() {
        assertNull(recordedMoment(offsetSec = null, watchingMs = null, nowMs = now))
    }

    @Test
    fun theArchiveNeverShowsTheLiveProgramme() {
        val live = EpgNowNext(programme("live", now - hour / 2), null)
        val aired = EpgNowNext(programme("aired", now - 5 * hour), null)
        assertEquals(live, archiveOrLiveGuide(null, null, live, now))
        assertEquals(aired, archiveOrLiveGuide(4 * 3600 + 60, aired, live, now))
        assertNull("no guide for that moment", archiveOrLiveGuide(4 * 3600, null, live, now))
        assertEquals("still inside what is on", live, archiveOrLiveGuide(60, null, live, now))
    }
}
