package tv.own.owntv.features.shell.components

import android.app.ActivityManager
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.stage.drawn
import tv.own.owntv.ui.stage.isAt
import tv.own.owntv.ui.stage.plainPictures
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.veilOver

/** The picture behind the heads of Films and Series: going into the page at its edges, and none in the light look. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlatBackdropTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val asked = mutableListOf<Any>()

    @Before
    fun pictures() = screen.plainPictures(Picture) { asked += it }

    @After
    fun noPictures() {
        SingletonImageLoader.reset()
        DevicePerf.pick(DevicePerf.Look.AUTO)
        memory(gigabytes = 8)
    }

    private fun memory(gigabytes: Long) {
        val manager = screen.activity.getSystemService(ActivityManager::class.java)
        shadowOf(manager).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = gigabytes shl 30 })
        DevicePerf.init(screen.activity)
    }

    private fun open(palette: StagePalette) {
        screen.setContent {
            CompositionLocalProvider(LocalStagePalette provides palette) {
                Stage {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.size(1728.mpx, 972.mpx).background(palette.page)) {
                            VodCinematicBackdrop("still", series = false, Modifier.align(Alignment.TopEnd))
                        }
                    }
                }
            }
        }
        screen.waitForIdle()
    }

    private fun evenIn(palette: StagePalette) {
        DevicePerf.pick(DevicePerf.Look.FULL)
        open(palette)
        val seen = palette.page.copy(alpha = veilOver(palette.page, palette.body, 0.6f).alpha).compositeOver(Picture)
        screen.drawn().run {
            // 1260 by 648 at the top end corner.
            for (x in listOf(1000, 1725)) for (y in listOf(3, 320)) isAt(x, y, seen, "even under words")
            isAt(469, 320, palette.page, "no line at its start")
            isAt(1000, 647, palette.page, "no line at its foot")
            isAt(464, 320, palette.page, "beside it")
            isAt(1000, 652, palette.page, "under it")
        }
    }

    @Test
    fun `it goes into the dark page`() = evenIn(StagePalette.Dark)

    @Test
    fun `it goes into the light page`() = evenIn(StagePalette.Light)

    @Test
    fun `a weak TV is not asked to load it`() {
        memory(gigabytes = 1)
        open(StagePalette.Dark)
        assertEquals(emptyList<Any>(), asked)
        screen.drawn().isAt(1000, 320, StagePalette.Dark.page, "the page alone")
    }

    private companion object {
        val Picture = Color(0xFFE0A030)
    }
}
