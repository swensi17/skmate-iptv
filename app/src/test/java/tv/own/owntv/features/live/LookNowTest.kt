package tv.own.owntv.features.live

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SettingsRepository.LiveView
import tv.own.owntv.ui.theme.ChannelViewPrefs

/** The look of the channels is kept as picked, and Back from the hours does not pick another. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LookNowTest {
    @get:Rule
    val screen = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val view = MutableStateFlow(LiveView.LIST)
    private val columns = MutableStateFlow(false)
    private val now = LookNow(view, columns)

    private fun shown() = runBlocking { now.view.first() to now.columns.first() }

    @Test
    fun `back from the hours shows the channels and the hours stay chosen`() {
        view.value = LiveView.GUIDE
        columns.value = true
        now.left()
        assertEquals(LiveView.LIST to true, shown())
        assertEquals("nothing is written", LiveView.GUIDE, view.value)
        now.over()
        assertEquals("the channels opened again", LiveView.GUIDE to true, shown())
    }

    @Test
    fun `a look picked is there before it is written`() {
        now.picked(ChannelsLook.COLUMNS)
        assertEquals(LiveView.LIST to true, shown())
        now.picked(ChannelsLook.GRID)
        assertEquals(LiveView.GUIDE to true, shown())
        now.left()
        assertEquals("the columns as they were", LiveView.LIST to true, shown())
        now.picked(ChannelsLook.TILES)
        assertEquals(LiveView.LIST to false, shown())
    }

    @Test
    fun `every look picked after any other is the one read back`() = runBlocking {
        ChannelViewPrefs.init(context)
        val settings = SettingsRepository(context, LocaleStore.from(context))
        for (from in ChannelsLook.entries) {
            for (to in ChannelsLook.entries) {
                settings.lookAtChannels(from)
                settings.lookAtChannels(to)
                // As after a start: from the files alone.
                ChannelViewPrefs.init(context)
                val kept = channelsLook(
                    settings.liveView.first(), settings.playerPanelColumns.first(), ChannelViewPrefs.mode,
                )
                assertEquals("$from, then $to", to, kept)
            }
        }
    }

    @Test
    fun `the look shown after back from the hours can be picked`() {
        ChannelViewPrefs.init(context)
        val settings = SettingsRepository(context, LocaleStore.from(context))
        val kept = LookNow(settings.liveView, settings.playerPanelColumns)
        runBlocking {
            settings.lookAtChannels(ChannelsLook.LIST)
            settings.lookAtChannels(ChannelsLook.GRID)
        }
        kept.left()
        val now = runBlocking { channelsLook(kept.view.first(), kept.columns.first(), ChannelViewPrefs.mode) }
        assertEquals(ChannelsLook.LIST, now)
        val picked = mutableListOf<ChannelsLook>()
        screen.setContent { LookTools(now, ChannelsLook.entries, { picked += it }) }
        screen.onNodeWithContentDescription(context.getString(now.label)).performClick()
        screen.waitForIdle()
        assertEquals("the press on the look shown is not passed by", listOf(ChannelsLook.LIST), picked)
        runBlocking { picked.forEach { settings.lookAtChannels(it) } }
        kept.over()
        assertEquals(LiveView.LIST, runBlocking { kept.view.first() })
    }
}
