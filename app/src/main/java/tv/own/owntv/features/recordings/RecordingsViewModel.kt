package tv.own.owntv.features.recordings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.player.ExternalPlayerLauncher
import tv.own.owntv.core.recording.RecordingManager
import tv.own.owntv.core.recording.RecordingStorageInfo
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.storage.missingFiles
import tv.own.owntv.player.OwnTVPlayer

/**
 * What has been recorded, what is being recorded, and what never was.
 *
 * Everything here is core's — the same table the phone reads — so this only observes it and offers
 * the four things a recording can be told. Recordings are **not** filtered by the customisation
 * hidden-items list: a recording is a file the user asked for by name, not a
 * catalogue row, and hiding a channel should not make last night's programme disappear.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordingsViewModel(
    /** Only to check whether finished files are still there. */
    appContext: android.content.Context,
    private val settings: SettingsRepository,
    private val recordings: RecordingManager,
    val player: OwnTVPlayer,
    private val externalPlayerLauncher: ExternalPlayerLauncher,
) : ViewModel() {

    /** False until the list was read once: an empty [rows] says nothing before that. */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    val rows: StateFlow<List<RecordingEntity>> = settings.activeProfileId
        .flatMapLatest { pid -> if (pid < 0) flowOf(emptyList()) else recordings.observe(pid) }
        .onEach { _loaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * False when Android will not let the app set exact alarms, so the screen can say that a
     * recording may begin a few minutes late. Read once: revoking the permission stops the app, so
     * the answer cannot change under a running process.
     */
    /** Paths of finished recordings whose file is gone (drive formatted, swapped or unplugged). */
    val missingFiles: StateFlow<Set<String>> = rows
        .map { list -> list.filter { it.status == RecordingStatus.COMPLETED }.map { it.filePath } }
        .missingFiles(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val timersAreExact: Boolean = recordings.timersAreExact()

    /** The row of the list last asked to play, so returning from the player lands back on it. */
    var lastPlayedKey: String? = null

    /** Where recordings are written: "" = the app's own folder. Chosen on the recordings screen itself. */
    val folder: StateFlow<String> = settings.downloadRoot
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    fun setFolder(path: String) {
        viewModelScope.launch { settings.setDownloadRoot(path) }
    }

    /**
     * Free and total space on the volume the recordings go to. Read again when the folder changes as well as
     * the list: keyed on the list alone, a new folder went on showing the old volume's numbers.
     */
    val storage: StateFlow<RecordingStorageInfo?> = combine(rows, settings.downloadRoot) { _, _ -> Unit }
        .mapLatest { recordings.storageInfo() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Play a finished recording from the file on disk.
     *
     * `isLive = false` even though what it holds is live television: the flag describes the *source*,
     * and a file on disk seeks, pauses and ends. Treating it as live would take the scrub bar away
     * from the one recording the user most wants to skip through.
     *
     * A recording that is still running is deliberately not playable here. A `.ts` can be played
     * while it is being written, and offering that from this screen would mean two readers on one
     * growing file and a picture that stops at whatever byte it started from.
     */
    fun play(recording: RecordingEntity, startPositionMs: Long = 0L) {
        if (recording.status != RecordingStatus.COMPLETED) return
        val path = recording.filePath ?: return
        lastPlayedKey = recordingKey(recording.id)
        viewModelScope.launch {
            if (settings.externalPlayerFor(MediaType.LIVE).first()) {
                externalPlayerLauncher.launch(path, recording.title)
                return@launch
            }
            player.play(path, title = recording.title, isLive = false, startPositionMs = startPositionMs)
        }
    }

    /** True when playback should be handed to another app, so the shell does not mount its player. */
    val externalPlayerOn: StateFlow<Boolean> = settings.externalPlayerFor(MediaType.LIVE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Ends a running recording and keeps what it captured — a short recording, not a failure. */
    fun stop(recording: RecordingEntity) = recordings.stop(recording)

    /** Drops a scheduled recording. Nothing on disk is touched, because nothing is there yet. */
    fun cancel(recording: RecordingEntity) = recordings.cancel(recording)

    /** Removes the row **and** the file. The only thing here that deletes anything. */
    fun delete(recording: RecordingEntity) = recordings.delete(recording)

    /**
     * Try a missed or failed recording again — only possible while its window is still open, which
     * for a live programme is rarely. Re-scheduling is the honest action: the engine decides again
     * whether there is a connection for it.
     */
    fun retry(recording: RecordingEntity) {
        viewModelScope.launch { recordings.retry(recording) }
    }
}
