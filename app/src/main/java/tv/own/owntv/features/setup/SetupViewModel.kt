package tv.own.owntv.features.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.sync.SyncScopeChoice
import tv.own.owntv.core.sync.notLoaded
import java.io.File

/**
 * Drives onboarding for a profile (first-run and "add profile"): create the profile, then add content
 * (new source, link an existing unlocked profile's playlists, restore a backup, or skip). The new
 * profile is only made active on [finish], so the wizard stays put until the user completes it.
 *
 * The import sequence itself is core's [SourceImporter], shared with the mobile app; this holds the
 * three things that are the television's own — the LAN companion server, the semi-auto EPG prompt,
 * and the job whose lifetime "Run in background" depends on.
 */
class SetupViewModel(
    private val importer: SourceImporter,
    private val epgRepository: tv.own.owntv.core.repository.EpgRepository,
    private val epgSourceStore: tv.own.owntv.core.epg.EpgSourceStore,
    private val companion: tv.own.owntv.core.companion.CompanionController,
    /** A restore runs here, not in [viewModelScope]: Back while it runs leaves the app, and a restore
     *  cancelled half way leaves a profile with some of its data and none of the rest. */
    private val appScope: kotlinx.coroutines.CoroutineScope,
    private val profiles: tv.own.owntv.core.profile.ProfileManager,
    private val profileDao: tv.own.owntv.core.database.dao.ProfileDao,
    context: android.content.Context,
) : ViewModel() {

    /** The profile this onboarding created and has not finished yet: removed if the wizard is left. */
    private val pending = context.getSharedPreferences(PENDING_PREFS, android.content.Context.MODE_PRIVATE)

    init {
        // A wizard left half way last time (Back out of the app, the TV switched off) leaves no profile.
        dropPendingProfile(earlierRun = true)
    }

    private fun dropPendingProfile(earlierRun: Boolean = false) {
        val id = pending.getLong(PENDING_ID, -1L)
        if (id < 0L) return
        pending.edit().remove(PENDING_ID).apply()
        appScope.launch {
            // One left by an earlier run of the app may have been used since, from the list of profiles.
            if (earlierRun) runCatching { profiles.deleteIfUnused(id) }
            else profileDao.getById(id)?.let { runCatching { profiles.delete(it) } }
            // The only profile cannot be deleted: it goes when the wizard makes another, if still empty by then.
            if (profileDao.getById(id) != null) pending.edit().putLong(LEFT_ID, id).apply()
        }
    }

    /** Left without finishing (Cancel, Back out): the half-made profile goes too. */
    override fun onCleared() {
        dropPendingProfile()
        super.onCleared()
    }

    // ---- Remote (companion) add-source: a LAN web form fills the Add Source screen from another device. ----
    /** Server lifecycle (Idle / Starting / Listening with PIN+QR / Failed) for the Remote screen. */
    val remoteState get() = companion.state

    /** Live submission stream — the Remote screen collects it to hand off to the Manual form. */
    val remotePayloads get() = companion.payloads

    /** Retained last submission, so the Manual form pre-fills even after the Remote screen left. */
    val remotePayload get() = companion.lastPayload

    fun startRemoteListener(port: Int) = companion.start(port)
    fun stopRemoteListener() = companion.stop()
    fun consumeRemotePayload() = companion.consumePayload()

    // ---- Remote restore: another device uploads a backup JSON to the TV over the LAN companion server. ----
    /** Uploaded backup files — the remote-restore screen collects this and hands each to [importBackup]. */
    val remoteBackups get() = companion.backups

    fun startRemoteRestore(port: Int) = companion.startForBackupRestore(port)
    fun stopRemoteRestore() = companion.stop()

    /** The profiles there are already: a new one is offered a name and an avatar none of them has. */
    val profileList: StateFlow<List<tv.own.owntv.core.database.entity.ProfileEntity>> = profileDao.observeAll()
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())

    val state: StateFlow<SourceImporter.ImportState> = importer.state
    val progress = importer.progress

    // Semi-auto EPG: after the first playlist imports, offer a one-tap guide sync (with a live count) if it
    // has a guide feed.
    private var pendingEpgSource: SourceEntity? = null
    private val _epgSync = MutableStateFlow<tv.own.owntv.features.settings.EpgSyncUi>(tv.own.owntv.features.settings.EpgSyncUi.Hidden)
    val epgSync: StateFlow<tv.own.owntv.features.settings.EpgSyncUi> = _epgSync.asStateFlow()

    private var importJob: Job? = null
    private var lastImport: (suspend () -> Unit)? = null

    /** The playlist whose server's certificate was refused, added all the same. */
    fun importTrusting() {
        lastImport?.let { runImport(trusting = true, it) }
    }

    /** The sections that did not load, once more. */
    fun loadTheRest() = runImport { importer.loadTheRest() }

    /** The guide download whose progress the wizard shows; one gone on in the background is no longer it. */
    private var shownGuideRun = 0

    fun syncPendingEpg() {
        val src = pendingEpgSource ?: return
        val run = ++shownGuideRun
        viewModelScope.launch {
            tv.own.owntv.features.settings.runSemiAutoEpgSync(src, epgRepository, epgSourceStore) {
                if (run == shownGuideRun) _epgSync.value = it
            }
        }
    }

    private fun askForGuide(source: SourceEntity) {
        _epgSync.value = tv.own.owntv.features.settings.EpgSyncUi.Ask(source.name)
    }

    /** On from the last page: to the guide first, when it waited for a section that did not load. */
    fun goOn(onDone: (Long?) -> Unit) {
        val waiting = pendingEpgSource?.takeIf { _epgSync.value is tv.own.owntv.features.settings.EpgSyncUi.Hidden }
        if (waiting != null) askForGuide(waiting) else finish(onDone)
    }

    fun dismissPendingEpg() { pendingEpgSource = null; _epgSync.value = tv.own.owntv.features.settings.EpgSyncUi.Hidden }

    /**
     * "Run in background" for the semi-auto EPG sync: enter the app now while the guide keeps
     * downloading. The sync launched by [syncPendingEpg] runs in this activity-scoped [viewModelScope],
     * so it survives leaving the wizard — exactly like the playlist [continueInBackground]. We only
     * finish onboarding; the in-flight job is deliberately not cancelled.
     */
    fun syncEpgInBackground(onDone: (Long?) -> Unit = {}) {
        // Its window goes with the wizard: the next one ("Add a profile") opened under this download's progress.
        shownGuideRun++
        dismissPendingEpg()
        finish(onDone)
    }

    private var creatingProfile = false

    /**
     * Creates the profile (not active yet); the rest of onboarding attaches content to it. [picture],
     * when one was chosen, is stored once the profile has an id to store it under.
     */
    fun createProfile(name: String, avatarId: Int, isKids: Boolean, pin: String?, picture: File?, onCreated: (Long) -> Unit = {}) {
        // A second OK while the first profile is being made would make another.
        if (creatingProfile) return
        creatingProfile = true
        viewModelScope.launch {
            val id = try { importer.createProfile(name, avatarId, isKids, pin) } finally { creatingProfile = false }
            // One left from a wizard that was cut short could not go while it was the only profile.
            val left = pending.getLong(LEFT_ID, -1L)
            pending.edit().putLong(PENDING_ID, id).remove(LEFT_ID).apply()
            if (left >= 0L && left != id) runCatching { profiles.deleteIfUnused(left) }
            if (picture != null) profileDao.getById(id)?.let { profiles.setCustomAvatar(it, picture) }
            onCreated(id)
        }
    }

    fun startXtream(
        name: String,
        server: String,
        username: String,
        password: String,
        userAgent: String = "",
        epgUrl: String = "",
        autoRefresh: PlaylistRefresh = PlaylistRefresh.OFF,
        live: SyncScopeChoice = SyncScopeChoice.Now,
        movies: SyncScopeChoice = SyncScopeChoice.Now,
        series: SyncScopeChoice = SyncScopeChoice.Now,
        preferHls: Boolean = false,
        httpReferer: String = "",
    ) = runImport {
        importer.xtream(name, server, username, password, userAgent, epgUrl, autoRefresh, live, movies, series, preferHls, httpReferer = httpReferer)
    }

    fun startStalker(
        name: String,
        portalUrl: String,
        mac: String,
        serialNumber: String = "",
        deviceId: String = "",
        deviceId2: String = "",
        signature: String = "",
        userAgent: String = "",
        autoRefresh: PlaylistRefresh = PlaylistRefresh.OFF,
        live: SyncScopeChoice = SyncScopeChoice.Now,
        movies: SyncScopeChoice = SyncScopeChoice.Later,
        series: SyncScopeChoice = SyncScopeChoice.Later,
        httpReferer: String = "",
        login: String = "",
        password: String = "",
    ) = runImport {
        importer.stalker(
            name, portalUrl, mac, serialNumber, deviceId, deviceId2, signature, userAgent,
            autoRefresh, live, movies, series, httpReferer = httpReferer, login = login, password = password,
        )
    }

    fun startM3u(
        name: String,
        url: String,
        userAgent: String = "",
        epgUrl: String = "",
        autoRefresh: PlaylistRefresh = PlaylistRefresh.OFF,
        httpReferer: String = "",
        content: tv.own.owntv.core.sync.M3uContent = tv.own.owntv.core.sync.M3uContent.AUTO,
    ) = runImport {
        importer.m3u(name, url, userAgent, epgUrl, autoRefresh, httpReferer = httpReferer, content = content)
    }

    /**
     * Runs one import in the activity-scoped [viewModelScope] so "Run in background" can walk away
     * from it, then raises the semi-auto EPG prompt if the playlist that just landed has a guide feed.
     */
    private fun runImport(trusting: Boolean = false, block: suspend () -> Unit) {
        lastImport = block
        pendingEpgSource = null
        val previous = importJob
        previous?.cancel()
        val job = viewModelScope.launch {
            // "Run in background" was about the import before this one. It is let go first: its playlist is
            // kept only while the mark is still there.
            if (importer.backgroundHandoff) {
                previous?.join()
                importer.backgroundHandoff = false
            }
            importer.trustsServer = trusting
            block()
            val done = importer.state.value as? SourceImporter.ImportState.Success ?: return@launch
            AddSourceDraft.clear()
            val source = done.source ?: return@launch
            if (!importer.backgroundHandoff && epgRepository.guideUrl(source) != null) {
                pendingEpgSource = source
                // The guide ends the wizard on a TV: with a section missing it waits for [goOn], or the page
                // that says so and its Retry would be gone before anyone saw them.
                if (!done.warnings.notLoaded().hasAny) askForGuide(source)
            }
        }
        importJob = job
        job.invokeOnCompletion { if (importJob == job) importJob = null }
    }

    /** Playlists belonging to unlocked (no-PIN) profiles that aren't already on the new profile. */
    suspend fun availableExistingSources(): List<SourceEntity> = importer.availableExistingSources()

    /** Link the chosen existing sources to the new profile, then re-sync each one. */
    fun linkExisting(sourceIds: Set<Long>) = runImport { importer.linkExisting(sourceIds) }

    /**
     * Restore a backup file (merges profiles & sources, then activates one). Encrypted backups first
     * ask for the backup password via [SourceImporter.ImportState.NeedPassword].
     *
     * [sections] is what the user ticked before the restore began, and defaults to all of it — which
     * is what the wizard did unconditionally until it gained a picker of its own. More → Backup &
     * Restore has always asked; the first run, where a restore is most likely, did not.
     */
    fun importBackup(
        file: File,
        onDone: (Long?) -> Unit,
        sections: Set<BackupManager.Section> = BackupManager.Section.entries.toSet(),
        /** Take another device's hardware settings too — see [BackupManager.import]. */
        deviceSettings: Boolean = false,
    ) {
        appScope.launch {
            if (importer.importBackup(file, sections, deviceSettings)) {
                withContext(Dispatchers.Main) { onRestored(onDone) }
            }
        }
    }

    /** Continue an encrypted restore once the user provides (or skips, password = null) the passphrase. */
    fun restoreWithPassword(
        file: File,
        password: String?,
        onDone: (Long?) -> Unit,
        sections: Set<BackupManager.Section> = BackupManager.Section.entries.toSet(),
        deviceSettings: Boolean = false,
    ) {
        appScope.launch {
            if (importer.restoreWithPassword(file, password, sections, deviceSettings)) {
                withContext(Dispatchers.Main) { onRestored(onDone) }
            }
        }
    }

    // A backup may restore several profiles or a PIN-locked active profile. Restoring data is not
    // authenticating a viewer, so let MainActivity require the selected profile's PIN rather than
    // treating the restore as a gate pass.
    private fun onRestored(onDone: (Long?) -> Unit) {
        // The profile made for this wizard is not needed beside the restored ones, unless the backup went into it.
        val made = pending.getLong(PENDING_ID, -1L)
        pending.edit().remove(PENDING_ID).apply()
        if (made >= 0L) appScope.launch { runCatching { profiles.deleteIfUnused(made) } }
        onDone(null)
    }

    fun reset() = importer.reset()

    fun cancelImport() {
        importJob?.cancel()
        importJob = null
        importer.reset()
    }

    /**
     * "Run in background": enter the app now while the import keeps running. This ViewModel is
     * activity-scoped, so the in-flight import survives leaving the wizard — the sync continues
     * exactly as if the user had waited (success still runs ImportFinalizer + the remainder enqueue).
     * Deliberately does NOT cancel: cancelling would delete the half-imported source. The semi-auto
     * EPG prompt is skipped (its dialog lives in the wizard); EPG stays user-initiated from
     * Settings → EPG Sources, matching the app's EPG opt-in policy.
     */
    fun continueInBackground(onDone: (Long?) -> Unit = {}) {
        importer.backgroundHandoff = true
        dismissPendingEpg()
        finish(onDone)
    }

    /** Completes onboarding → makes the new profile active, routing the app into the shell. */
    fun finish(onDone: (Long?) -> Unit = {}) {
        // Finished: the profile is kept.
        pending.edit().remove(PENDING_ID).apply()
        viewModelScope.launch { onDone(importer.finish()) }
    }

    private companion object {
        const val PENDING_PREFS = "setup_pending"
        const val PENDING_ID = "pending_profile_id"

        /** A half-made profile that could not go because it was the only one. */
        const val LEFT_ID = "left_profile_id"
    }
}
