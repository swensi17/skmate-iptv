package tv.own.owntv.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs

/** The menu holds the avatar on every screen, so it stands; only the chosen one of several moves, once. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnTVAvatarTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun full() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        MotionPrefs.animationsOn = true
        screen.mainClock.autoAdvance = false
    }

    @After
    fun back() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
        MotionPrefs.animationsOn = true
    }

    @Test
    fun `the avatar stands`() {
        show()
        assertFalse("nothing moves", moves(appeared()))
    }

    @Test
    fun `the chosen one moves once and stands as before`() {
        show()
        val still = appeared()
        show(isChosen = true)
        assertTrue("it moves", moves(picture()))
        screen.mainClock.advanceTimeBy(LONG_MS)
        val last = picture()
        assertArrayEquals("it ends as it stands", still, last)
        assertFalse("it stands", moves(last))
    }

    @Test
    fun `the chosen one stands on a weak box and with the animations off`() {
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        show(isChosen = true)
        assertFalse("a weak box", moves(appeared()))
        DevicePerf.pick(DevicePerf.Look.FULL)
        MotionPrefs.animationsOn = false
        assertFalse("animations off", moves(picture()))
    }

    @Test
    fun `under a picture of one's own nobody is drawn`() {
        val own = File(screen.activity.cacheDir, "own.png")
        Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            .also { red -> own.outputStream().use { red.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        show(imagePath = own.path)
        val empty = middle()
        repeat(LOOKS * LOOKS) {
            Thread.sleep(WAIT_MS)
            screen.mainClock.advanceTimeByFrame()
            assertTrue("only the circle or the picture", middle() in setOf(empty, Color.RED))
        }
    }

    @Test
    fun `a picture that has gone gives way to the person`() {
        show(imagePath = File(screen.activity.cacheDir, "gone.png").path)
        assertFalse("nothing moves", moves(appeared()))
    }

    private var shown by mutableStateOf<@Composable () -> Unit>({})
    private var isSet = false

    private fun show(isChosen: Boolean = false, imagePath: String = "") {
        shown = { OwnTVAvatar(0, Modifier.fillMaxSize(), imagePath, isChosen) }
        if (!isSet) screen.setContent { shown() }
        isSet = true
        screen.mainClock.advanceTimeByFrame()
    }

    /** The first look after the person is there. */
    private fun appeared(): IntArray {
        repeat(TRIES) {
            val now = picture()
            if (now.toSet().size > PLAIN_COLOURS) return now
            Thread.sleep(WAIT_MS)
            screen.mainClock.advanceTimeByFrame()
        }
        throw AssertionError("the person is not drawn")
    }

    private fun moves(from: IntArray) = (1..LOOKS).any {
        screen.mainClock.advanceTimeBy(STEP_MS)
        !picture().contentEquals(from)
    }

    private fun middle() = picture().let { it[it.size / 2 + screen.activity.window.decorView.width / 2] }

    private fun picture(): IntArray {
        screen.waitForIdle()
        return screen.runOnUiThread {
            val view = screen.activity.findViewById<View>(android.R.id.content)
            val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(shot))
            IntArray(view.width * view.height).also { shot.getPixels(it, 0, view.width, 0, 0, view.width, view.height) }
        }
    }

    private companion object {
        const val TRIES = 200
        const val WAIT_MS = 50L
        const val STEP_MS = 230L
        const val LOOKS = 6
        const val LONG_MS = 60_000L
        const val SIDE = 64

        /** The circle, the page behind it and the edge between them. */
        const val PLAIN_COLOURS = 300
    }
}
