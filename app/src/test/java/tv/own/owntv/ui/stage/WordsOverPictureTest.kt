package tv.own.owntv.ui.stage

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.epg.GuideNowLine
import tv.own.owntv.ui.theme.TEXT_CONTRAST
import tv.own.owntv.ui.theme.contrast
import tv.own.owntv.ui.theme.liveAccent
import tv.own.owntv.ui.theme.mpx

/** Words over a video or a picture stand on an even plate or strip, and nothing else of the picture is darkened. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WordsOverPictureTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `white words read on both over a white picture`() {
        for (plate in listOf(VideoPlate, PictureStrip)) {
            val ground = plate.compositeOver(Color.White)
            assertTrue("$plate", contrast(Color.White, ground) >= TEXT_CONTRAST)
        }
    }

    @Test
    fun `the plate is as large as its words and the strip goes from edge to edge`() {
        screen.setContent {
            Stage {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    Box(Modifier.size(640.mpx, 360.mpx)) {
                        Box(Modifier.align(Alignment.BottomStart).pictureStrip()) {
                            Box(Modifier.size(100.mpx, 40.mpx))
                        }
                    }
                    Box(Modifier.offset(700.mpx, 100.mpx).wordPlate()) { Box(Modifier.size(100.mpx, 40.mpx)) }
                }
            }
        }
        val strip = PictureStrip.compositeOver(Color.White)
        val plate = VideoPlate.compositeOver(Color.White)
        screen.drawn().run {
            // 40 of words and 12 on either side of them.
            for (x in listOf(2, 320, 637)) for (y in listOf(299, 357)) isAt(x, y, strip, "the strip")
            for (y in listOf(2, 180, 293)) isAt(320, y, Color.White, "the picture over it")
            isAt(706, 128, plate, "the plate")
            isAt(822, 128, plate, "the plate to its end")
            for (x in listOf(696, 832)) isAt(x, 128, Color.White, "beside the plate")
        }
    }

    @Test
    fun `the line of now does not glow`() {
        var line = Color.Unspecified
        screen.setContent {
            Stage {
                line = liveAccent
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    GuideNowLine({ 101.5f }, Modifier.size(300.mpx))
                }
            }
        }
        screen.drawn().run {
            isAt(101, 150, line, "the line")
            for (x in listOf(94, 97, 107, 112)) isAt(x, 150, Color.White, "beside the line")
        }
    }
}
