package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoWakeTest {
    @Test fun aTrackLeftOffIsSwitchedOnOnceTheOldOutputHasClosed() {
        assertEquals(VideoWake.Step.WAIT, VideoWake.step(track = -1, tracks = 1, vouts = 1, waitedMs = 60))
        assertEquals(VideoWake.Step.ENABLE, VideoWake.step(track = -1, tracks = 1, vouts = 0, waitedMs = 120))
    }

    @Test fun anOutputThatNeverClosesIsNotWaitedForForever() {
        assertEquals(VideoWake.Step.ENABLE, VideoWake.step(track = -1, tracks = 1, vouts = 1, waitedMs = VideoWake.PATIENCE_MS + 1))
    }

    @Test fun aTrackThatIsOnIsLeftAlone() {
        assertEquals(VideoWake.Step.WAIT, VideoWake.step(track = 256, tracks = 1, vouts = 1, waitedMs = 0))
        assertEquals(VideoWake.Step.DONE, VideoWake.step(track = 256, tracks = 1, vouts = 1, waitedMs = VideoWake.SETTLED_MS + 1))
    }

    @Test fun aRadioChannelEndsTheWatchByItself() {
        assertEquals(VideoWake.Step.WAIT, VideoWake.step(track = -1, tracks = 0, vouts = 0, waitedMs = 1_000))
        assertEquals(VideoWake.Step.DONE, VideoWake.step(track = -1, tracks = 0, vouts = 0, waitedMs = VideoWake.GIVE_UP_MS + 1))
    }
}
