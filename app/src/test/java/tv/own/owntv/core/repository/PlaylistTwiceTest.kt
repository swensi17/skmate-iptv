package tv.own.owntv.core.repository

import android.app.Application
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.backup.UserDataResolver
import tv.own.owntv.core.backup.UserDataWriter
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.live.ChannelRepeats
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.PlaylistTwins
import tv.own.owntv.core.live.allCopiesOf
import tv.own.owntv.core.live.isChannelVisible
import tv.own.owntv.core.live.observeChannelRepeats
import tv.own.owntv.core.live.withRepeats
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.sync.neverAsked
import tv.own.owntv.core.sync.syncManager

/** One file under two addresses: there is one playlist of it, and where there are two already, one list of channels. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlaylistTwiceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, OwnTVDatabase::class.java).allowMainThreadQueries().build()
    private val channels = db.channelDao()
    private var profile = 0L

    @Before
    fun setUp() = runBlocking { profile = db.profileDao().insert(ProfileEntity(name = "p", avatarColor = 0)) }

    @After
    fun tearDown() {
        PlaylistTwins.forget()
        db.close()
    }

    private fun repository() = SourceRepository(
        db.sourceDao(), syncManager(context, db), neverAsked(), channels, db.movieDao(), db.seriesDao(),
        db.categoryDao(), db.playbackQuirkDao(), db.playbackPrefsDao(), db.recordingDao(), db.reminderDao(),
        CustomizationStore(context), releaseGuides = {},
    )

    /** A playlist with the channels [names] in the group [group]; the ids begin with the playlist's. */
    private fun playlist(id: Long, names: List<String>, group: String = "News", addedAt: Long = id) = runBlocking {
        val source = SourceEntity(id = id, name = "s$id", type = SourceType.M3U, url = "u$id", createdAt = addedAt)
        db.sourceDao().insert(source)
        val folder = CategoryEntity(id = id, sourceId = id, name = group, mediaType = MediaType.LIVE)
        db.categoryDao().insertAll(listOf(folder))
        channels.insertAll(names.mapIndexed { i, name -> channel(id * 100 + i, id, name) })
    }

    private fun channel(id: Long, source: Long, name: String) = ChannelEntity(
        id = id, sourceId = source, categoryId = source, name = name, remoteId = "$id",
        streamUrl = "http://h.test/$name",
    )

    private fun repeats(vararg sources: Long): ChannelRepeats =
        runBlocking { channels.observeChannelRepeats(sources.toList()).first() }

    @Test
    fun `a playlist added twice is there once, with its new address`() = runBlocking {
        val sources = repository()
        val first = sources.addM3uSource(profile, "Mine", "https://www.dropbox.com/a.m3u?rlkey=k&st=1&dl=0")
        val again = sources.addM3uSource(profile, "Again", "https://www.dropbox.com/a.m3u?rlkey=k&st=2&dl=0")
        assertEquals(first.id, again.id)
        val stored = db.sourceDao().observeForProfile(profile).first().single()
        assertEquals("https://www.dropbox.com/a.m3u?rlkey=k&st=2&dl=0", stored.url)
        assertEquals("Mine", stored.name)
        sources.addM3uSource(profile, "Other", "https://www.dropbox.com/b.m3u?rlkey=k&st=1&dl=0")
        assertEquals(2, db.sourceDao().observeForProfile(profile).first().size)
    }

    @Test
    fun `two adds at once make one playlist`() = runBlocking {
        val sources = repository()
        val added = List(4) {
            async(Dispatchers.IO) { sources.addM3uSource(profile, "TV", "http://h.test/a") }
        }
        assertEquals(1, added.awaitAll().map { it.id }.distinct().size)
    }

    @Test
    fun `another person's playlist is not touched`() = runBlocking {
        val sources = repository()
        val other = db.profileDao().insert(ProfileEntity(name = "q", avatarColor = 0))
        val theirs = sources.addM3uSource(other, "TV", "http://h.test/a")
        assertTrue(theirs.id != sources.addM3uSource(profile, "TV", "http://h.test/a").id)
    }

    @Test
    fun `the second copy is a repeat, and one within a playlist is not`() {
        playlist(1, listOf("A", "B", "B"))
        playlist(2, listOf("A", "B", "B", "C"))
        val again = repeats(1, 2)
        assertEquals(setOf(200L, 201L, 202L), again.ids)
        assertEquals("the second one has a channel of its own", emptySet<Long>(), again.playlists + again.groups)
    }

    @Test
    fun `the one added earlier stays, whatever its id`() {
        playlist(1, listOf("A"), addedAt = 20)
        playlist(2, listOf("A"), addedAt = 10)
        val again = repeats(1, 2)
        assertEquals(setOf(100L), again.ids)
        assertEquals(setOf(1L), again.playlists)
        assertEquals(setOf(1L), again.groups)
    }

    @Test
    fun `another group or another link is another channel`() = runBlocking {
        playlist(1, listOf("A"))
        playlist(2, listOf("A"), group = "Sport")
        playlist(3, emptyList())
        channels.insertAll(listOf(channel(300, 3, "A").copy(streamUrl = "http://h.test/other")))
        assertEquals(emptySet<Long>(), repeats(1, 2, 3).ids)
    }

    @Test
    fun `with the first playlist off or removed the second is whole`() = runBlocking {
        playlist(1, listOf("A"))
        playlist(2, listOf("A"))
        assertEquals(emptySet<Long>(), repeats(2).ids)
        db.sourceDao().delete(db.sourceDao().getById(1)!!)
        assertEquals(emptySet<Long>(), repeats(1, 2).ids)
        assertEquals(1, channels.countForSourceOnce(2))
    }

    @Test
    fun `a channel watched in the second playlist stays in the history`() = runBlocking {
        playlist(1, listOf("A"))
        playlist(2, listOf("A"))
        val seen = WatchHistoryEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = 200, watchedAt = 5)
        db.historyDao().record(seen)
        val rules = SectionCustomizations(repeats = repeats(1, 2).ids)
        val watched = channels.recentlyWatchedWithTimestampFiltered(profile, listOf(1, 2), 10).first()
        assertEquals(listOf(200L), watched.map { it.channel.id })
        assertTrue(isChannelVisible(watched.single().channel, rules, emptySet(), LiveKey.History))
    }

    private suspend fun seen(id: Long, at: Long) = db.historyDao()
        .record(WatchHistoryEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = id, watchedAt = at))

    private suspend fun liked(id: Long, at: Long) = db.favoriteDao()
        .add(FavoriteEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = id, addedAt = at))

    private suspend fun watched(vararg sources: Long): List<Long> {
        val ids = sources.toList()
        val recent = channels.recentlyWatched(profile, ids, 10).first().map { it.id }
        val timed = channels.recentlyWatchedWithTimestampFiltered(profile, ids, 10).first().map { it.channel.id }
        assertEquals("the row of the home screen and the list", recent, timed)
        assertEquals(recent.size, channels.countHistory(profile, ids).first())
        assertEquals(recent.toSet(), channels.watchedIdsShown(profile, ids).toSet())
        return recent
    }

    private suspend fun favourites(vararg sources: Long): List<Long> {
        val ids = sources.toList()
        val kept = channels.snapshotFavoritesManual(profile, ContentOrderEntity.FAV_CONTEXT, ids, 10).map { it.id }
        assertEquals(kept.toSet(), channels.favoritesListAlpha(profile, ids).first().map { it.id }.toSet())
        assertEquals(kept.size, channels.countFavorites(profile, ids).first())
        assertEquals(kept.toSet(), channels.favoriteIdsShown(profile, ids).toSet())
        return kept
    }

    @Test
    fun `a channel watched in both playlists is in the history once, by its later entry`() = runBlocking {
        playlist(1, listOf("A", "B", "B"))
        playlist(2, listOf("A", "B"))
        seen(100, at = 9)
        seen(200, at = 5)
        seen(201, at = 7)
        assertEquals(listOf(100L, 201L), watched(1, 2))
        seen(200, at = 20)
        assertEquals(listOf(200L, 201L), watched(1, 2))
        assertEquals("with the second one off the first has its own", listOf(100L), watched(1))
        assertEquals("nothing is deleted", 3, db.historyDao().getAllOnce().size)
        seen(101, at = 30)
        seen(102, at = 31)
        assertEquals("two within one playlist are two", listOf(102L, 101L, 200L), watched(1, 2))
    }

    @Test
    fun `another person's history and favourites do not count`() = runBlocking {
        playlist(1, listOf("A"))
        playlist(2, listOf("A"))
        val other = db.profileDao().insert(ProfileEntity(name = "q", avatarColor = 0))
        seen(100, at = 5)
        liked(100, at = 5)
        db.historyDao()
            .record(WatchHistoryEntity(profileId = other, mediaType = MediaType.LIVE, itemId = 200, watchedAt = 9))
        db.favoriteDao()
            .add(FavoriteEntity(profileId = other, mediaType = MediaType.LIVE, itemId = 200, addedAt = 9))
        assertEquals(listOf(100L), watched(1, 2))
        assertEquals(listOf(100L), favourites(1, 2))
    }

    @Test
    fun `a favourite of both playlists is there once`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "C"))
        playlist(3, listOf("A"), group = "Sport")
        liked(100, at = 5)
        liked(200, at = 5)
        liked(101, at = 1)
        liked(300, at = 2)
        assertEquals("added together, one stays", listOf(200L, 300L, 101L), favourites(1, 2, 3))
        assertEquals(listOf(100L, 101L), favourites(1))
        assertEquals("nothing is deleted", 4, db.favoriteDao().getAllOnce().size)
    }

    @Test
    fun `taken out by hand, the channel does not come back from the other playlist`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A"))
        listOf(100L, 200L, 101L).forEach { seen(it, at = it); liked(it, at = it) }
        val writer = writer()
        writer.removeHistory(profile, MediaType.LIVE, 200)
        writer.removeFavorite(profile, MediaType.LIVE, 200)
        assertEquals(listOf(101L), watched(1, 2))
        assertEquals(listOf(101L), favourites(1, 2))
    }

    private suspend fun starred(vararg sources: Long): Set<Long> =
        channels.observeStarred(profile, sources.toList()).first().toSet()

    @Test
    fun `the star of the second playlist's copy is on the one listed, and comes off both`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "B"))
        playlist(3, listOf("A"), group = "Sport")
        liked(200, at = 5)
        assertEquals(setOf(100L, 200L), starred(1, 2, 3))
        assertEquals("with the second one off it is not in the list either", setOf(200L), starred(1, 3))
        writer().removeFavorite(profile, MediaType.LIVE, 100)
        assertEquals(emptySet<Long>(), starred(1, 2, 3))
        assertEquals(0, db.favoriteDao().getAllOnce().size)
    }

    @Test
    fun `a group that has the channel from one playlist knows it from the other`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "B"))
        db.customCategoryDao().appendItem(profile, MediaType.LIVE, "custom:g", 200)
        suspend fun twins(id: Long, group: String) = channels.memberTwins(profile, group, id, listOf(1, 2))
        assertEquals(listOf(200L), twins(100, "custom:g"))
        assertEquals(emptyList<Long>(), twins(101, "custom:g"))
        assertEquals(emptyList<Long>(), twins(100, "custom:other"))
    }

    @Test
    fun `repeats are looked for only between playlists that share a channel`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("C"))
        playlist(3, listOf("B", "D"))
        val all = listOf(1L, 2L, 3L)
        assertEquals("nothing is known yet", all, PlaylistTwins.among(all))
        val twinned = channels.twinned(all)
        assertEquals(setOf(1L, 3L), twinned.toSet())
        PlaylistTwins.learn(all, twinned)
        assertEquals(listOf(1L, 3L), PlaylistTwins.among(all))
        assertEquals(emptyList<Long>(), PlaylistTwins.among(listOf(1, 2)))
        assertEquals(emptyList<Long>(), PlaylistTwins.among(listOf(1)))
        assertEquals("a playlist added since", listOf(1L, 4L), PlaylistTwins.among(listOf(1, 4)))
        seen(101, at = 5)
        seen(300, at = 7)
        liked(300, at = 7)
        assertEquals(listOf(300L), watched(1, 2, 3))
        assertEquals(setOf(101L, 300L), starred(1, 2, 3))
        assertEquals(setOf(300L), repeats(1, 2, 3).ids)
    }

    @Test
    fun `a refresh that brings the first repeat is noticed by lists already open`() = runBlocking {
        playlist(1, listOf("A"))
        playlist(2, listOf("B"))
        PlaylistTwins.learn(listOf(1, 2), channels.twinned(listOf(1, 2)))
        assertEquals(emptySet<Long>(), repeats(1, 2).ids)
        channels.insertAll(listOf(channel(210, 2, "A")))
        val found = async { channels.observeChannelRepeats(listOf(1, 2)).first { it.rows.isNotEmpty() } }
        PlaylistTwins.learn(listOf(1, 2), channels.twinned(listOf(1, 2)))
        assertEquals(setOf(210L), found.await().ids)
    }

    /** What a viewer with the rules [cust] sees of both playlists in the list [key]. */
    private fun listed(cust: SectionCustomizations, key: LiveKey = LiveKey.All): List<Long> = runBlocking {
        val ids = listOf(1L, 2L)
        val again = channels.observeChannelRepeats(ids, flowOf(cust)).first()
        val rules = again.appliedTo(cust)
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(
            db.categoryDao().observe(ids, MediaType.LIVE).first(), cust.hiddenCategories, isKidsProfile = false,
        )
        val all = channels.allForSources(ids, 100)
        val shown = all.filter { isChannelVisible(it, rules, hidden, key) }.map { it.id }
        // The search finds the very same ones.
        val found = channels.withRepeats(cust, ids, all)
        assertEquals(shown, all.filter { isChannelVisible(it, found, hidden, key) }.map { it.id })
        shown
    }

    private val plain = SectionCustomizations(hideAdult = false)

    @Test
    fun `with the first copy hidden the second one is listed`() {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "B"))
        assertEquals(listOf(100L, 101L), listed(plain))
        val first = plain.copy(hiddenItems = mapOf("1:100" to "A"))
        assertEquals(listOf(101L, 200L), listed(first))
        val second = plain.copy(hiddenItems = mapOf("2:200" to "A"))
        assertEquals("the second one hidden", listOf(100L, 101L), listed(second))
        val both = plain.copy(hiddenItems = first.hiddenItems + second.hiddenItems)
        assertEquals("both hidden", listOf(101L), listed(both))
    }

    @Test
    fun `with the group of the first hidden the second one's is there whole`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "B"))
        val cust = plain.copy(hiddenCategories = setOf("1:News"))
        assertEquals(listOf(200L, 201L), listed(cust))
        val again = channels.observeChannelRepeats(listOf(1, 2), flowOf(cust)).first()
        assertEquals("its group and playlist are read", emptySet<Long>(), again.groups + again.playlists)
        assertEquals(emptyList<Long>(), listed(plain.copy(hiddenCategories = setOf("1:News", "2:News"))))
    }

    @Test
    fun `an adult mark on either copy hides the channel while adults are hidden`() {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "B"))
        val marked = SectionCustomizations(adultMarks = mapOf("2:200" to "1"))
        assertEquals(listOf(101L), listed(marked.copy(hideAdult = true)))
        assertEquals("opened by the PIN", listOf(100L, 101L), listed(marked))
        assertEquals("in the history too", false, 100L in listed(marked.copy(hideAdult = true), LiveKey.History))
        val group = SectionCustomizations(hideAdult = true, adultGroups = mapOf("2:News" to "1"))
        assertEquals(emptyList<Long>(), listed(group.copy(hiddenCategories = setOf("2:News"))))
    }

    @Test
    fun `a hidden copy does not stand in the way in the history and favourites`() = runBlocking {
        playlist(1, listOf("A"))
        playlist(2, listOf("A"))
        seen(200, at = 5)
        seen(100, at = 9)
        liked(200, at = 5)
        liked(100, at = 9)
        assertEquals(listOf(100L), watched(1, 2))
        val cust = plain.copy(hiddenItems = mapOf("1:100" to "A"))
        channels.observeChannelRepeats(listOf(1, 2), flowOf(cust)).first()
        assertEquals("the hidden one is left out by the list itself", listOf(100L, 200L), watched(1, 2))
        assertEquals(listOf(100L, 200L), favourites(1, 2))
    }

    @Test
    fun `three playlists pass the place on`() {
        playlist(1, listOf("A"))
        playlist(2, listOf("A"))
        playlist(3, listOf("A"))
        val cust = plain.copy(hiddenItems = mapOf("1:100" to "A"))
        val again = runBlocking { channels.observeChannelRepeats(listOf(1, 2, 3), flowOf(cust)).first() }
        assertEquals("the second stands in, the third gives way to it", setOf(300L), again.ids)
        val both = runBlocking { channels.allCopiesOf(channels.getById(200)!!) }
        assertEquals(setOf(100L, 200L, 300L), both.map { it.id }.toSet())
    }

    private fun writer(): UserDataWriter {
        val resolver = UserDataResolver(
            context, channels, db.movieDao(), db.seriesDao(), db.profileDao(), db.favoriteDao(), db.historyDao(),
            db.progressDao(), db.contentOrderDao(), db.customCategoryDao(), db.seriesSortOrderDao(),
            db.tombstoneDao(), db,
        )
        return UserDataWriter(
            db, db.favoriteDao(), db.historyDao(), db.progressDao(), db.customCategoryDao(), resolver,
        )
    }

    @Test
    fun `the lists, their counts and the numbers agree`() = runBlocking {
        playlist(1, listOf("A", "B"))
        playlist(2, listOf("A", "B", "C"))
        val ids = listOf(1L, 2L)
        val again = repeats(1, 2)
        val rules = SectionCustomizations(repeats = again.ids)
        val all = channels.allForSources(ids, 100)
        fun shown(key: LiveKey) = all.count { isChannelVisible(it, rules, emptySet(), key) }
        assertEquals(3, shown(LiveKey.All))
        assertEquals(3, all.size - again.countIn(LiveKey.All, emptySet(), emptySet()))
        assertEquals("one folder of both groups", 2, again.countIn(LiveKey.Folder(1), emptySet(), setOf(1, 2)))
        assertEquals(0, again.countIn(LiveKey.All, hiddenCats = setOf(2), folders = emptySet()))
        assertEquals("a favourite stays where it was put", 5, shown(LiveKey.Favorites))
        assertEquals(0, again.countIn(LiveKey.Favorites, emptySet(), emptySet()))
        val found = channels.withRepeats(SectionCustomizations(), ids, all.filter { it.name == "A" })
        assertEquals(listOf(100L), all.filter { it.name == "A" && !found.isRepeat(it) }.map { it.id })
    }
}
