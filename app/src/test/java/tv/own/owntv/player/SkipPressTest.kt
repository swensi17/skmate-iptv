package tv.own.owntv.player

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.kino.SkipMarks
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.core.recording.RecordingActivityTracker
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.uispec.UiSpecStore

/** The remote's keys, pressed on the real film player while the buttons over an intro stand. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkipPressTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private val film = PressedFilm()
    private val skips = FilmSkips(film) {}

    @Before
    fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        startKoin {
            androidContext(screen.activity)
            modules(
                module {
                    single { LocaleStore.from(androidContext()) }
                    single { SettingsRepository(androidContext(), get()) }
                    single { UiSpecStore(androidContext()) }
                    single { RecordingActivityTracker() }
                    single { SleepTimer(flowOf(false)) }
                },
            )
        }
        skips.mode = SkipMode.ASK
        screen.mainClock.autoAdvance = false
        screen.setContent {
            CompositionLocalProvider(LocalFilmSkips provides skips) {
                LaunchedEffect(Unit) { skips.follow() }
                PlayerHud(film, onBack = {})
            }
        }
        rest()
    }

    @After
    fun close() = stopKoin()

    private fun rest(ms: Long = 600) {
        screen.mainClock.advanceTimeBy(ms)
        screen.waitForIdle()
    }

    /** The intro has begun; [isUp]: with the controls on screen, as they are when a film has just opened. */
    private fun intro(isUp: Boolean) {
        if (!isUp) rest(HIDDEN)
        skips.begin(SkipMarks.of("""{"d":1000,"s":[[10,30,"intro"]]}"""))
        film.position.value = 12_000
        rest()
        assertEquals(isUp, skips.keys.isUp)
        assertEquals(SkipKey.SKIP, skips.keys.lit)
        screen.onNodeWithText("Skip the intro").assertExists()
        screen.onNodeWithText("Watch").assertExists()
    }

    private fun press(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, code)) }
            rest(FRAME)
        }
        rest()
    }

    private fun assertSkipped() {
        assertEquals(30_000L, film.position.value)
        assertEquals("the film is not stopped", 0, film.stops)
    }

    @Test
    fun `ok over a clear picture skips the intro and does not stop the film`() {
        intro(isUp = false)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertSkipped()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("then it is the pause again", 1, film.stops)
    }

    @Test
    fun `ok with the controls up skips the intro and does not stop the film`() {
        intro(isUp = true)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertSkipped()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("the cursor is on the pause again", 1, film.stops)
    }

    @Test
    fun `right and ok watch the intro, then ok stops the film`() {
        intro(isUp = false)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(SkipKey.KEEP, skips.keys.lit)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(12_000L, film.position.value)
        assertEquals(0, film.stops)
        screen.onNodeWithText("Watch").assertDoesNotExist()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, film.stops)
    }

    @Test
    fun `left comes back to skipping`() {
        intro(isUp = true)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertSkipped()
    }

    @Test
    fun `back puts the buttons away and the film plays on`() {
        intro(isUp = false)
        press(KeyEvent.KEYCODE_BACK)
        screen.onNodeWithText("Watch").assertDoesNotExist()
        assertEquals(12_000L, film.position.value)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, film.stops)
    }

    @Test
    fun `down goes to the controls and up comes back`() {
        intro(isUp = true)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("the pause key", 1, film.stops)
        // The timeline is between them.
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_UP) }
        assertTrue(skips.keys.lit != null)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(30_000L, film.position.value)
        assertEquals(1, film.stops)
    }

    private companion object {
        const val HIDDEN = 7_000L
        const val FRAME = 50L
    }
}

/** A film that plays and counts how many times it was stopped or started. */
private class PressedFilm : PlaybackEngine {
    var stops = 0
    override val isPlaying = MutableStateFlow(true)
    override val buffering = MutableStateFlow(false)
    override val error = MutableStateFlow<PlaybackFailure?>(null)
    override val videoRes = MutableStateFlow<String?>(null)
    override val volume = MutableStateFlow(100)
    override val zoomMode = MutableStateFlow(ZoomMode.FIT)
    override val audioCount = MutableStateFlow(0)
    override val subCount = MutableStateFlow(0)
    override val currentMeta = MutableStateFlow(MediaMeta(title = "Film"))
    override val isLiveContent = false
    override val position = MutableStateFlow(1_000L)
    override val duration = MutableStateFlow(1_000_000L)

    override fun togglePlayPause() {
        stops++
        isPlaying.value = !isPlaying.value
    }

    override fun seekBy(deltaMs: Long) {
        position.value += deltaMs
    }

    override fun setZoomMode(mode: ZoomMode) = Unit
    override fun adjustVolume(delta: Int) = Unit
    override fun toggleMute() = Unit
    override fun retry() = Unit
    override fun selectAudio(id: Int) = Unit
    override fun selectSubtitle(id: Int) = Unit
    override fun disableSubtitles() = Unit
    override fun audioTracks(): List<TrackOption> = emptyList()
    override fun textTracks(): List<TrackOption> = emptyList()
}
