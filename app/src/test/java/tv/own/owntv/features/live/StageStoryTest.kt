package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry

/** The text under the picture follows the programme highlighted in the guide, whichever channel plays. */
class StageStoryTest {

    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L

    private fun channel(id: Long, name: String) =
        ChannelEntity(id = id, sourceId = 1, name = name, streamUrl = "http://live.invalid/$id.ts")

    private fun programme(title: String, startMs: Long) = XtEpgEntry(title, "about $title", startMs, startMs + hour)

    private val playing = channel(1, "Alpha")
    private val browsed = channel(2, "Beta")
    private val onAir = EpgNowNext(programme("on air", now - hour / 2), programme("next", now + hour / 2))

    @Test
    fun anotherChannelsProgrammeIsToldWithItsChannelNamed() {
        val film = programme("film", now + 3 * hour)
        val story = stageStory(PickedProgramme(browsed, film), browsed.id, playing.id, onAir)
        assertEquals(EpgNowNext(film, null), story.guide)
        assertEquals("Beta", story.otherChannel)
    }

    @Test
    fun thePlayingChannelsOwnProgrammeNeedsNoName() {
        val film = programme("film", now - 3 * hour)
        val story = stageStory(PickedProgramme(playing, film), playing.id, playing.id, onAir)
        assertEquals(EpgNowNext(film, null), story.guide)
        assertNull(story.otherChannel)
    }

    @Test
    fun withNothingHighlightedItTellsWhatPlays() {
        val told = StageStory(onAir, null)
        val film = programme("film", now)
        assertEquals("no programme", told, stageStory(null, browsed.id, playing.id, onAir))
        assertEquals("the guide closed", told, stageStory(PickedProgramme(browsed, film), null, playing.id, onAir))
        assertEquals("the guide moved on", told, stageStory(PickedProgramme(browsed, film), 3, playing.id, onAir))
    }

    @Test
    fun onlyAProgrammeThatIsOnHasTimeLeft() {
        assertEquals(now, momentWithin(programme("on air", now - 1), recordedAt = null, now = now))
        assertNull("over", momentWithin(programme("aired", now - 2 * hour), recordedAt = null, now = now))
        assertNull("to come", momentWithin(programme("later", now + 1), recordedAt = null, now = now))
        val recordedAt = now - 5 * hour
        assertEquals(recordedAt, momentWithin(programme("watched", recordedAt - 1), recordedAt, now))
    }
}
