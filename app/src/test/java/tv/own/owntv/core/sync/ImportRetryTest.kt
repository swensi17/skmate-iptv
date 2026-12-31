package tv.own.owntv.core.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.backup.UserDataResolver
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.BulkInsertHelper
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.epg.GuideDefaults
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.TrustedServers
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.setup.SourceImporter.ImportState
import tv.own.owntv.core.stalker.StalkerAuthManager
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/** The playlists as the app adds and refreshes them, but for the launcher, the backups and the work after an import. */
internal class Playlists(context: Context, db: OwnTVDatabase) {
    private val settings = SettingsRepository(context, LocaleStore.from(context))

    val sources = SourceRepository(
        sourceDao = db.sourceDao(),
        syncManager = syncManager(context, db),
        userData = UserDataResolver(
            context, db.channelDao(), db.movieDao(), db.seriesDao(), db.profileDao(), db.favoriteDao(), db.historyDao(),
            db.progressDao(), db.contentOrderDao(), db.customCategoryDao(), db.seriesSortOrderDao(), db.tombstoneDao(),
            db,
        ),
        channelDao = db.channelDao(),
        movieDao = db.movieDao(),
        seriesDao = db.seriesDao(),
        categoryDao = db.categoryDao(),
        playbackQuirkDao = db.playbackQuirkDao(),
        playbackPrefsDao = db.playbackPrefsDao(),
        recordingDao = db.recordingDao(),
        reminderDao = db.reminderDao(),
        customize = CustomizationStore(context),
        releaseGuides = {},
    )

    val importer = SourceImporter(
        profileDao = db.profileDao(),
        sourceDao = db.sourceDao(),
        sourceRepository = sources,
        backup = neverAsked<BackupManager>(),
        settings = settings,
        connectivity = ConnectivityObserver(context),
        importFinalizer = ImportFinalizer(
            channelDao = db.channelDao(),
            movieDao = db.movieDao(),
            seriesDao = db.seriesDao(),
            db = db,
            bulkInsertHelper = BulkInsertHelper(db),
            metadataDao = db.metadataDao(),
            epgSourceStore = EpgSourceStore(context),
            settings = settings,
            epgSyncScheduler = EpgSyncScheduler(context),
            guideDefaults = { GuideDefaults(emptyList(), emptyList()) },
        ),
        launcherIntegrationRepository = neverAsked<LauncherIntegrationRepository>(),
        catalogSyncScheduler = CatalogSyncScheduler(context),
        stalkerAuth = neverAsked<StalkerAuthManager>(),
        xtreamClient = XtreamClient(HttpClient(OkHttpClient())),
        trustedServers = TrustedServers(flowOf(emptySet())),
    )
}

/** Retry after an import with a section missing, and what the viewer marked and watched through a bad refresh. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ImportRetryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val panel = Panel()
    private val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java).allowMainThreadQueries().build()
    private val playlists = Playlists(context, db)
    private val importer = playlists.importer
    private var profile = 0L

    @Before
    fun setUp() {
        // Work is taken and never run.
        val idle = Configuration.Builder().setExecutor(Executor { }).setTaskExecutor(Executor { }).build()
        runCatching { WorkManager.initialize(context, idle) }
        profile = runBlocking { db.profileDao().insert(ProfileEntity(name = "Me", avatarColor = 0)) }
        importer.useProfile(profile)
        panel.start()
    }

    @After
    fun tearDown() {
        panel.stop()
        db.close()
    }

    private fun add(): ImportState.Success {
        runBlocking { importer.xtream(name = "TV", server = panel.url, username = "user", password = "pass") }
        return shown()
    }

    private fun shown(): ImportState.Success {
        val state = importer.state.value
        assertTrue("$state", state is ImportState.Success)
        return state as ImportState.Success
    }

    private fun retry(): ImportState.Success {
        panel.asked.clear()
        runBlocking { importer.loadTheRest() }
        return shown()
    }

    private fun refresh(clean: Boolean = false): SyncResult = runBlocking {
        playlists.sources.sync(list(), forcePrune = clean) {}
    }

    private suspend fun list() = db.sourceDao().getAllOnce().single()

    /** One channel, one film and one show starred, the channel and the film watched. */
    private fun mark() = runBlocking {
        val id = list().id
        val marked = listOfNotNull(
            db.channelDao().findByRemote(id, "2")?.let { MediaType.LIVE to it.id },
            db.movieDao().findByRemote(id, "2")?.let { MediaType.MOVIE to it.id },
            db.seriesDao().findSeriesByRemote(id, "2")?.let { MediaType.SERIES to it.id },
        )
        marked.forEach { (type, id) -> star(type, id) }
        marked.filter { it.first != MediaType.SERIES }.forEach { (type, id) -> watch(type, id) }
    }

    private suspend fun star(type: MediaType, id: Long) =
        db.favoriteDao().add(FavoriteEntity(profileId = profile, mediaType = type, itemId = id))

    private suspend fun watch(type: MediaType, id: Long) =
        db.historyDao().record(WatchHistoryEntity(profileId = profile, mediaType = type, itemId = id))

    /** What the viewer finds among the favorites, then in the history, by name. */
    private fun kept(): List<String> = runBlocking {
        val stars = db.favoriteDao().getAllOnce().map { "${named(it.mediaType, it.itemId)}" }
        val seen = db.historyDao().getAllOnce().map { "watched ${named(it.mediaType, it.itemId)}" }
        stars.sorted() + seen.sorted()
    }

    private suspend fun named(type: MediaType, id: Long): String? = when (type) {
        MediaType.LIVE -> db.channelDao().getById(id)?.name
        MediaType.MOVIE -> db.movieDao().getById(id)?.name
        else -> db.seriesDao().findSeriesByRemote(list().id, "2")?.takeIf { it.id == id }?.name
    }

    @Test
    fun `retry loads the missing section alone`() {
        panel.drops[CHANNELS] = ALWAYS
        assertEquals(SyncContentTypes(live = true, movies = false, series = false), add().warnings.notLoaded())
        panel.drops.clear()
        val done = retry()
        assertFalse("${done.warnings}", done.warnings.notLoaded().hasAny)
        assertEquals(SyncCounts(channels = 2, movies = 2, series = 2), done.counts)
        assertTrue("asked again: ${panel.asked}", panel.asked.none { it == FILMS || it == SHOWS })
        assertEquals(1, runBlocking { db.sourceDao().getAllOnce().size })
    }

    @Test
    fun `a retry that fails keeps the playlist and can be pressed again`() {
        panel.drops[FILMS] = ALWAYS
        val first = add()
        assertEquals(first.warnings.notLoaded(), retry().warnings.notLoaded())
        assertEquals(SyncCounts(channels = 2, movies = 0, series = 2), shown().counts)
        panel.drops.clear()
        assertEquals(SyncCounts(channels = 2, movies = 2, series = 2), retry().counts)
    }

    @Test
    fun `retry with nothing missing asks the server for nothing`() {
        val done = add()
        assertEquals(done, retry())
        assertEquals(emptyList<String>(), panel.asked.toList())
    }

    @Test
    fun `favorites and history stay through a retry`() {
        panel.drops[SHOWS] = ALWAYS
        add()
        mark()
        panel.drops.clear()
        retry()
        assertEquals(listOf("Channel 2", "Film 2", "watched Channel 2", "watched Film 2"), kept())
    }

    @Test
    fun `favorites and history stay when a refresh loses a section`() {
        add()
        mark()
        for (action in listOf(FILMS, SHOWS, CHANNELS)) {
            panel.drops[action] = ALWAYS
            refresh()
            assertEquals("$action did not come", ALL, kept())
            panel.drops.clear()
            refresh()
            assertEquals("$action is back", ALL, kept())
        }
    }

    @Test
    fun `an empty playlist takes no favorites and no history`() {
        val lines = listOf("One", "Two").joinToString("\n") { "#EXTINF:-1,$it\nhttp://example.test/$it.ts" }
        panel.answers[""] = "#EXTM3U\n$lines\n"
        runBlocking { importer.m3u(name = "TV", url = "${panel.url}/list.m3u") }
        shown()
        runBlocking {
            val two = db.channelDao().findByName(list().id, "Two")!!.id
            star(MediaType.LIVE, two)
            watch(MediaType.LIVE, two)
        }
        panel.answers[""] = "#EXTM3U\n"
        for (clean in listOf(false, true)) {
            assertTrue("clean $clean", refresh(clean) is SyncResult.Failed)
            assertEquals("clean $clean", listOf("Two", "watched Two"), kept())
        }
    }

    private companion object {
        const val ALWAYS = 1_000
        const val CHANNELS = "get_live_streams"
        const val FILMS = "get_vod_streams"
        const val SHOWS = "get_series"
        val ALL = listOf("Channel 2", "Film 2", "Show 2", "watched Channel 2", "watched Film 2")
    }
}
