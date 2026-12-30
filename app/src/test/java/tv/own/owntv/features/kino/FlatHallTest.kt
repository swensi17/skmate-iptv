package tv.own.owntv.features.kino

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.core.kino.KinoTube
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.stage.drawn
import tv.own.owntv.ui.stage.isAt
import tv.own.owntv.ui.theme.contrast
import tv.own.owntv.ui.theme.mpx

/** The cards of the hall are flat: one poster for a genre, an even strip under a name, a plate for a channel. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlatHallTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val asked = mutableListOf<Any>()

    /** Every picture is one colour and is there at once. */
    @Before
    fun pictures() {
        val picture = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Picture.toArgb()) }.asImage()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(screen.activity).coroutineContext(Dispatchers.Main.immediate).components {
                add(
                    Interceptor { chain ->
                        asked += chain.request.data
                        SuccessResult(picture, chain.request, DataSource.MEMORY)
                    },
                )
            }.build(),
        )
    }

    @After
    fun noPictures() = SingletonImageLoader.reset()

    private fun open(content: @Composable () -> Unit) {
        screen.setContent { Stage { Box(Modifier.fillMaxSize().background(Page).padding(LEFT.mpx)) { content() } } }
        screen.waitForIdle()
    }

    @Test
    fun `a genre asks for one poster and shows it whole in the middle`() {
        open { Box(Modifier.size(336.mpx, 222.mpx)) { kinoFanArt(listOf("a", "b", "c"), 336.mpx, 4.mpx) } }
        assertEquals(listOf<Any>("a"), asked)
        screen.drawn().run {
            val middle = LEFT + 336 / 2
            isAt(middle, LEFT + 111, Picture, "the poster")
            for (side in listOf(-60, 60)) isAt(middle + side, LEFT + 111, Picture, "the poster to its side")
            for (side in listOf(-75, 75)) isAt(middle + side, LEFT + 111, KinoPlate, "the plate beside it")
            isAt(middle, LEFT + 5, KinoPlate, "the plate over it")
            isAt(middle, LEFT - 8, Page, "nothing out of the card")
        }
    }

    @Test
    fun `a name lies on an even strip`() {
        open { KinoCard(film("Name"), KinoLook.BIG, Modifier) {} }
        screen.drawn().run {
            val strip = KinoShade.compositeOver(Picture)
            isAt(LEFT + 590, LEFT + 332, strip, "the foot of the strip")
            isAt(LEFT + 590, LEFT + 310, strip, "the middle of the strip")
            isAt(LEFT + 590, LEFT + 200, Picture, "the picture over it")
        }
    }

    @Test
    fun `the words of a strip and of a plate read on any picture`() {
        val ground = KinoShade.compositeOver(Color.White)
        for (words in listOf(Color.White, Color.White.copy(alpha = 0.8f))) {
            assertTrue(contrast(words.compositeOver(ground), ground) >= 4.5f)
            assertTrue(contrast(words.compositeOver(KinoPlate), KinoPlate) >= 4.5f)
        }
    }

    @Test
    fun `all clips are words on a plate without a picture`() {
        val clips = listOf(film("Clip"))
        open { AllCard(KinoTube("t", "Channel", 57, clips), Modifier) {} }
        assertEquals(emptyList<Any>(), asked)
        screen.onNodeWithText("57").assertIsDisplayed()
        screen.drawn().run {
            for (x in listOf(4, 390)) for (y in listOf(4, 218)) isAt(LEFT + x, LEFT + y, KinoPlate, "the plate")
        }
    }

    @Test
    fun `a studio stands on the same plate and throws no shadow`() {
        val tile = KinoTile("s", "Studio", isStudio = true, pic = null)
        open { Box(Modifier.size(236.mpx, 130.mpx)) { kinoStudioArt(tile, 236.mpx, 4.mpx) {} } }
        screen.drawn().run {
            for (y in listOf(4, 65, 126)) isAt(LEFT + 118, LEFT + y, KinoPlate, "one colour")
            for (below in 131..150) isAt(LEFT + 118, LEFT + below, Page, "no shadow")
        }
    }

    private fun film(name: String) = KinoItem(
        key = "m1", isSeries = false, name = name, year = 0, genres = emptyList(), countries = emptyList(),
        minutes = null, mark = null, votes = 0, heat = 0, poster = "poster", stillPath = null, plot = "", from = "studios",
        studios = emptyList(), sets = emptyList(), links = emptyList(),
    )

    private companion object {
        val Picture = Color(0xFFE0A030)
        val Page = Color(0xFF232629)
        const val LEFT = 40
    }
}
