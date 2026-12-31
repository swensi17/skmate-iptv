package tv.own.owntv.features.live

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.shell.components.RAIL_SLIDE_MS
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs

/** How the categories open: on their way with the full look, in one frame with the light one, the row lit in both. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CategorySheetTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var landing by mutableStateOf(true)
    private var hasFocus by mutableStateOf(false)
    private var isLit = false

    @Before
    @After
    fun usual() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
        MotionPrefs.animationsOn = true
        MotionPrefs.onInput()
    }

    @Test
    fun `with the light look they are there at once and the menu slides`() {
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        assertEquals(EnterTransition.None, sheetComes())
        assertEquals(ExitTransition.None, sheetGoes())
        assertTrue(MotionPrefs.layerMs(RAIL_SLIDE_MS) > 0)
    }

    @Test
    fun `with the full look they slide with the menu`() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        assertNotEquals(EnterTransition.None, sheetComes())
        assertNotEquals(ExitTransition.None, sheetGoes())
        assertEquals(MotionPrefs.layerMs(RAIL_SLIDE_MS), MotionPrefs.dur(SHEET_SLIDE_MS))
        MotionPrefs.animationsOn = false
        assertEquals("unless the viewer wants none", EnterTransition.None, sheetComes())
    }

    @Test
    fun `the open category is lit from the first frame until the focus lights it`() {
        screen.mainClock.autoAdvance = false
        screen.setContent { isLit = isLitAhead(landing, hasFocus) }
        assertTrue("the first frame", isLit)
        frames(10)
        assertTrue("while the focus is on its way", isLit)
        change { hasFocus = true }
        frames(1)
        assertTrue("the row draws its own bar a frame later", isLit)
        frames(4)
        assertFalse(isLit)
        change { hasFocus = false }
        frames(4)
        assertFalse("the focus has gone to the menu", isLit)
        change { landing = false }
        frames(2)
        change { landing = true }
        frames(1)
        assertTrue("opened again", isLit)
    }

    @Test
    fun `a far category is in sight before the focus asks for it`() {
        assertTrue("far down", FAR in shown(FAR))
        assertEquals("a near one leaves the list at its top", 0, shown(NEAR).first)
    }

    private fun shown(index: Int): IntRange {
        val state = LazyListState()
        screen.mainClock.autoAdvance = true
        screen.runOnUiThread { screen.activity.setContentOf(state, index) }
        screen.waitForIdle()
        return state.layoutInfo.visibleItemsInfo.let { it.first().index..it.last().index }
    }

    private fun ComponentActivity.setContentOf(state: LazyListState, index: Int) =
        setContentView(
            ComposeView(this).apply {
                setContent {
                    DisposableEffect(Unit) {
                        state.standsWith("row $index", index)
                        onDispose { }
                    }
                    LazyColumn(Modifier.height(300.dp), state) {
                        items(ROWS, key = { "row $it" }) { Box(Modifier.fillMaxWidth().height(20.dp)) }
                    }
                }
            },
        )

    private fun change(what: () -> Unit) = screen.runOnUiThread {
        what()
        Snapshot.sendApplyNotifications()
    }

    private fun frames(count: Int) = repeat(count) { screen.mainClock.advanceTimeByFrame() }

    private companion object {
        const val ROWS = 60
        const val FAR = 40
        const val NEAR = 5
    }
}
