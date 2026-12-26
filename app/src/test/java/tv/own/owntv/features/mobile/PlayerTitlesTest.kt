package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.mobile.player.opened

class PlayerTitlesTest {
    private val start = 1_800_000L
    private val guide = EpgNowNext(XtEpgEntry("News", null, 0L, start), XtEpgEntry("Film", null, start, 2 * start))

    @Test
    fun `an archive that starts a minute early is named after the programme opened`() {
        assertEquals("Film", guide.opened(start - 60_000L)?.title)
    }

    @Test
    fun `inside a programme its own name stays`() {
        assertEquals("News", guide.opened(start - 120_000L)?.title)
        assertEquals("News", guide.opened(0L)?.title)
        assertEquals("News", guide.opened(null)?.title)
    }
}
