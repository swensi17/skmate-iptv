@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile

import android.app.Application
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.mobile.player.KeyPlace
import tv.own.owntv.features.mobile.player.PhoneNext
import tv.own.owntv.features.mobile.player.PhoneNextOffer
import tv.own.owntv.features.mobile.player.PlayerCover
import tv.own.owntv.features.mobile.player.ScreenTurn
import tv.own.owntv.features.mobile.player.canTurn
import tv.own.owntv.features.mobile.player.holdsTurn
import tv.own.owntv.features.mobile.player.orientationOf
import tv.own.owntv.player.NextOffer
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.ui.theme.MotionPrefs

/** The keys over a film on a phone lie on no other button, whatever the phone, its turn and its type. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w1300dp-h1300dp-mdpi")
class PhoneKeysTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private val asked = mutableListOf<String>()
    private val engine = Proxy.newProxyInstance(
        PlaybackEngine::class.java.classLoader, arrayOf(PlaybackEngine::class.java),
    ) { _, method, _ -> null.also { asked += method.name } } as PlaybackEngine
    private val offer = PhoneNextOffer(engine)

    @After
    fun movesAgain() {
        MotionPrefs.animationsOn = true
    }

    private class Case(val width: Dp, val height: Dp, val type: Float, val isUp: Boolean)

    @Test
    fun `the keys stand clear of the bars and of the buttons in the middle`() {
        MotionPrefs.animationsOn = false
        val pictures = listOf(360.dp to 202.dp, 412.dp to 232.dp, 360.dp to 640.dp, 640.dp to 360.dp, 915.dp to 412.dp, 1280.dp to 800.dp)
        val cases = pictures.flatMap { (w, h) ->
            listOf(1f, 2f).flatMap { type -> listOf(true, false).map { Case(w, h, type, it) } }
        }
        var case by mutableStateOf(cases.first())
        offer.look(msLeft = 12_000L, hasNext = true)
        screen.setContent {
            val place = KeyPlace(case.height, 50.dp, case.isUp)
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.type)) {
                Box(Modifier.requiredSize(case.width, case.height).testTag("picture")) {
                    PlayerCover(
                        case.isUp, WindowInsets(0, 0, 0, 0),
                        top = { Box(it.fillMaxWidth().height(56.dp).testTag("top")) },
                        middle = { Box(it.offset(y = -place.lift).size(284.dp, 48.dp).testTag("middle")) },
                        bottom = { Box(it.fillMaxWidth().height(50.dp).testTag("bottom")) },
                    )
                    PhoneNext(offer, place)
                }
            }
        }
        cases.forEach { now ->
            case = now
            screen.waitForIdle()
            val name = "${now.width} x ${now.height}, type ${now.type}, up ${now.isUp}"
            val picture = place("picture")
            val keys = screen.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
            assertEquals(name, 2, keys.size)
            keys.forEach { stands(name, it, picture, if (now.isUp) listOf("top", "middle", "bottom") else emptyList()) }
            assertFalse("$name: apart", keys[0].overlaps(keys[1]))
            if (now.isUp) assertFalse("$name: the middle is clear of the top", place("middle").overlaps(place("top")))
        }
    }

    private fun stands(name: String, key: Rect, picture: Rect, others: List<String>) {
        assertTrue("$name: whole in the picture", picture.contains(key.topLeft) && picture.contains(key.bottomRight))
        assertTrue("$name: large enough for a finger", key.height >= 36f && key.width >= 44f)
        others.forEach { assertFalse("$name: clear of $it", key.overlaps(place(it))) }
    }

    private fun place(tag: String): Rect = screen.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    fun `in a roomy picture a key does not run away when the bar comes`() {
        assertEquals(KeyPlace(360.dp, 50.dp, isUp = false).bottom, KeyPlace(360.dp, 50.dp, isUp = true).bottom)
    }

    @Test
    fun `the next episode starts at once, or is called off till another one is next`() {
        offer.look(NextOffer.msLeft(600_000L, 570_000L), hasNext = true)
        assertTrue(offer.stands)
        assertEquals(22, offer.seconds)
        screen.setContent { PhoneNext(offer, KeyPlace(360.dp, 50.dp, isUp = false)) }
        screen.onAllNodes(hasClickAction())[1].performClick()
        assertEquals(listOf("cancelAutoNext"), asked)
        offer.look(10_000L, hasNext = true)
        assertFalse(offer.stands)
        offer.renew()
        offer.look(10_000L, hasNext = true)
        screen.waitForIdle()
        screen.onAllNodes(hasClickAction())[0].performClick()
        assertEquals(listOf("cancelAutoNext", "next"), asked)
    }

    @Test
    fun `it is not offered too early, without an end or without another episode`() {
        offer.look(NextOffer.msLeft(600_000L, 500_000L), hasNext = true)
        assertFalse(offer.stands)
        offer.look(NextOffer.msLeft(0L, 500_000L), hasNext = true)
        assertFalse(offer.stands)
        offer.look(NextOffer.msLeft(600_000L, 580_000L), hasNext = false)
        assertFalse(offer.stands)
    }

    @Test
    fun `the player holds the screen as the viewer chose`() {
        val free = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val side = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        assertEquals(free, orientationOf(ScreenTurn.AUTO, turns = false, obeys = true))
        assertEquals(side, orientationOf(ScreenTurn.AUTO, turns = true, obeys = true))
        assertEquals(side, orientationOf(ScreenTurn.SIDEWAYS, turns = false, obeys = true))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationOf(ScreenTurn.UPRIGHT, turns = true, obeys = true))
        assertEquals("put away", free, orientationOf(ScreenTurn.SIDEWAYS, turns = false, obeys = false))
    }

    @Test
    fun `a tablet keeps its list as it stands, a phone turns`() {
        assertTrue(holdsTurn(360f, 640f, expanded = false))
        assertTrue(holdsTurn(915f, 412f, expanded = false))
        assertFalse(holdsTurn(800f, 1280f, expanded = false))
        assertTrue(holdsTurn(800f, 1280f, expanded = true))
        assertTrue(canTurn(800f, 1280f, sdk = 35))
        assertFalse(canTurn(800f, 1280f, sdk = 36))
        assertTrue(canTurn(412f, 915f, sdk = 36))
    }
}
