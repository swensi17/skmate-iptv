package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelsLabelTest {
    @Test fun `six channels are five and a subwoofer`() {
        assertEquals(
            listOf("MONO", "STEREO", "4.0", "5.1", "7.1"),
            listOf(1, 2, 4, 6, 8).map(LivePreviewEngine::channelsLabel),
        )
    }
}
