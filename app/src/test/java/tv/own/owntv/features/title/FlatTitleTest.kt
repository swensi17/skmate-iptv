package tv.own.owntv.features.title

import android.app.Application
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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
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

/** The picture of a title: under one even veil, or a small one in the corner in the light look. */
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

    private fun evenVeil(palette: StagePalette) {
        open(palette) { TitleBackdrop("still", palette.page, Shade.Wide, Modifier.size(1260.mpx, 700.mpx)) }
        val seen = veilOver(palette.page, palette.body, 0.72f).compositeOver(Picture)
        screen.drawn().run {
            for (x in listOf(2, 600, 1257)) for (y in listOf(2, 350, 697)) isAt(x, y, seen, "one veil")
            isAt(1262, 350, palette.page, "beside it")
            isAt(600, 702, palette.page, "under it")
        }
    }

    @Test
    fun `the veil is even in the dark theme`() = evenVeil(StagePalette.Dark)

    @Test
    fun `the veil is even in the light theme`() = evenVeil(StagePalette.Light)

    @Test
    fun `the page of a film paints no picture of its own as it opens`() {
        open(StagePalette.Dark) {
            TitleBackdrop("still", StagePalette.Dark.page, Shade.Wide, Modifier.size(1260.mpx, 700.mpx))
        }
        assertEquals("the still alone", 1, screen.picturesDrawn().size)
    }

    @Test
    fun `the light look has a small clear picture in the corner`() {
        open(StagePalette.Dark) { TitlePicture(TitleUi("Film", "poster", "still"), false, SmallPicture(WIDE.mpx)) }
        assertEquals(listOf<Any>("still"), asked)
        screen.drawn().run {
            for (x in listOf(1000, 1300, 1625)) isAt(x, 276, Picture, "the picture")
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
    }
}
