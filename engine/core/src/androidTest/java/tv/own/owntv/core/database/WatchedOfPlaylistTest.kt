package tv.own.owntv.core.database

import androidx.room.useReaderConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType

/** What was watched of a playlist: out of sight while the playlist is off, gone when the playlist is removed. */
@RunWith(AndroidJUnit4::class)
class WatchedOfPlaylistTest {

    private lateinit var db: OwnTVDatabase
    private var profile = 0L

    @Before
    fun setUp() = runBlocking {
        db = ownTVTestDatabase()
        profile = db.profileDao().insert(ProfileEntity(name = "p", avatarColor = 0))
        for (source in longArrayOf(FIRST, SECOND)) {
            db.sourceDao().insert(SourceEntity(id = source, name = "s$source", type = SourceType.M3U, url = "u$source"))
            db.channelDao().insertAll(
                List(CHANNELS) { ChannelEntity(id = source * 100 + it, sourceId = source, name = "c$it", streamUrl = "u") },
            )
            db.movieDao().insertAll(listOf(MovieEntity(id = source, sourceId = source, name = "m", streamUrl = "u")))
            db.seriesDao().insertSeries(listOf(SeriesEntity(id = source, sourceId = source, name = "s")))
            db.seriesDao().upsertEpisodes(
                listOf(EpisodeEntity(id = source, seriesId = source, seasonNumber = 1, episodeNumber = 1, name = "e", streamUrl = "u")),
            )
        }
        // The second playlist was watched last, more of its channels than any list asks for.
        for (i in 0 until CHANNELS) {
            watched(MediaType.LIVE, FIRST * 100 + i, at = 1_000L + i)
            watched(MediaType.LIVE, SECOND * 100 + i, at = 2_000L + i)
        }
        for ((at, type) in listOf(MediaType.MOVIE, MediaType.SERIES, MediaType.EPISODE).withIndex()) {
            watched(type, FIRST, at = 3_000L + at)
            watched(type, SECOND, at = 4_000L + at)
            for (id in longArrayOf(FIRST, SECOND)) {
                db.progressDao().insertIfAbsent(PlaybackProgressEntity(profileId = profile, mediaType = type, itemId = id, positionMs = 1, durationMs = 9))
            }
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun aPlaylistThatIsOffLeavesRoomForTheOthers() = runBlocking {
        val live = db.channelDao().recentlyWatched(profile, listOf(FIRST), 5).first()
        assertEquals(5, live.size)
        assertEquals(setOf(FIRST), live.map { it.sourceId }.toSet())
        assertEquals(5, db.channelDao().recentlyWatchedWithTimestampFiltered(profile, listOf(FIRST), 5).first().size)
        assertEquals(FIRST, db.historyDao().observeMostRecent(profile, listOf(FIRST)).first()?.itemId)
        for (type in listOf(MediaType.MOVIE, MediaType.SERIES, MediaType.EPISODE)) {
            assertEquals(FIRST, db.historyDao().observeMostRecentOfType(profile, type, listOf(FIRST)).first()?.itemId)
        }
        assertNull(db.historyDao().observeMostRecent(profile, listOf(-1L)).first())
        // Switched on again: everything is where it was.
        val both = db.channelDao().recentlyWatched(profile, listOf(FIRST, SECOND), 5).first()
        assertEquals(setOf(SECOND), both.map { it.sourceId }.toSet())
    }

    @Test
    fun aRemovedPlaylistTakesWhatWasWatchedOfItOnly() = runBlocking {
        db.sourceDao().forgetWatched(SECOND)
        assertEquals(CHANNELS + 3, count("watch_history"))
        assertEquals(3, count("playback_progress"))
        assertEquals(FIRST, db.historyDao().observeMostRecent(profile, listOf(FIRST, SECOND)).first()?.itemId)
    }

    private suspend fun watched(type: MediaType, id: Long, at: Long) =
        db.historyDao().insertIfAbsent(WatchHistoryEntity(profileId = profile, mediaType = type, itemId = id, watchedAt = at))

    private suspend fun count(table: String): Int = db.useReaderConnection { c ->
        c.usePrepared("SELECT COUNT(*) FROM $table") { it.step(); it.getLong(0).toInt() }
    }

    private companion object {
        const val FIRST = 1L
        const val SECOND = 2L
        const val CHANNELS = 30
    }
}
