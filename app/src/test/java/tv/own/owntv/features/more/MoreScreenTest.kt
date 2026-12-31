package tv.own.owntv.features.more

import android.app.ActivityManager
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.di.coreModule
import tv.own.owntv.core.di.dataModule
import tv.own.owntv.core.di.databaseModule
import tv.own.owntv.di.appModule
import tv.own.owntv.di.playerModule

/** The settings on the right are the whole of More: nothing else of it is on the screen, not even out of sight. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MoreScreenTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun open() {
        stopKoin()
        anOrdinaryBox()
        startKoin {
            androidContext(screen.activity.applicationContext)
            modules(coreModule, appModule, databaseModule, dataModule, playerModule, memory)
        }
        screen.mainClock.autoAdvance = false
        screen.setContent {
            MoreScreen(
                profileName = NAME,
                playlistLabel = "",
                avatarId = 0,
                avatarPath = "",
                onSwitchProfile = {},
                onPickAvatar = {},
                onOpenSettings = { _, _ -> },
                onPlayChannel = {},
                onPlayMovie = { _, _ -> },
                onPlayEpisode = { _, _, _ -> },
                onOpenSeries = {},
                onChildFocused = {},
            )
        }
        repeat(FRAMES) { screen.mainClock.advanceTimeByFrame() }
    }

    /** How strong the box is gets remembered for all the tests after this one; no work is really started. */
    private fun anOrdinaryBox() {
        shadowOf(screen.activity.getSystemService(ActivityManager::class.java))
            .setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = MEMORY })
        if (WorkManager.isInitialized()) return
        val idle = Configuration.Builder().setExecutor { }.setTaskExecutor { }.build()
        WorkManager.initialize(screen.activity.applicationContext, idle)
    }

    @After
    fun close() = stopKoin()

    @Test
    fun `the settings have no second list behind the edge`() {
        screen.onAllNodesWithText(screen.activity.getString(R.string.common_nav_settings)).onFirst().assertExists()
        screen.onAllNodesWithText(NAME).fetchSemanticsNodes().let { check(it.isEmpty()) { "the old list is drawn" } }
    }

    /** The app's own SQLite is built for Android and does not load here. */
    private val memory = module {
        single { Room.inMemoryDatabaseBuilder(androidContext(), OwnTVDatabase::class.java).build() }
    }

    private companion object {
        const val NAME = "Viewer of the old list"
        const val FRAMES = 20
        const val MEMORY = 8L shl 30
    }
}
