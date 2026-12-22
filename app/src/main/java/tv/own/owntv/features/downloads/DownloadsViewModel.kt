@file:OptIn(ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.downloads

import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.resumePointMs
import tv.own.owntv.core.storage.missingFiles
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.DownloadDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.download.DownloadManager
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.player.enginePinKey
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.OwnTVPlayer

/** Lists the active profile's downloads and plays completed ones from local storage. */
@Suppress("LongParameterList")
class DownloadsViewModel(
    /** Only to check whether finished files are still there. */
    appContext: android.content.Context,
    private val downloadDao: DownloadDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: tv.own.owntv.core.database.dao.CategoryDao,
    private val profileDao: tv.own.owntv.core.database.dao.ProfileDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val downloadManager: DownloadManager,
    val player: OwnTVPlayer,
    private val externalPlayerLauncher: tv.own.owntv.core.player.ExternalPlayerLauncher,
    private val subtitleController: tv.own.owntv.core.subtitles.SubtitleController,
    private val metadata: tv.own.owntv.core.metadata.MetadataRepository,
    private val progressDao: ProgressDao,
    tracker: tv.own.owntv.core.download.DownloadActivityTracker,
) : ViewModel() {

    /** What playing does to a running download on a one-stream playlist (the Downloads screen's tool). */
    val downloadWatchChoice: StateFlow<SettingsRepository.DownloadWatchChoice> = settings.downloadWatchChoice
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsRepository.DownloadWatchChoice.ASK)

    fun setDownloadWatchChoice(choice: SettingsRepository.DownloadWatchChoice) {
        viewModelScope.launch { settings.setDownloadWatchChoice(choice) }
    }

    /** The one transfer running now, with its speed, for the focused row's "12.4 MB/s · 3 min left". */
    val active: StateFlow<tv.own.owntv.core.download.DownloadActivityTracker.ActiveDownload?> = tracker.active

    /**
     * The profile's downloads, minus rows whose movie/series the user has hidden — a hidden title
     * disappears everywhere, Downloads included. The file stays on disk and the row reappears on
     * unhide (Settings → Customize). Downloads whose source item no longer exists (deleted
     * playlist / re-sync id churn) are kept — they can't be resolved to a hide key.
     */
    val downloads: StateFlow<List<DownloadEntity>> = settings.activeProfileId
        .flatMapLatest { pid ->
            if (pid < 0) {
                flowOf(emptyList())
            } else {
                // The list comes anew twice a second while a file loads; what hides a title does not change with it.
                var rules: Any? = null
                val answers = HashMap<Long, Boolean>()
                combine(
                downloadDao.observeForProfile(pid),
                customize.observe(pid, MediaType.MOVIE),
                customize.observe(pid, MediaType.SERIES),
                profileDao.observeById(pid),
            ) { list, custMovie, custSeries, profile ->
                // Adult ones stay out for a kids profile, and for any profile while the adult lock is closed.
                val hideAdult = AdultCategoryClassifier.hidesAdult(profile?.isKids == true)
                if (custMovie.hiddenItems.isEmpty() && custSeries.hiddenItems.isEmpty() && !hideAdult) list
                else {
                    val now = Triple(custMovie, custSeries, hideAdult)
                    if (rules != now) { rules = now; answers.clear() }
                    list.filterNot { d ->
                        // One whose title is gone is asked again: a refresh may bring it back.
                        answers[d.id]
                            ?: isHidden(d, custMovie, custSeries, hideAdult)?.also { answers[d.id] = it }
                            ?: hideAdult
                    }
                }
                }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Null when the playlist no longer has the title. */
    private suspend fun isHidden(
        d: DownloadEntity,
        custMovie: SectionCustomizations,
        custSeries: SectionCustomizations,
        isKidsProfile: Boolean,
    ): Boolean? = when (d.mediaType) {
        MediaType.MOVIE -> movieDao.getById(d.itemId)?.let { movie ->
            CustomizeKeys.movie(movie) in custMovie.hiddenItems ||
                (isKidsProfile && AdultCategoryClassifier.isAdult(categoryName(movie.categoryId)))
        }
        MediaType.EPISODE -> seriesDao.getEpisodeById(d.itemId)
            ?.let { ep -> seriesDao.getSeriesById(ep.seriesId) }
            ?.let { series ->
                CustomizeKeys.series(series) in custSeries.hiddenItems ||
                    (isKidsProfile && AdultCategoryClassifier.isAdult(categoryName(series.categoryId)))
            }
        else -> false
    }

    /**
     * What a row shows besides the stored title: the show's name for an episode, 16:9 art, and the
     * parts of "2026 · 1 h 38 min · 1080p" / "Season 1 · Episode 3". Looked up once per download —
     * the list re-emits on every progress tick — and absent for a title its playlist no longer has.
     */
    /** Paths of finished downloads whose file is gone (drive formatted, swapped or unplugged). */
    val missingFiles: StateFlow<Set<String>> = downloads
        .map { rows -> rows// A paused or failed one has a partial file that can go missing too (a formatted stick).
        .filter { it.status == tv.own.owntv.core.model.DownloadStatus.COMPLETED || (it.status in RESUMABLE && it.downloadedBytes > 0) }.map { it.filePath } }
        .missingFiles(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val details: StateFlow<Map<Long, DownloadDetails>> = run {
        val cache = HashMap<Long, DownloadDetails?>()
        downloads.mapLatest { list ->
            list.mapNotNull { d ->
                val found = if (cache.containsKey(d.id)) cache[d.id] else lookUp(d).also { cache[d.id] = it }
                found?.let { d.id to it }
            }.toMap()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    }

    private suspend fun lookUp(d: DownloadEntity): DownloadDetails? = when (d.mediaType) {
        MediaType.MOVIE -> movieDao.getById(d.itemId)?.let { m ->
            DownloadDetails(
                title = m.name, artUrl = m.backdropUrl ?: m.posterUrl, year = m.year ?: m.parsedYear, runtimeSecs = m.durationSecs,
                quality = tv.own.owntv.features.shell.components.cinematicQualityBadges(m.qualityRank, null).firstOrNull(),
            )
        }
        MediaType.EPISODE -> seriesDao.getEpisodeById(d.itemId)?.let { ep ->
            val show = seriesDao.getSeriesById(ep.seriesId)
            DownloadDetails(
                title = show?.name ?: d.title, artUrl = show?.backdropUrl ?: show?.posterUrl ?: d.posterUrl,
                runtimeSecs = ep.durationSecs, season = ep.seasonNumber, episode = ep.episodeNumber,
            )
        }
        else -> null
    }

    /**
     * Free and total space on the volume the downloads are written to.
     *
     * Keyed on the download **root** as well as on the list, and the root is the one that matters:
     * keyed on the list alone, changing the folder left the bar showing the old volume's numbers
     * until the app was restarted — and on a screen with no downloads yet, the list never changes at
     * all, so it never refreshed. Found on the television the first time the folder was pointed at a
     * USB stick.
     */
    val storage: StateFlow<tv.own.owntv.core.download.DownloadStorageInfo?> =
        combine(downloads, settings.downloadRoot) { _, _ -> Unit }
            .mapLatest { downloadManager.storageInfo() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Where downloads are written. This preference sits on the gear
     * beside this screen's title — it is the one thing on the screen it is about.
     */
    val downloadRoot: StateFlow<String> = settings.downloadRoot
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    fun setDownloadRoot(path: String) {
        viewModelScope.launch { settings.setDownloadRoot(path) }
    }

    private val _lastPlayedId = MutableStateFlow<Long?>(null)
    val lastPlayedId: StateFlow<Long?> = _lastPlayedId.asStateFlow()

    /** "External player" for downloadable content — the screen must NOT open the fullscreen in-app player
     *  when on (mounting it spins up an mpv instance even though play() branched to the external app).
     *  The list mixes movies and episodes, and each follows its own section: the types played externally. */
    val externalTypes: StateFlow<Set<MediaType>> =
        combine(
            settings.externalPlayerFor(MediaType.MOVIE),
            settings.externalPlayerFor(MediaType.EPISODE),
        ) { film, episode ->
            buildSet {
                if (film) add(MediaType.MOVIE)
                if (episode) add(MediaType.EPISODE)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Always play this download in an external player, regardless of the global toggle. */
    fun playExternal(download: DownloadEntity) {
        val path = download.filePath ?: return
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            if (!isDownloadAllowed(download, pid)) return@launch
            _lastPlayedId.value = download.id
            externalPlayerLauncher.launch(path, download.title)
        }
    }

    /** Play a completed download from its local file. */
    fun play(download: DownloadEntity) {
        val path = download.filePath ?: return
        _lastPlayedId.value = download.id
        viewModelScope.launch {
            // External player (global toggle): share the downloaded file with an external app via its
            // FileProvider URI. Otherwise play it in the built-in player.
            val pid = settings.activeProfileId.first()
            if (!isDownloadAllowed(download, pid)) return@launch
            if (settings.externalPlayerFor(download.mediaType).first()) {
                externalPlayerLauncher.launch(path, download.title)
                return@launch
            }
            val item = catalogItem(download)
            val saved = item?.let { progressDao.get(pid, download.mediaType, download.itemId) }
            val fromStart = settings.resumeMode.first() == SettingsRepository.ResumeMode.NEVER
            val from = if (fromStart) 0L else saved.resumePointMs()
            // The film's own key, not the file's path: what was chosen for it while streaming holds here too.
            player.play(path, title = download.title, isLive = false, startPositionMs = from, contentKey = item?.key)
            keepProgress(pid, download, path, known = item != null)
            setSubtitleContext(download, path)
        }
    }

    /** What the player keys a download's film or episode by; null when its playlist no longer has it. */
    private suspend fun catalogItem(download: DownloadEntity): CatalogItem? = when (download.mediaType) {
        MediaType.MOVIE -> movieDao.getById(download.itemId)
            ?.let { CatalogItem(enginePinKey(it.sourceId, "MOVIE", it.remoteId)) }
        MediaType.EPISODE -> seriesDao.getEpisodeById(download.itemId)?.let { ep ->
            seriesDao.getSeriesById(ep.seriesId)?.let { CatalogItem(enginePinKey(it.sourceId, "EPISODE", ep.remoteId)) }
        }
        else -> null
    }

    private class CatalogItem(val key: String?)

    private var progressJob: Job? = null

    /**
     * Saves how far the downloaded copy was watched, as streaming the same title does: "Continue watching"
     * and the ✓ do not care which copy it was. The last position seen is written when the player moves on.
     */
    private fun keepProgress(pid: Long, download: DownloadEntity, path: String, known: Boolean) {
        progressJob?.cancel()
        if (!known || pid < 0) return
        progressJob = viewModelScope.launch {
            var seen = 0L to 0L
            var written = seen
            var ticks = 0
            var opened = false
            try {
                while (opened || ticks < OPEN_WAIT_TICKS) {
                    delay(PROGRESS_TICK_MS)
                    ticks++
                    val playing = player.currentMediaUrl == path
                    if (opened && !playing) break
                    opened = playing
                    val at = player.position.value to player.duration.value
                    if (playing && at.first > 0 && at.second > 0) seen = at
                    if (ticks % SAVE_EVERY_TICKS == 0 && seen != written) {
                        saveProgress(pid, download, seen)
                        written = seen
                    }
                }
            } finally {
                if (seen != written) withContext(NonCancellable) { saveProgress(pid, download, seen) }
            }
        }
    }

    private suspend fun saveProgress(pid: Long, download: DownloadEntity, at: Pair<Long, Long>) {
        // The position belongs to the profile that started playback.
        if (settings.activeProfileId.first() != pid) return
        runCatching {
            progressDao.save(
                PlaybackProgressEntity(
                    profileId = pid, mediaType = download.mediaType, itemId = download.itemId,
                    positionMs = at.first, durationMs = at.second,
                ),
            )
        }
    }

    /**
     * Downloaded movies/episodes get the same external-subtitle experience as streams:
     * previously downloaded subs re-list offline, local files attach, and a new search —
     * when online — carries the optional moviehash enhancer via [localPath]. Best-effort: a download
     * whose source item was deleted just plays without a subtitle context, as before.
     */
    private suspend fun isDownloadAllowed(download: DownloadEntity, profileId: Long): Boolean = when (download.mediaType) {
        MediaType.MOVIE -> movieDao.getById(download.itemId)?.let {
            AdultCategoryClassifier.allows(profileId, it.categoryId, profileDao, categoryDao)
        } ?: (profileDao.getById(profileId)?.let { !it.isKids } ?: false)
        MediaType.EPISODE -> seriesDao.getEpisodeById(download.itemId)
            ?.let { seriesDao.getSeriesById(it.seriesId) }
            ?.let { AdultCategoryClassifier.allows(profileId, it.categoryId, profileDao, categoryDao) }
            ?: (profileDao.getById(profileId)?.let { !it.isKids } ?: false)
        else -> true
    }

    private suspend fun setSubtitleContext(download: DownloadEntity, localPath: String) {
        val pid = settings.activeProfileId.first()
        runCatching {
            when (download.mediaType) {
                MediaType.MOVIE -> movieDao.getById(download.itemId)?.let { movie ->
                    // First without the network: the subtitles saved for it are attached as the file opens.
                    subtitleController.setMovie(pid, movie, null, localFilePath = localPath)
                    val tmdbId = runCatching { metadata.resolveMovie(movie)?.tmdbId?.toLong() }.getOrNull()
                    if (tmdbId != null) subtitleController.nameMovie(movie, tmdbId)
                } ?: subtitleController.clear()
                MediaType.EPISODE -> {
                    val ep = seriesDao.getEpisodeById(download.itemId)
                    val show = ep?.let { seriesDao.getSeriesById(it.seriesId) }
                    if (ep != null && show != null) {
                        subtitleController.setEpisode(pid, show, ep, null, localFilePath = localPath)
                        val parentTmdbId = runCatching { metadata.resolveSeries(show)?.tmdbId?.toLong() }.getOrNull()
                        if (parentTmdbId != null) subtitleController.nameEpisode(show, ep, parentTmdbId)
                    } else subtitleController.clear()
                }
                else -> subtitleController.clear()
            }
        }
    }

    fun retry(download: DownloadEntity) = downloadManager.retry(download)
    fun pause(download: DownloadEntity) = downloadManager.pause(download)
    fun resume(download: DownloadEntity) = downloadManager.resume(download)
    fun delete(download: DownloadEntity) = downloadManager.delete(download)

    private suspend fun categoryName(id: Long?): String? = id?.let { categoryDao.getById(it)?.name }

    private companion object {
        const val PROGRESS_TICK_MS = 1_000L

        /** How long the player may take to switch to the file before the watching is not followed. */
        const val OPEN_WAIT_TICKS = 15
        const val SAVE_EVERY_TICKS = 10
    }
}

/** See [DownloadsViewModel.details]. */
data class DownloadDetails(
    val title: String,
    val artUrl: String?,
    val year: Int? = null,
    val runtimeSecs: Int? = null,
    val quality: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
)

/** Stopped downloads that keep a partial file on the drive. */
private val RESUMABLE = setOf(tv.own.owntv.core.model.DownloadStatus.PAUSED, tv.own.owntv.core.model.DownloadStatus.FAILED)
