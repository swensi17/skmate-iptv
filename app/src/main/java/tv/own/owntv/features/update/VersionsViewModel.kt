package tv.own.owntv.features.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.update.AppRelease
import tv.own.owntv.core.update.ReleaseArchive
import tv.own.owntv.core.update.UpdateManager

/** One of the two files saved before the app is removed. */
internal sealed interface SaveStep {
    data object Idle : SaveStep

    /** [percent] null where there is nothing to count. */
    data class Working(val percent: Int? = null) : SaveStep

    /** [file] is its name in the TV's Download folder. */
    data class Done(val file: String) : SaveStep

    /** [needed]: the room the file takes, where that is the [problem]. */
    data class Failed(val problem: ReleaseArchive.Problem, val needed: Long = 0L) : SaveStep
}

/** What is saved so far on the way to an older version. */
internal data class GoBackPlan(
    val backup: SaveStep = SaveStep.Idle,
    val apk: SaveStep = SaveStep.Idle,
    /** The version [apk] is about. */
    val version: String? = null,
    val withPasswords: Boolean = false,
    /** Profiles behind a PIN stay out of a backup made without that PIN. */
    val lockedLeftOut: Boolean = false,
) {
    /** The app may be removed only once both files are safe outside of it. */
    val mayRemove: Boolean get() = backup is SaveStep.Done && apk is SaveStep.Done

    /** Another version is looked at: its file is not saved yet, while the backup stays good for any of them. */
    fun towards(other: String): GoBackPlan = if (other == version) this else copy(apk = SaveStep.Idle, version = other)

    /** The file of [of] came further; nothing changes once another version has been chosen. */
    fun withApk(of: String, step: SaveStep): GoBackPlan = if (of == version) copy(apk = step) else this
}

/** Who a backup made without asking for any PIN may hold: the profile in use and the ones without a PIN. */
internal fun openProfiles(all: List<ProfileEntity>, activeId: Long): Set<Long> =
    all.filter { it.id == activeId || it.pinHash == null }.map { it.id }.toSet()

/** Settings › App › Versions: the list of releases, and the two files that make going back to one of them safe. */
internal class VersionsViewModel(
    private val archive: ReleaseArchive,
    private val backup: DownloadsBackup,
    private val profiles: ProfileDao,
    private val settings: SettingsRepository,
    private val updates: UpdateManager,
) : ViewModel() {

    val installed: String get() = archive.installed

    /** Null while it loads. */
    private val _releases = MutableStateFlow<Result<List<AppRelease>>?>(null)
    val releases: StateFlow<Result<List<AppRelease>>?> = _releases.asStateFlow()

    private val _plan = MutableStateFlow(GoBackPlan())
    val plan: StateFlow<GoBackPlan> = _plan.asStateFlow()

    init {
        load()
    }

    fun load() {
        _releases.value = null
        viewModelScope.launch { _releases.value = archive.list() }
    }

    fun pageOf(release: AppRelease): String = archive.pageOf(release)

    private var saving: Job? = null

    fun choose(release: AppRelease) {
        if (_plan.value.version != release.version) saving?.cancel()
        _plan.update { it.towards(release.version) }
    }

    /** A version above the installed one needs none of this: it goes in as an update. */
    fun offerUpdate(release: AppRelease) = updates.offer(release)

    fun canWrite(): Boolean = backup.canWrite()

    /**
     * [password] blank or null: the backup is readable by anyone and leaves the saved passwords out. Once it is safe
     * the file of [next] follows by itself, so one press does both steps.
     */
    fun saveBackup(password: String?, next: AppRelease) {
        if (_plan.value.backup is SaveStep.Working) return
        _plan.update { it.copy(backup = SaveStep.Working()) }
        viewModelScope.launch {
            val all = profiles.getAllOnce()
            val included = openProfiles(all, settings.activeProfileId.first())
            val step = backup.save(password?.takeIf { it.isNotBlank() }, included)
                .fold({ SaveStep.Done(it) }, { SaveStep.Failed(ReleaseArchive.Problem.STORAGE) })
            _plan.update {
                it.copy(
                    backup = step,
                    withPasswords = !password.isNullOrBlank(),
                    lockedLeftOut = included.size < all.size,
                )
            }
            val plan = _plan.value
            if (step is SaveStep.Done && plan.version == next.version && plan.apk !is SaveStep.Done) saveApk(next)
        }
    }

    fun saveApk(release: AppRelease) {
        if (_plan.value.apk is SaveStep.Working) return
        fun show(step: SaveStep) = _plan.update { it.withApk(release.version, step) }
        show(SaveStep.Working(0))
        saving = viewModelScope.launch {
            archive.save(release) { percent -> show(SaveStep.Working(percent)) }
                .fold({ show(SaveStep.Done(it)) }, { show(failed(it)) })
        }
    }

    private fun failed(error: Throwable): SaveStep.Failed = when (error) {
        is ReleaseArchive.SaveException -> SaveStep.Failed(error.problem, error.needed)
        is IOException -> SaveStep.Failed(ReleaseArchive.Problem.NETWORK)
        else -> SaveStep.Failed(ReleaseArchive.Problem.STORAGE)
    }

    companion object {
        const val DOWNLOAD_FOLDER = DownloadsBackup.FOLDER
        const val BACKUP_NAME = DownloadsBackup.NAME
    }
}
