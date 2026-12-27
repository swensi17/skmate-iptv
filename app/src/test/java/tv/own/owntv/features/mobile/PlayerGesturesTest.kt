@file:Suppress("LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile

import android.view.OrientationEventListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.player.PlayerAction
import tv.own.owntv.features.mobile.player.PlayerDrag
import tv.own.owntv.features.mobile.player.PlayerGesture
import tv.own.owntv.features.mobile.player.PlayerGestures
import tv.own.owntv.features.mobile.player.PlayerTap

class PlayerGesturesTest {
    private val w = 1000f
    private val h = 500f

    private fun drag(x: Float, y: Float, dx: Float, dy: Float, canZap: Boolean = true, full: Boolean = true, onAir: Boolean = false) =
        PlayerGestures.dragFor(x, y, dx, dy, w, h, full, canZap, onAir)

    @Test fun `edges set brightness and volume, the middle switches channels`() {
        assertEquals(PlayerDrag.BRIGHTNESS, drag(100f, 250f, 2f, -20f))
        assertEquals(PlayerDrag.VOLUME, drag(900f, 250f, 2f, 20f))
        assertEquals(PlayerDrag.CHANNEL, drag(500f, 250f, 2f, -20f))
        assertNull("a film has no next channel", drag(500f, 250f, 2f, -20f, canZap = false))
        assertEquals("but it is put away", PlayerDrag.MINIMISE, drag(500f, 250f, 2f, 20f, canZap = false))
    }

    @Test fun `a phone held sideways either way keeps the picture turned by itself`() {
        listOf(90, 270, 75, 285).forEach { assertTrue("$it", PlayerGestures.heldSideways(it)) }
        val upright = listOf(0, 180, 359, 45, OrientationEventListener.ORIENTATION_UNKNOWN)
        upright.forEach { assertFalse("$it", PlayerGestures.heldSideways(it)) }
    }

    @Test fun `sideways winds from anywhere`() {
        assertEquals(PlayerDrag.SEEK, drag(100f, 250f, 30f, 5f))
        assertEquals(PlayerDrag.SEEK, drag(900f, 250f, -30f, 5f))
    }

    @Test fun `sideways switches a channel on air and winds the archive`() {
        assertEquals(PlayerDrag.SIDEWAYS, drag(500f, 250f, 30f, 5f, onAir = true))
        assertEquals(PlayerDrag.SIDEWAYS, drag(500f, 250f, 30f, 5f, full = false, onAir = true))
        assertEquals("the archive", PlayerDrag.SEEK, drag(500f, 250f, 30f, 5f))
        assertNull("the system's Back", drag(10f, 250f, 30f, 5f, onAir = true))
        assertNull(drag(990f, 250f, -30f, 5f))
        assertEquals("a film winds everywhere", PlayerDrag.SEEK, drag(500f, 250f, 30f, 0f, canZap = false, full = false))
        assertEquals(PlayerGesture.SWIPE_RIGHT, PlayerGestures.swiped(200f, w))
        assertEquals(PlayerGesture.SWIPE_LEFT, PlayerGestures.swiped(-200f, w))
        assertEquals(null, PlayerGestures.swiped(100f, w))
    }

    @Test fun `the top and bottom edges are left to the system`() {
        assertNull(drag(100f, 5f, 0f, 30f))
        assertNull(drag(900f, 495f, 0f, -30f))
    }

    @Test fun `a swipe down puts the small player away and a swipe up opens it wide`() {
        assertEquals(PlayerDrag.MINIMISE, drag(100f, 5f, 0f, 30f, full = false))
        assertEquals(PlayerDrag.EXPAND, drag(900f, 250f, 0f, -30f, full = false))
        assertEquals(true, PlayerGestures.minimises(200f, h))
        assertEquals(false, PlayerGestures.minimises(60f, h))
        assertEquals(true, PlayerGestures.expands(-200f, h))
        assertEquals(false, PlayerGestures.expands(200f, h))
    }

    @Test fun `a level follows the finger and stays in range`() {
        assertEquals(0.5f, PlayerGestures.level(0.5f, 0f, h), 0.001f)
        assertEquals(0.73f, PlayerGestures.level(0.5f, -100f, h), 0.001f)
        assertEquals(1f, PlayerGestures.level(0.5f, -500f, h), 0.001f)
        assertEquals(0f, PlayerGestures.level(0.5f, 500f, h), 0.001f)
        assertEquals("nothing measured yet", 0.5f, PlayerGestures.level(0.5f, 50f, 0f), 0.001f)
    }

    @Test fun `a wind is finer in a short film and stops at its ends`() {
        assertEquals(90_000L, PlayerGestures.seekMs(500f, w, 7_200_000L))
        assertEquals(49_500L, PlayerGestures.seekMs(500f, w, 300_000L))
        assertEquals(-90_000L, PlayerGestures.seekMs(-500f, w, 0L))
        assertEquals(0L, PlayerGestures.seekTarget(10_000L, -90_000L, 300_000L))
        assertEquals(300_000L, PlayerGestures.seekTarget(290_000L, 90_000L, 300_000L))
    }

    @Test fun `up is the next channel and a short move is none`() {
        assertEquals(1, PlayerGestures.channelStep(-120f, h))
        assertEquals(-1, PlayerGestures.channelStep(120f, h))
        assertEquals(0, PlayerGestures.channelStep(40f, h))
    }

    @Test fun `a tap goes by thirds`() {
        assertEquals(PlayerTap.LEFT, PlayerGestures.third(200f, w))
        assertEquals(PlayerTap.CENTER, PlayerGestures.third(500f, w))
        assertEquals(PlayerTap.RIGHT, PlayerGestures.third(800f, w))
    }

    @Test fun `a pinch chooses between the whole picture and the whole screen`() {
        assertEquals(true, PlayerGestures.pinchFills(1.3f))
        assertEquals(false, PlayerGestures.pinchFills(0.7f))
        assertNull(PlayerGestures.pinchFills(1.03f))
    }

    @Test fun `volume lands on the device's own steps`() {
        assertEquals(0, PlayerGestures.volumeStep(0f, 15))
        assertEquals(8, PlayerGestures.volumeStep(0.5f, 15))
        assertEquals(15, PlayerGestures.volumeStep(1f, 15))
    }

    @Test fun `the viewer's own choice decides`() {
        fun told(x: Float, dx: Float, dy: Float, action: PlayerAction, onAir: Boolean = true) =
            PlayerGestures.dragFor(x, 250f, dx, dy, w, h, full = true, canZap = true, onAir = onAir) { action }
        assertEquals(PlayerDrag.VOLUME, told(100f, 0f, 20f, PlayerAction.VOLUME))
        assertEquals(PlayerDrag.CHANNEL, told(900f, 0f, 20f, PlayerAction.SWITCH))
        assertNull(told(500f, 0f, 20f, PlayerAction.NOTHING))
        assertEquals(PlayerDrag.SEEK, told(500f, 20f, 0f, PlayerAction.WIND))
        assertEquals(PlayerDrag.SIDEWAYS, told(500f, 20f, 0f, PlayerAction.GUIDE))
        assertNull(told(500f, 20f, 0f, PlayerAction.NOTHING))
        assertEquals("the archive always winds", PlayerDrag.SEEK, told(500f, 20f, 0f, PlayerAction.NOTHING, onAir = false))
    }

    @Test fun `what a touch usually does is among its choices`() {
        PlayerGesture.entries.forEach { assertTrue(it.name, it.usual in it.options) }
    }
}
