package tv.own.owntv.core.backup

import android.app.Application
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.ProfileSourceCrossRef
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.MetadataOverrideStore
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.player.ForceMpvStore
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.profile.ProfileAvatarStore
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.subtitles.OpenSubtitlesAuthStore

/** What a backup without a password says of the playlists' accounts, and what comes back from it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class BackupWithoutPasswordTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsRepository(context, LocaleStore.from(context))
    private val customize = CustomizationStore(context)
    private val guides = EpgSourceStore(context)
    private val folder = File(context.cacheDir, "backup-without-password")
    private val userData = UserDataResolver(
        context, db.channelDao(), db.movieDao(), db.seriesDao(), db.profileDao(), db.favoriteDao(), db.historyDao(),
        db.progressDao(), db.contentOrderDao(), db.customCategoryDao(), db.seriesSortOrderDao(), db.tombstoneDao(), db,
    )
    private val backup = BackupManager(
        profileDao = db.profileDao(),
        sourceDao = db.sourceDao(),
        settings = settings,
        customize = customize,
        userData = userData,
        epgSources = guides,
        forceMpvStore = ForceMpvStore(context, db.playbackQuirkDao()),
        vodEngineStore = VodEngineStore(context, db.playbackQuirkDao()),
        db = db,
        tmdbOverrides = MetadataOverrideStore(context),
        metadataDao = db.metadataDao(),
        openSubAuth = OpenSubtitlesAuthStore(context),
        backgroundsDir = File(folder, "backgrounds"),
        subtitlesDir = File(folder, "subtitles"),
        avatarStore = ProfileAvatarStore(context),
    )

    @Before
    fun setUp() = runBlocking {
        folder.deleteRecursively()
        folder.mkdirs()
        guides.importJson(null)
        db.profileDao().insert(ProfileEntity(id = HOME, name = "Home", avatarColor = 1, avatarId = 1, pinHash = PIN))
        Unit
    }

    @After
    fun tearDown() {
        db.close()
        folder.deleteRecursively()
    }

    private suspend fun add(source: SourceEntity) {
        db.sourceDao().insert(source)
        db.sourceDao().link(ProfileSourceCrossRef(HOME, source.id))
    }

    private fun panel(id: Long, server: String, password: String = PASSWORD) =
        SourceEntity(
            id = id,
            name = "Panel $id",
            type = SourceType.XTREAM,
            url = server,
            username = LOGIN,
            password = password,
        )

    private fun guideOf(server: String, password: String = PASSWORD) =
        "$server/xmltv.php?username=${encoded(LOGIN)}&password=${encoded(password)}"

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")

    private suspend fun export(password: String? = null) =
        File(backup.export(folder, backupPassword = password).getOrThrow())

    private suspend fun forgetAll() {
        db.sourceDao().getAllOnce().forEach { db.sourceDao().delete(it) }
        db.profileDao().deleteAll()
        guides.importJson(null)
    }

    /** The password is nowhere in the file, and the login only where the playlist keeps it. */
    private fun assertNoPassword(text: String, password: String = PASSWORD) {
        val root = JSONObject(text)
        val sources = root.getJSONArray("sources")
        repeat(sources.length()) { sources.getJSONObject(it).remove("username") }
        val rest = root.toString()
        listOf(password, encoded(password), PIN).forEach {
            assertFalse("$it in $text", text.contains(it, ignoreCase = true))
        }
        listOf(LOGIN, encoded(LOGIN)).forEach { assertFalse("$it in $rest", rest.contains(it, ignoreCase = true)) }
    }

    private suspend fun addChannel(server: String): Long {
        val url = "$server/live/${encoded(LOGIN)}/${encoded(PASSWORD)}/5.ts"
        db.channelDao().insertAll(listOf(ChannelEntity(sourceId = 1, name = "Five", streamUrl = url, remoteId = "5")))
        return db.channelDao().allForSources(listOf(1L), 10).single().id
    }

    @Test
    fun `the password is nowhere in the file`() = runBlocking {
        val server = "http://a.example:8080"
        add(panel(1, server).copy(epgUrl = guideOf(server) + "&days=7"))
        val removed = guides.add("Removed", guideOf(server) + "&old=1")
        guides.remove(removed.id)
        guides.add("Mine", guideOf(server))
        guides.add("Mine too", guideOf("https://a.example"))
        val failed = guides.add("Not mine", "http://other.example/e.xml")
        guides.markError(failed.id, "no answer from $LOGIN and $PASSWORD")
        customize.setItemLogo(HOME, MediaType.LIVE, "1:5", "$server/live/${encoded(LOGIN)}/${encoded(PASSWORD)}/5.png")

        assertNoPassword(BackupContainer.open(export()).json)
    }

    @Test
    fun `a password with the signs of an address is nowhere in the file`() = runBlocking {
        val server = "http://b.example"
        val password = "p@ss/Wo%rd+9"
        add(panel(1, server, password))
        guides.add("Encoded", guideOf(server, password))
        guides.add("As it is", "http://$LOGIN:$password@b.example/guide.xml")

        assertNoPassword(BackupContainer.open(export()).json, password)
    }

    /** The playlist is deleted, a guide removed from it and a channel's logo stay on the device. */
    @Test
    fun `what a deleted playlist left behind says no password`() = runBlocking {
        val server = "http://gone.example:8080"
        val account = "${encoded(LOGIN)}/${encoded(PASSWORD)}"
        guides.remove(guides.add("Removed", guideOf(server)).id)
        guides.remove(guides.add("Own", "http://guide.example/removed.xml").id)
        customize.setItemLogo(HOME, MediaType.LIVE, "9:5", "$server/live/$account/5.png")
        customize.setItemLogo(HOME, MediaType.LIVE, "9:6", "http://$LOGIN:$PASSWORD@gone.example/6.png")
        customize.setItemLogo(HOME, MediaType.LIVE, "9:7", "http://logo.example/7.png")

        val file = BackupContainer.open(export()).json
        assertNoPassword(file)
        assertTrue(file, "removed.xml" in file && "7.png" in file)
    }

    @Test
    fun `an account written into the server's address is nowhere in the file`() = runBlocking {
        add(panel(1, "http://$LOGIN:$PASSWORD@c.example:80/?username=$LOGIN&password=$PASSWORD"))
        val file = BackupContainer.open(export()).json
        assertNoPassword(file)
        assertEquals("http://c.example:80", JSONObject(file).getJSONArray("sources").getJSONObject(0).getString("url"))
    }

    @Test
    fun `the link of a playlist and a guide's own link stay`() = runBlocking {
        val link = "http://d.example/get.php?username=link&password=itself&type=m3u"
        add(SourceEntity(id = 1, name = "Link", type = SourceType.M3U, url = link))
        guides.add("Own", "http://guide.example/all.xml.gz")
        val root = JSONObject(BackupContainer.open(export()).json)
        assertEquals(link, root.getJSONArray("sources").getJSONObject(0).getString("url"))
        val guide = JSONArray(root.getString("epgSources")).getJSONObject(0)
        assertEquals("http://guide.example/all.xml.gz", guide.getString("url"))
    }

    @Test
    fun `the guide of a playlist comes back in its place with its settings`() = runBlocking {
        val server = "http://e.example"
        add(panel(1, server))
        guides.add("First", "http://first.example/e.xml")
        val own = guides.add("Panel guide", guideOf(server))
        guides.add("Last", "http://last.example/e.xml")
        settings.setEpgAutoRefresh(own.id, EpgRefresh(EpgAutoRefresh.HOURS_24))
        val file = export()
        forgetAll()

        backup.import(file).getOrThrow()

        val back = guides.getAll()
        assertEquals(listOf("First", "Panel guide", "Last"), back.map { it.name })
        assertTrue(JSONObject(settings.exportEpgAutoRefresh().toString()).has("${back[1].id}"))
        val source = db.sourceDao().getAllOnce().single()
        assertEquals(server, source.url)
        assertEquals(LOGIN, source.username)
        assertTrue(source.password.isNullOrEmpty())
    }

    @Test
    fun `favourites, history and own groups come back with the channels`() = runBlocking {
        val server = "http://h.example"
        add(panel(1, server))
        val channel = addChannel(server)
        val group = customize.createCustomCategory(HOME, MediaType.LIVE, "Mine").id
        db.favoriteDao().add(FavoriteEntity(profileId = HOME, mediaType = MediaType.LIVE, itemId = channel))
        db.historyDao().record(WatchHistoryEntity(profileId = HOME, mediaType = MediaType.LIVE, itemId = channel))
        db.customCategoryDao().appendItem(HOME, MediaType.LIVE, group, channel)
        val file = export()
        val text = BackupContainer.open(file).json
        assertNoPassword(text)
        assertFalse(text, "h.example/live" in text || "h.example\\/live" in text)
        assertEquals(3, JSONObject(text).getJSONArray("userData").length())
        forgetAll()

        backup.import(file).getOrThrow()
        // The password typed in, the playlist is synced: its channels are here again, under other numbers.
        addChannel("http://unused.example")
        userData.resolvePending()

        val back = db.channelDao().allForSources(listOf(1L), 10).single().id
        assertEquals(listOf(back), db.favoriteDao().getAllOnce().map { it.itemId })
        assertEquals(listOf(back), db.historyDao().getAllOnce().map { it.itemId })
        assertEquals(listOf(back), db.customCategoryDao().getAllOnce().map { it.itemId })
    }

    @Test
    fun `a copy put back over its own playlists changes nothing`() = runBlocking {
        val server = "http://f.example"
        add(panel(1, server))
        add(panel(2, server).copy(username = "second-$LOGIN"))
        guides.add("Panel guide", guideOf(server))
        val before = db.sourceDao().getAllOnce()
        val list = guides.getAll().map { it.url }
        val file = export()

        backup.import(file).getOrThrow()

        assertEquals(before, db.sourceDao().getAllOnce())
        assertEquals(list, guides.getAll().map { it.url })
    }

    @Test
    fun `a copy with a password brings everything back`() = runBlocking {
        val server = "http://g.example"
        add(panel(1, server))
        guides.add("Panel guide", guideOf(server))
        val file = export("long enough")
        forgetAll()

        backup.import(file, backupPassword = "long enough").getOrThrow()

        val source = db.sourceDao().getAllOnce().single()
        assertEquals(LOGIN to PASSWORD, source.username to source.password)
        assertEquals(PIN, db.profileDao().getAllOnce().single().pinHash)
        assertEquals(listOf(guideOf(server)), guides.getAll().map { it.url })
    }

    /** The file was written by SkMate 2.9.32 itself: a link, a panel and its guide with the account in it. */
    @Test
    fun `a copy made by 2-9-32 is read as before`() = runBlocking {
        val file = File(folder, "old.own")
        file.writeBytes(javaClass.getResourceAsStream("/backup-2.9.32.own")!!.use { it.readBytes() })
        val old = JSONArray(JSONObject(BackupContainer.open(file).json).getString("epgSources"))
        forgetAll()

        backup.import(file).getOrThrow()

        val sources = db.sourceDao().getAllOnce()
        assertEquals(setOf(SourceType.M3U, SourceType.XTREAM), sources.map { it.type }.toSet())
        assertFalse(sources.single { it.type == SourceType.XTREAM }.username.isNullOrBlank())
        val urls = (0 until old.length()).map { old.getJSONObject(it).getString("url") }
        assertEquals(urls, guides.getAll().map { it.url })
        assertEquals(2, db.profileDao().getAllOnce().size)
    }

    private companion object {
        const val HOME = 1L
        const val LOGIN = "viewer-login"
        const val PASSWORD = "Sekret-7731"
        const val PIN = "pin-hash-0001"
    }
}
