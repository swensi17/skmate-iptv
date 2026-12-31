package tv.own.owntv.features.shell.components

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.ProgrammeArtLookup
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.EpgActivityTracker
import tv.own.owntv.features.live.CountedChannels
import tv.own.owntv.ui.stage.Stage
import tv.own.owntv.ui.theme.NumberingPrefs

/** The channels over the picture, deep in a long list: a step costs the rows it changes, however long the list is. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelStepTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private val channels = CountedChannels()
    private val chosen = mutableListOf<Long>()
    private val asked = mutableSetOf<Long>()

    @Before
    fun open() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val shape = arrayOf(MetadataProvider::class.java)
        val nobody = Proxy.newProxyInstance(javaClass.classLoader, shape) { _, _, _ -> null }
        startKoin {
            modules(
                module {
                    single { LocaleStore.from(context) }
                    single { SettingsRepository(context, get()) }
                    single { EpgActivityTracker() }
                    single { ProgrammeArtLookup(nobody as MetadataProvider, get()) }
                },
            )
        }
        if (!NumberingPrefs.perCategory) NumberingPrefs.toggle()
        screen.mainClock.autoAdvance = false
        screen.setContent {
            mode = androidx.compose.ui.platform.LocalInputModeManager.current
            Stage {
                CompositionLocalProvider(LocalOnAirAsk provides { asked += it.map(ChannelEntity::id) }) {
                    TvBoxChannelPanel(
                        channels = channels, currentId = PLAYING, title = "All", nowProgrammes = emptyMap(),
                        scheduleFor = { null }, playingGuide = null, onSelect = { chosen += it.id }, onDismiss = {},
                    )
                }
            }
        }
        look("drawn")
        repeat(6) { screen.mainClock.advanceTimeByFrame(); screen.waitForIdle(); look("frame $it") }
        pass()
        look("rest")
        val row = screen.onAllNodes(hasClickAction() and hasText(channels[PLAYING.toInt() - 1].name))
        said.append("rows=${row.fetchSemanticsNodes().map { it.config.toString().take(300) }}")
        row[0].requestFocus()
        look("asked")
        repeat(30) { screen.mainClock.advanceTimeByFrame(); screen.waitForIdle(); look("after $it") }
    }

    @After
    fun close() {
        if (NumberingPrefs.perCategory) NumberingPrefs.toggle()
        stopKoin()
    }

    private fun pass() {
        screen.mainClock.advanceTimeBy(REST)
        screen.waitForIdle()
    }

    private val said = StringBuilder()
    private var mode: androidx.compose.ui.input.InputModeManager? = null
    private operator fun StringBuilder.plusAssign(t: String) { append(t) }

    private fun look(at: String) {
        val on = screen.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
            .map { n -> n.config.toString().take(160) }
        val view = screen.activity.currentFocus
        said.append("\n[$at] focus=$on view=$view mode=${mode?.inputMode} touch=${screen.activity.window.decorView.isInTouchMode} win=${screen.activity.hasWindowFocus()} walks=${channels.walks} chosen=$chosen\n")
    }

    private fun press(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { said += "$code/$action=${screen.activity.dispatchKeyEvent(KeyEvent(action, code))} " }
            screen.waitForIdle()
        }
        pass()
    }

    private fun steps(code: Int, count: Int): Long {
        channels.walks = 0
        look("start")
        repeat(count) { press(code); look("step") }
        assertEquals("the list gone through", 0, channels.walks)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        look("ok")
        assertTrue("OK is not heard $said", chosen.isNotEmpty())
        return chosen.last()
    }

    @Test
    fun `a step down or up never goes through the whole list`() {
        assertEquals(PLAYING + 5, steps(KeyEvent.KEYCODE_DPAD_DOWN, 5))
        assertEquals(PLAYING - 2, steps(KeyEvent.KEYCODE_DPAD_UP, 7))
    }

    @Test
    fun `only the rows near the screen are asked what is on`() {
        val near = (PLAYING - 30)..(PLAYING + 30)
        assertTrue("$asked", asked.containsAll(near.toList()))
        assertTrue("${asked.size} rows", asked.size <= MOST_ROWS)
    }

    private companion object {
        const val MOST_ROWS = 600
        const val PLAYING = 12_000L
        const val REST = 400L
    }
}
