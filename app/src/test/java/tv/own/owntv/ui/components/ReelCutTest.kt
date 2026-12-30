package tv.own.owntv.ui.components

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants.PlayerError
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants.PlayerState
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.kino.TubeGate

/** A clip of ten minutes that stops: only at its real end does the next one come. */
class ReelCutTest {
    private val rutube = "https://rutube.ru/play/embed/1"
    private val tube =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(YouTubePlayer::class.java)) { _, _, _ -> null }
            as YouTubePlayer

    private fun way(spare: String? = null) =
        ReelWay("a", spare, 0f, TubeGate({ true }, { true }, scope = CoroutineScope(Dispatchers.Unconfined)))

    /** What [way] opens now, playing at second [at]. */
    private fun playing(way: ReelWay, at: Float): TrailerReel {
        val reel = TrailerReel(listOf(way.key), way.from)
        if (SiteTalk.isSite(way.key)) {
            reel.heard(SiteHeard(length = LONG, state = SiteHeard.State.PLAY))
            reel.jump(at - reel.second)
        } else {
            val ear = reel.Listener()
            ear.onStateChange(tube, PlayerState.PLAYING)
            ear.onVideoDuration(tube, LONG)
            ear.onCurrentSecond(tube, at)
        }
        return reel
    }

    private fun TrailerReel.breaks() =
        if (hasSpeed) Listener().onError(tube, PlayerError.HTML_5_PLAYER) else tells(SiteHeard.State.ERROR)

    private fun TrailerReel.ends() =
        if (hasSpeed) Listener().onStateChange(tube, PlayerState.ENDED) else tells(SiteHeard.State.END)

    private fun TrailerReel.tells(state: SiteHeard.State) = heard(SiteHeard(state = state))

    private fun opensAnewAt60(stop: TrailerReel.() -> Unit) {
        val way = way()
        val reel = playing(way, 60f)
        reel.stop()
        assertFalse("the next one does not come", reel.over)
        assertFalse("nor an error yet", way.isOver(reel))
        way.turn(reel)
        assertEquals("a", way.key)
        assertEquals(60f, way.from)
        assertEquals("a player of its own", 1, way.turns)

        val second = playing(way, 75f)
        second.stop()
        assertFalse(second.over)
        assertTrue("twice, and there is no copy", way.isOver(second))
        assertTrue("an error with buttons, not the next one", way.hasPlayed(second))
        way.retry(second)
        assertEquals(75f, way.from)
        assertEquals(2, way.turns)
    }

    @Test
    fun `an error at the 60th second of 600 opens the same clip once more from there`() = opensAnewAt60 { breaks() }

    @Test
    fun `an end told at the 60th second of 600 is not the end`() = opensAnewAt60 { ends() }

    @Test
    fun `cut short twice it goes on by the copy from the same place`() {
        val way = way(rutube)
        val first = playing(way, 60f).also { it.breaks() }
        way.turn(first)
        val second = playing(way, 61f).also { it.ends() }
        assertFalse(way.isOver(second))
        way.turn(second)
        assertEquals(rutube, way.key)
        assertEquals(61f, way.from)

        val copy = TrailerReel(listOf(rutube), way.from).also { it.late() }
        assertTrue(way.isOver(copy))
        assertTrue("the clip had been playing", way.hasPlayed(copy))
    }

    @Test
    fun `the copy cut short is opened once more too`() {
        val way = way(rutube)
        repeat(2) { way.turn(playing(way, 60f).also { it.breaks() }) }
        val copy = playing(way, 90f).also { it.ends() }
        assertFalse(copy.over)
        way.turn(copy)
        assertEquals(rutube, way.key)
        assertEquals(90f, way.from)
        assertTrue(way.isOver(playing(way, 95f).also { it.breaks() }))
    }

    @Test
    fun `at the real end the next one comes`() {
        for (at in listOf(599f, 580f)) assertTrue(playing(way(), at).also { it.ends() }.over)
        assertTrue("an error in the last seconds is the end", playing(way(), 598f).also { it.breaks() }.over)
        val site = TrailerReel(listOf(rutube))
        site.heard(SiteHeard(length = LONG, state = SiteHeard.State.PLAY))
        site.jump(598f)
        site.heard(SiteHeard(state = SiteHeard.State.END))
        assertTrue(site.over)
    }

    @Test
    fun `the last minutes of a long film are not its end`() {
        val reel = playing(way(), 60f)
        val ear = reel.Listener()
        ear.onVideoDuration(tube, 6_000f)
        ear.onCurrentSecond(tube, 5_800f)
        reel.ends()
        assertFalse(reel.over)
        assertEquals(5_800f, reel.reached)
    }

    @Test
    fun `a clip that never began is passed over`() {
        val way = way()
        val reel = TrailerReel(listOf("a")).also { it.breaks() }
        assertTrue(way.isOver(reel))
        assertFalse(way.hasPlayed(reel))
    }

    private companion object {
        const val LONG = 600f
    }
}
