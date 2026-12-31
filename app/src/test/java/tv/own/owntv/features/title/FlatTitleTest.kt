package tv.own.owntv.features.title

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.stage.drawn
import tv.own.owntv.ui.stage.isAt
import tv.own.owntv.ui.stage.picturesDrawn
import tv.own.owntv.ui.stage.plainPictures
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.veilOver

/** The picture of a title: going into the page at its edges, or a small one in the corner in the light look. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlatTitleTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val asked = mutableListOf<Any>()

    @Before
    fun pictures() = screen.plainPictures(Picture) { asked += it }

    @After
    fun noPictures() = SingletonImageLoader.reset()

    /** A page of 1728 by 972 of the design's pixels. */
    private fun open(palette: StagePalette, content: @Composable BoxScope.() -> Unit) {
        screen.setContent {
            CompositionLocalProvider(LocalStagePalette provides palette) {
                Stage {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.size(WIDE.mpx, 972.mpx).background(palette.page), content = content)
                    }
                }
            }
        }
        screen.waitForIdle()
    }

    private fun goesIntoThePage(palette: StagePalette, isRtl: Boolean = false) {
        val shades = SoftShades()
        open(palette) {
            CompositionLocalProvider(
                LocalSoftShades provides shades,
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) { TitleBackdrop("still", palette.page, Shade.Film, Modifier.size(1260.mpx, 700.mpx)) }
        }
        val dense = veilOver(palette.page, palette.body, 0.72f).alpha
        settle(shades, SoftShade(Shade.Film, palette.page, dense, isRtl))
        fun across(x: Int) = if (isRtl) 1259 - x else x
        screen.drawn().run {
            for (y in listOf(2, 350)) isAt(across(1), y, palette.page, "no line at its start")
            for (x in listOf(100, 600, 1200)) isAt(across(x), 699, palette.page, "no line at its foot")
            isAt(across(700), 200, palette.page.copy(alpha = dense).compositeOver(Picture), "under words")
            isAt(across(1240), 200, palette.page.copy(alpha = 0.1f).compositeOver(Picture), "clear at its end")
        }
    }

    /** What is painted off the main thread is on screen. */
    private fun settle(shades: SoftShades, asked: SoftShade) {
        screen.waitUntil(WAIT_MS) { shades.ready(asked) != null }
        repeat(FRAMES) {
            screen.mainClock.advanceTimeByFrame()
            screen.waitForIdle()
        }
        screen.waitUntil(WAIT_MS) { screen.drawn().getPixel(1100, 200) != asked.page.toArgb() }
    }

    @Test
    fun `it goes into the dark page`() = goesIntoThePage(StagePalette.Dark)

    @Test
    fun `it goes into the light page`() = goesIntoThePage(StagePalette.Light)

    @Test
    fun `it goes into the black page`() = goesIntoThePage(StagePalette.Oled)

    @Test
    fun `it is the other way round from right to left`() = goesIntoThePage(StagePalette.Dark, isRtl = true)

    @Test
    fun `the shade is painted once and never on the main thread`() {
        val painted = Collections.synchronizedList(mutableListOf<Boolean>())
        val shades = SoftShades { shade ->
            painted += Looper.myLooper() == Looper.getMainLooper()
            shade.paint()
        }
        open(StagePalette.Dark) {
            CompositionLocalProvider(LocalSoftShades provides shades) {
                repeat(FILMS) {
                    TitleBackdrop("still $it", StagePalette.Dark.page, Shade.Film, Modifier.size(1260.mpx, 700.mpx))
                }
            }
        }
        val dense = veilOver(StagePalette.Dark.page, StagePalette.Dark.body, 0.72f).alpha
        val asked = SoftShade(Shade.Film, StagePalette.Dark.page, dense, isRtl = false)
        settle(shades, asked)
        assertTrue("$painted", painted.isNotEmpty() && painted.none { it })
        val before = painted.size
        runBlocking(Dispatchers.Default) { shades.of(asked) }
        assertEquals("a ready one is taken", before, painted.size)
        assertEquals("stills and one shade", 2, screen.picturesDrawn().size)
    }

    @Test
    fun `without a page it goes into whatever is under it`() {
        val ground = Color(0xFF3060A0)
        var page = Color.Unspecified
        open(StagePalette.Dark) {
            page = titlePageColor
            Box(Modifier.size(1260.mpx, 496.mpx).background(ground)) {
                TitleBackdrop("still", null, Shade.Wide, Modifier.size(1260.mpx, 496.mpx))
            }
        }
        screen.drawn().run {
            isAt(1, 250, ground, "no line at its start")
            isAt(600, 495, ground, "no line at its foot")
            val dense = veilOver(page, StagePalette.Dark.body, 0.72f).alpha
            val even = ground.copy(alpha = dense).compositeOver(Picture)
            for (x in listOf(700, 1245)) isAt(x, 262, even, "even to its end")
        }
    }

    @Test
    fun `the light look has a small picture in the corner`() {
        open(StagePalette.Dark) { TitlePicture(TitleUi("Film", "poster", "still"), false, SmallPicture(WIDE.mpx)) }
        assertEquals(listOf<Any>("still"), asked)
        screen.waitUntil(WAIT_MS) { screen.drawn().getPixel(1400, 276) != StagePalette.Dark.page.toArgb() }
        screen.drawn().run {
            isAt(993, 276, StagePalette.Dark.page, "no line on the side of the words")
            for (x in listOf(1300, 1625)) isAt(x, 276, Picture, "the picture")
            for (x in listOf(980, 1640)) isAt(x, 276, StagePalette.Dark.page, "beside it")
            isAt(1300, 90, StagePalette.Dark.page, "over it")
            isAt(1300, 462, StagePalette.Dark.page, "under it")
        }
    }

    @Test
    fun `without a picture the poster is there, and nothing while one may come`() {
        open(StagePalette.Dark) { TitlePicture(TitleUi("Film", "poster"), false, SmallPicture(WIDE.mpx)) }
        assertEquals(listOf<Any>("poster"), asked)
        screen.drawn().run {
            for (y in listOf(100, 450)) isAt(1500, y, Picture, "the poster")
            isAt(1380, 276, StagePalette.Dark.page, "beside it")
        }
    }

    @Test
    fun `nothing is asked for while a picture may still come or when there is none`() {
        open(StagePalette.Dark) {
            TitlePicture(TitleUi("Film", "poster", waits = true), false, SmallPicture(WIDE.mpx))
            TitlePicture(TitleUi("Film"), false, SmallPicture(WIDE.mpx))
        }
        assertEquals(emptyList<Any>(), asked)
    }

    @Test
    fun `the words end before the small picture at any size of the interface`() {
        for (across in listOf(1100, 1440, 1728, 2160)) {
            val place = SmallPicture(across.mpx)
            assertTrue(place.words.value + place.wide.value + place.edge.value < across.mpx.value)
            assertTrue("$across", place.words.value > across.mpx.value / 2)
        }
        near(848.mpx, SmallPicture(WIDE.mpx).words - 96.mpx)
    }

    private fun near(asked: Dp, seen: Dp) = assertEquals(asked.value, seen.value, 0.01f)

    private companion object {
        val Picture = Color(0xFFE0A030)
        const val WIDE = 1728
        const val WAIT_MS = 10_000L
        const val FRAMES = 3
        const val FILMS = 3
    }
}
