package tv.own.owntv.features.setup

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.BulkInsertHelper
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter.ImportState
import tv.own.owntv.core.sync.Panel
import tv.own.owntv.core.sync.Playlists
import tv.own.owntv.core.sync.neverAsked
import tv.own.owntv.features.settings.EpgSyncUi

/** On a TV the guide ended the wizard at once, and what did not load was never seen, nor its Retry. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SetupMissingSectionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val panel = Panel()
    private val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java).allowMainThreadQueries().build()
    private val importer = Playlists(context, db).importer
    private lateinit var vm: SetupViewModel

    private fun guides(): EpgRepository {
        val http = HttpClient(OkHttpClient())
        return EpgRepository(
            epgDao = db.epgDao(),
            http = http,
            xtream = XtreamClient(http),
            channelDao = db.channelDao(),
            customize = CustomizationStore(context),
            settings = SettingsRepository(context, LocaleStore.from(context)),
            context = context,
            db = db,
            bulkInsertHelper = BulkInsertHelper(db),
            sourceDao = db.sourceDao(),
            stalkerEpg = neverAsked(),
            epgSources = EpgSourceStore(context),
            viewerFirst = neverAsked(),
        )
    }

    @Before
    fun setUp() {
        val idle = Configuration.Builder().setExecutor(Executor { }).setTaskExecutor(Executor { }).build()
        runCatching { WorkManager.initialize(context, idle) }
        importer.useProfile(runBlocking { db.profileDao().insert(ProfileEntity(name = "Me", avatarColor = 0)) })
        panel.start()
        vm = SetupViewModel(
            importer = importer,
            epgRepository = guides(),
            epgSourceStore = EpgSourceStore(context),
            companion = neverAsked(),
            appScope = CoroutineScope(Dispatchers.Default),
            profiles = neverAsked(),
            profileDao = db.profileDao(),
            context = context,
        )
    }

    @After
    fun tearDown() {
        panel.stop()
        db.close()
    }

    /** What the viewer waits for, with the main thread running meanwhile. */
    private fun until(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + WAIT_MS
        while (!done()) {
            assertTrue("$what: ${vm.state.value}, ${vm.epgSync.value}", System.currentTimeMillis() < limit)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(STEP_MS)
        }
    }

    private fun imported() {
        until("the import ends") { vm.state.value !is ImportState.Running && vm.state.value != ImportState.Idle }
        // And whatever follows it.
        repeat(AFTER) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(STEP_MS)
        }
        assertTrue("${vm.state.value}", vm.state.value is ImportState.Success)
    }

    private fun add() {
        vm.startXtream("TV", panel.url, "user", "pass")
        imported()
    }

    @Test
    fun `the guide waits for a section that did not load and comes after Retry`() {
        panel.drops[CHANNELS] = ALWAYS
        add()
        assertEquals(EpgSyncUi.Hidden, vm.epgSync.value)
        panel.drops.clear()
        vm.loadTheRest()
        imported()
        assertEquals(EpgSyncUi.Ask("TV"), vm.epgSync.value)
    }

    @Test
    fun `with everything loaded the guide comes at once`() {
        add()
        assertEquals(EpgSyncUi.Ask("TV"), vm.epgSync.value)
    }

    private companion object {
        const val ALWAYS = 1_000
        const val CHANNELS = "get_live_streams"
        const val WAIT_MS = 30_000L
        const val STEP_MS = 10L
        const val AFTER = 20
    }
}
