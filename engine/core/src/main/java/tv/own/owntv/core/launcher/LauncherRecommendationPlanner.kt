package tv.own.owntv.core.launcher

import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.switchedOnSources
import tv.own.owntv.core.settings.SettingsRepository
import java.nio.ByteBuffer
import java.security.MessageDigest

class LauncherRecommendationPlanner(
    private val sourceDao: SourceDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val progressDao: ProgressDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val settings: SettingsRepository,
) {
    companion object {
        private const val WATCH_NEXT_MIN_POSITION_MS = 10_000L
        private const val WATCH_NEXT_COMPLETE_FRACTION = 0.95f
        private const val CONTINUATION_MAX_ITEMS = 10
    }

    suspend fun buildSnapshot(profileId: Long): LauncherSnapshot = withContext(Dispatchers.IO) {
        LauncherSnapshot(profileId = profileId, continuationItems = buildContinuationItems(profileId))
    }

    suspend fun buildContinuationItems(profileId: Long): List<LauncherContinuationItem> = withContext(Dispatchers.IO) {
        val sources = sourcesForProfile(profileId)
        if (sources.isEmpty()) return@withContext emptyList()
        val movieSourceIds = sources.filter { it.syncMovies }.map { it.id }.toSet()
        val seriesSourceIds = sources.filter { it.syncSeries }.map { it.id }.toSet()
        if (movieSourceIds.isEmpty() && seriesSourceIds.isEmpty()) return@withContext emptyList()

        // Everything below used to re-read the same rows once per progress entry: the visibility check re-loads the
        // profile on every call. Scoped to one build, so a profile edit or a category change still takes effect on
        // the next refresh.
        val visibleByCategory = HashMap<Long?, Boolean>()
        suspend fun categoryVisible(categoryId: Long?): Boolean =
            visibleByCategory.getOrElse(categoryId) {
                isCategoryVisibleToProfile(profileId, categoryId).also { visibleByCategory[categoryId] = it }
            }

        suspend fun movieFrom(progress: PlaybackProgressEntity): (suspend () -> LauncherContinuationItem?)? {
            // The cheap question first: a film watched to its end is most of a long history.
            if (!eligibleForWatchNext(progress.positionMs, progress.durationMs)) return null
            val movie = movieDao.getById(progress.itemId) ?: return null
            if (movie.sourceId !in movieSourceIds || !categoryVisible(movie.categoryId)) return null
            return { movieItem(movie, progress) }
        }

        // A show stands once, by the episode watched last.
        val seenShows = HashSet<Long>()
        suspend fun episodeFrom(progress: PlaybackProgressEntity): (suspend () -> LauncherContinuationItem?)? {
            val episode = seriesDao.getEpisodeById(progress.itemId) ?: return null
            if (episode.seriesId in seenShows) return null
            val show = seriesDao.getSeriesById(episode.seriesId) ?: return null
            if (show.sourceId !in seriesSourceIds || !categoryVisible(show.categoryId)) return null
            seenShows += episode.seriesId
            val complete = isCompleted(progress)
            if (!complete && !eligibleForWatchNext(progress.positionMs, progress.durationMs)) return null
            return {
                // One full episode list, usually hundreds of rows: read only for a show that is about to be listed.
                val episodes = orderedEpisodes(show.id)
                val currentIndex = episodes.indexOfFirst { it.id == episode.id }
                if (complete && currentIndex == episodes.lastIndex) null
                else episodeItem(show, episode, progress, episodes, currentIndex, complete)
            }
        }

        firstBuilt(progressDao.recentForProfile(profileId), CONTINUATION_MAX_ITEMS) { progress ->
            when (progress.mediaType) {
                MediaType.MOVIE -> movieFrom(progress)
                MediaType.EPISODE -> episodeFrom(progress)
                MediaType.LIVE, MediaType.SERIES -> null
            }
        }
    }

    /** The profile's playlists that are switched on: nothing of the others goes to the TV's home screen. */
    suspend fun sourcesForProfile(profileId: Long): List<tv.own.owntv.core.database.entity.SourceEntity> =
        switchedOnSources(settings, sourceDao, profileId).first()

    suspend fun sourceIdsForProfile(profileId: Long): Set<Long> = sourcesForProfile(profileId).map { it.id }.toSet()

    suspend fun isVisibleToProfile(profileId: Long, sourceId: Long): Boolean =
        sourceIdsForProfile(profileId).contains(sourceId)

    /** Section-aware visibility: Off sections stay out of Watch Next / launcher surfaces. */
    suspend fun isVisibleToProfile(profileId: Long, sourceId: Long, section: MediaType): Boolean {
        val source = sourcesForProfile(profileId).firstOrNull { it.id == sourceId } ?: return false
        return when (section) {
            MediaType.LIVE -> source.syncLive
            MediaType.MOVIE -> source.syncMovies
            MediaType.SERIES, MediaType.EPISODE -> source.syncSeries
        }
    }

    suspend fun isCategoryVisibleToProfile(profileId: Long, categoryId: Long?): Boolean =
        tv.own.owntv.core.content.AdultCategoryClassifier.allows(profileId, categoryId, profileDao, categoryDao)

    /** Whether the user hid the whole group: its titles leave the TV's home screen as they leave the app. */
    suspend fun isCategoryHiddenByUser(categoryId: Long?, customizations: SectionCustomizations): Boolean {
        if (categoryId == null || customizations.hiddenCategories.isEmpty()) return false
        val category = categoryDao.getById(categoryId) ?: return false
        return CustomizeKeys.category(category) in customizations.hiddenCategories
    }

    /**
     * The one-shot query, not `episodesBySeries(...).first()`. Both run the same SQL with the same
     * ORDER BY, but the Flow form registers an invalidation observer, waits for the first emission and
     * tears the observer down again — per series, every time. Home builds this for every show with
     * saved progress, so that setup cost was paid repeatedly on the launch path for a value nobody
     * observes afterwards.
     */
    suspend fun orderedEpisodes(seriesId: Long): List<EpisodeEntity> =
        seriesDao.episodesBySeriesOnce(seriesId).sortedWith(tv.own.owntv.core.content.EpisodeOrder.episodes)

    fun movieStableKey(movie: MovieEntity): String =
        "movie:${movie.sourceId}:${movie.remoteId ?: movie.name}"

    fun episodeStableKey(show: SeriesEntity, episode: EpisodeEntity): String =
        "episode:${show.sourceId}:${show.remoteId ?: show.name}:${episode.remoteId ?: "${episode.seasonNumber}-${episode.episodeNumber}"}"

    fun liveStableKeyString(channel: ChannelEntity): String =
        "live:${channel.sourceId}:${channel.remoteId ?: channel.name}"

    /** The launcher row an item goes to: the same number the row is stored under. */
    fun rowOf(item: LauncherContinuationItem): Pair<MediaType, Long> {
        val type = if (item.kind == LauncherContinuationKind.EPISODE) MediaType.EPISODE else MediaType.MOVIE
        return type to stableHash64(item.stableKey)
    }

    fun movieStableKeyHash(movie: MovieEntity): Long = stableHash64(movieStableKey(movie))

    fun episodeStableKeyHash(show: SeriesEntity, episode: EpisodeEntity): Long =
        stableHash64(episodeStableKey(show, episode))

    fun liveStableKey(channel: ChannelEntity): Long = stableHash64(liveStableKeyString(channel))

    fun eligibleForWatchNext(positionMs: Long, durationMs: Long): Boolean =
        positionMs >= WATCH_NEXT_MIN_POSITION_MS && durationMs > 0 && !isCompleted(positionMs, durationMs)

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= (durationMs * WATCH_NEXT_COMPLETE_FRACTION).toLong()

    fun isCompleted(progress: PlaybackProgressEntity): Boolean =
        isCompleted(progress.positionMs, progress.durationMs)

    private fun movieItem(movie: MovieEntity, progress: PlaybackProgressEntity): LauncherContinuationItem {
        val durationMs = progress.durationMs.takeIf { it > 0 } ?: movie.durationSecs?.times(1000L) ?: 0L
        return LauncherContinuationItem(
            kind = LauncherContinuationKind.MOVIE,
            sourceItemId = movie.id,
            targetItemId = movie.id,
            stableKey = movieStableKey(movie),
            title = movie.name,
            subtitle = movie.year?.toString(),
            posterUrl = movie.posterUrl,
            playbackUri = LauncherDeepLink.Movie(
                sourceId = movie.sourceId,
                remoteId = movie.remoteId,
                name = movie.name,
                itemId = movie.id,
            ).toUri(),
            lastEngagementAt = progress.updatedAt,
            durationMs = durationMs,
            positionMs = progress.positionMs,
            watchNextType = LauncherWatchNextType.CONTINUE,
            year = movie.year,
        )
    }

    private fun episodeItem(
        show: SeriesEntity,
        episode: EpisodeEntity,
        progress: PlaybackProgressEntity,
        episodes: List<EpisodeEntity>,
        currentIndex: Int,
        complete: Boolean,
    ): LauncherContinuationItem {
        val target = if (complete && currentIndex >= 0) episodes.getOrNull(currentIndex + 1) else episode
        val watchNextType = if (complete && target != null && target.id != episode.id) LauncherWatchNextType.NEXT else LauncherWatchNextType.CONTINUE
        val sourceEpisode = episode
        val targetEpisode = target ?: episode
        val durationMs = if (complete && target != null && target.id != episode.id) {
            target.durationSecs?.times(1000L) ?: progress.durationMs
        } else {
            progress.durationMs.takeIf { it > 0 } ?: episode.durationSecs?.times(1000L) ?: 0L
        }
        val positionMs = if (watchNextType == LauncherWatchNextType.NEXT) 0L else progress.positionMs
        return LauncherContinuationItem(
            kind = LauncherContinuationKind.EPISODE,
            sourceItemId = sourceEpisode.id,
            targetItemId = targetEpisode.id,
            stableKey = episodeStableKey(show, sourceEpisode),
            title = targetEpisode.name.ifBlank { show.name },
            // Subtitle is rendered by TvHomeRepository with the active Android locale. Keep the
            // planner's result semantic so this data layer never bakes English UI copy into a row.
            subtitle = null,
            posterUrl = show.posterUrl,
            playbackUri = LauncherDeepLink.Episode(
                seriesSourceId = show.sourceId,
                seriesRemoteId = show.remoteId,
                seriesName = show.name,
                episodeRemoteId = targetEpisode.remoteId,
                season = targetEpisode.seasonNumber,
                episode = targetEpisode.episodeNumber,
                seriesItemId = show.id,
                episodeItemId = targetEpisode.id,
            ).toUri(),
            lastEngagementAt = progress.updatedAt,
            durationMs = durationMs,
            positionMs = positionMs,
            watchNextType = watchNextType,
            containerTitle = show.name,
            seasonNumber = targetEpisode.seasonNumber,
            episodeNumber = targetEpisode.episodeNumber,
        )
    }

    private fun stableHash64(value: String): Long = ByteBuffer.wrap(sha256Bytes(value)).long

    private fun sha256Bytes(value: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
}
