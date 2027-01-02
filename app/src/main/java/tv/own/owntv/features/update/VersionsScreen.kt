package tv.own.owntv.features.update

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Date
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.update.AppRelease
import tv.own.owntv.core.update.ReleaseAge
import tv.own.owntv.core.update.ReleaseArchive
import tv.own.owntv.core.update.ReleaseList
import tv.own.owntv.features.settings.BackupPasswordDialog
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageFullPage
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.features.settings.StageSettingsNote
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.theme.mpx

private const val PLAN_STEPS = 5

/** Settings › App › Versions: every release to go back to (or forward), and for an older one the way there. */
@Suppress("FunctionNaming")
@Composable
fun VersionsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: VersionsViewModel = koinViewModel()
    var chosen by remember { mutableStateOf<AppRelease?>(null) }
    var updating by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    var last by remember { mutableStateOf<String?>(null) }
    val release = chosen
    if (release == null) {
        val place = remember(last) { VersionListPlace(list, last) }
        VersionList(vm, place, onBack, modifier) { picked ->
            last = picked.version
            when (ReleaseList.ageOf(picked.version, vm.installed)) {
                ReleaseAge.OLDER -> { vm.choose(picked); chosen = picked }
                ReleaseAge.NEWER -> { vm.offerUpdate(picked); updating = true }
                ReleaseAge.INSTALLED -> Unit
            }
        }
    } else {
        GoBackPage(vm, release, onBack = { chosen = null }, modifier = modifier)
    }
    if (updating) UpdateDialog(onDismiss = { updating = false })
}

/** Where the list was left: Back from a version lands on that version again; [focus] is where the page puts it. */
private class VersionListPlace(
    val state: LazyListState,
    val last: String?,
    val focus: FocusRequester = FocusRequester(),
)

@Suppress("FunctionNaming")
@Composable
private fun VersionList(
    vm: VersionsViewModel,
    place: VersionListPlace,
    onBack: () -> Unit,
    modifier: Modifier,
    onPick: (AppRelease) -> Unit,
) {
    val answer by vm.releases.collectAsStateWithLifecycle()
    val releases = answer?.getOrNull().orEmpty()
    val rowsFocus = place.focus
    LaunchedEffect(answer) {
        withFrameNanos { }
        runCatching { rowsFocus.requestFocus() }
    }
    val rows: @Composable (Modifier) -> Unit = { pos -> VersionRows(releases, vm.installed, place, pos, onPick) }
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_app)),
        title = stringResource(R.string.versions_title),
        count = if (releases.isEmpty()) "" else releases.size.toString(),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
        list = if (releases.isEmpty()) null else rows,
    ) {
        if (answer == null) {
            StageSettingsNote(stringResource(R.string.settings_loading), null)
        } else {
            StageSettingRow(
                OwnTVIcon.REFRESH, stringResource(R.string.versions_failed), null,
                SettingValue.Action(stringResource(R.string.update_try_again)), onClick = vm::load,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VersionRows(
    releases: List<AppRelease>,
    installed: String,
    place: VersionListPlace,
    modifier: Modifier,
    onPick: (AppRelease) -> Unit,
) {
    val dates = DateFormat.getMediumDateFormat(LocalContext.current)
    val here = stringResource(R.string.versions_installed)
    ListColumn(
        (if (place.last == null) modifier.focusRequester(place.focus) else modifier).focusGroup(),
        state = place.state,
        verticalArrangement = Arrangement.spacedBy(6.mpx),
        contentPadding = PaddingValues(bottom = ListFoot),
    ) {
        items(releases, key = { it.version }) { release ->
            val current = ReleaseList.ageOf(release.version, installed) == ReleaseAge.INSTALLED
            val day = dates.format(Date(release.publishedAtMs))
            StageSettingRow(
                OwnTVIcon.HISTORY, release.version, null,
                if (current) SettingValue.Action(here) else SettingValue.Opens(day),
                onClick = { onPick(release) },
                modifier = if (release.version == place.last) Modifier.focusRequester(place.focus) else Modifier,
            )
        }
    }
}

internal fun fileOf(step: SaveStep): String? = (step as? SaveStep.Done)?.file

/** The steps to an older version: two files saved, the app removed, the older one installed by hand and set up. */
@Suppress("FunctionNaming")
@Composable
private fun GoBackPage(vm: VersionsViewModel, release: AppRelease, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val plan by vm.plan.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rowsFocus.requestFocus() }
    }
    val removeFocus = remember { FocusRequester() }
    // Both files are safe: the cursor goes on to the next step.
    LaunchedEffect(plan.mayRemove) {
        if (plan.mayRemove) runCatching { removeFocus.requestFocus() }
    }
    val allowed = rememberStoragePermission(vm::canWrite)
    StageFullPage(
        parents = listOf(stringResource(R.string.versions_title)),
        title = release.version,
        count = pluralStringResource(R.plurals.settings_setting_count, PLAN_STEPS, PLAN_STEPS),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
        settingsRoot = false,
    ) {
        StageSettingsNote(stringResource(R.string.versions_why), stringResource(R.string.versions_why_desc))
        StageSettingRow(
            OwnTVIcon.BACKUP, stringResource(R.string.versions_backup), backupLine(plan), null,
            onClick = { allowed { asking = true } },
        )
        StageSettingRow(
            OwnTVIcon.DOWNLOADS, stringResource(R.string.versions_apk, release.version),
            apkLine(plan.apk, release), null,
            onClick = { allowed { vm.saveApk(release) } },
        )
        StageSettingRow(
            OwnTVIcon.CLOSE, stringResource(R.string.versions_remove),
            stringResource(R.string.versions_remove_desc), null,
            enabled = plan.mayRemove,
            onClick = { if (plan.mayRemove) AppRemoval.ask(context) },
            modifier = Modifier.focusRequester(removeFocus),
        )
        StepsByHand(plan, release, vm.pageOf(release))
    }
    if (asking) {
        BackupPasswordDialog(
            title = stringResource(R.string.settings_backup_encrypt_title),
            message = stringResource(R.string.settings_backup_encrypt_message),
            confirmLabel = stringResource(R.string.settings_backup_encrypt_export),
            skipLabel = stringResource(R.string.settings_backup_export_unencrypted),
            onConfirm = { asking = false; vm.saveBackup(it, release) },
            onSkip = { asking = false; vm.saveBackup(null, release) },
            onDismiss = { asking = false },
        )
    }
}

/** The rest happens without this app, so it is only told here. Rows and not a note: focus brings them on screen. */
@Suppress("FunctionNaming")
@Composable
private fun StepsByHand(plan: GoBackPlan, release: AppRelease, page: String) {
    StageSettingRow(
        OwnTVIcon.FOLDER, stringResource(R.string.versions_install),
        stringResource(
            R.string.versions_install_desc, fileOf(plan.apk) ?: "v${release.version}.apk", page,
        ),
        null,
        onClick = {},
    )
    StageSettingRow(
        OwnTVIcon.REFRESH, stringResource(R.string.versions_restore),
        withAccess(
            stringResource(R.string.versions_restore_desc, fileOf(plan.backup) ?: VersionsViewModel.BACKUP_NAME),
            release.version,
        ),
        null,
        onClick = {},
    )
}

/** The step, and what to press when that version's own list of files does not show the backup. */
@Composable
internal fun withAccess(line: String, version: String): String {
    val button = accessButton(version) ?: return line
    return "$line ${stringResource(R.string.versions_restore_access, stringResource(button))}"
}

/** Runs what needs the Download folder; Android 9 and older ask the viewer for the storage first. */
@Composable
internal fun rememberStoragePermission(granted: () -> Boolean): (() -> Unit) -> Unit {
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val next = waiting
        waiting = null
        if (ok) next?.invoke()
    }
    return { action ->
        if (granted()) action() else {
            waiting = action
            ask.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

@Composable
internal fun backupLine(plan: GoBackPlan): String = when (val step = plan.backup) {
    SaveStep.Idle -> stringResource(R.string.versions_backup_desc)
    is SaveStep.Working -> stringResource(R.string.settings_loading)
    is SaveStep.Failed -> stringResource(R.string.settings_backup_export_error)
    is SaveStep.Done -> {
        val path = "${VersionsViewModel.DOWNLOAD_FOLDER}/${step.file}"
        val saved = if (plan.withPasswords) {
            stringResource(R.string.settings_backup_saved_to, path)
        } else {
            stringResource(R.string.settings_backup_saved_to_without_passwords, path)
        }
        if (plan.lockedLeftOut) saved + "\n" + stringResource(R.string.versions_profiles_left) else saved
    }
}

@Composable
internal fun apkLine(step: SaveStep, release: AppRelease): String? {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    return when (step) {
        // The size is not known yet for a version read off GitHub's pages.
        SaveStep.Idle ->
            if (release.bytes > 0) stringResource(R.string.versions_apk_desc, size(release.bytes)) else null
        is SaveStep.Working -> stringResource(R.string.update_downloading, step.percent ?: 0)
        is SaveStep.Done -> stringResource(
            R.string.settings_backup_saved_to, "${VersionsViewModel.DOWNLOAD_FOLDER}/${step.file}",
        )
        is SaveStep.Failed -> when (step.problem) {
            ReleaseArchive.Problem.SPACE -> stringResource(R.string.update_not_enough_space, size(step.needed))
            ReleaseArchive.Problem.NETWORK -> stringResource(R.string.update_failed_download)
            ReleaseArchive.Problem.DAMAGED -> stringResource(R.string.update_damaged_download)
            ReleaseArchive.Problem.STORAGE -> stringResource(R.string.versions_storage_failed)
        }
    }
}
