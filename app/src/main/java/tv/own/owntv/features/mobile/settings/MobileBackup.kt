@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileCheckRow
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.start.PinSheet
import tv.own.owntv.features.settings.BackupError
import tv.own.owntv.features.settings.BackupViewModel
import tv.own.owntv.features.settings.DoneKind
import tv.own.owntv.features.settings.sectionLabelRes
import tv.own.owntv.features.update.openProfiles
import tv.own.owntv.features.update.rememberStoragePermission
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.theme.StageColors

/** Settings › Backup: everything into a file of the Download folder, and back from one. */
@Composable
internal fun MobileBackup(onBack: () -> Unit) {
    val vm: BackupViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val choices by vm.profileChoices.collectAsStateWithLifecycle()
    var included by remember { mutableStateOf<Set<Long>?>(null) }
    var choosing by remember { mutableStateOf(false) }
    val allowed = rememberStoragePermission(vm::canSaveToDownloads)
    val pick = rememberBackupPicker(onPick = vm::inspect, onProblem = vm::refuseFile)
    LaunchedEffect(Unit) {
        // What was done on an earlier visit is not news any more.
        if (state is BackupViewModel.State.Done || state is BackupViewModel.State.Error) vm.reset()
        vm.loadProfiles()
    }
    val busy = state == BackupViewModel.State.Working
    MobileFullPage(stringResource(R.string.settings_sources_backup), onBack, widest = RowsWidth) {
        MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MobileCard {
                MobileRow(
                    stringResource(R.string.more_backup_now),
                    {
                        val all = choices
                        if (!busy && all != null) allowed { if (all.profiles.size > 1) choosing = true else included = openProfiles(all.profiles, all.activeId) }
                    },
                    line = stringResource(R.string.versions_backup_desc), icon = OwnTVIcon.BACKUP,
                ) { MobileChevron() }
                MobileRow(
                    stringResource(R.string.settings_backup_restore_action), { if (!busy) pick() },
                    line = stringResource(R.string.settings_backup_pick_file), icon = OwnTVIcon.FOLDER,
                ) { MobileChevron() }
            }
            Column(Modifier.fillMaxWidth().padding(16.dp)) { BackupOutcome(state) }
        }
    }
    val all = choices
    if (choosing && all != null) {
        ProfilesSheet(all, vm::verifyPin, onDone = { included = it }, onDismiss = { choosing = false })
    }
    included?.let { profiles ->
        NewBackupPassword(onDone = { vm.saveToDownloads(it, profiles) }, onDismiss = { included = null })
    }
    RestoreSheets(state, vm)
}

/** The phone's own window for a file; what it gives is copied into the app first. */
@Composable
internal fun rememberBackupPicker(onPick: (File) -> Unit, onProblem: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val file = withContext(Dispatchers.IO) { StorageAccess.keepPicked(context, uri, BackupManager.RESTORE_EXTENSIONS) }
                if (file != null) onPick(file) else onProblem()
            }
        }
    }
    return { if (runCatching { ask.launch(arrayOf("*/*")) }.isFailure) onProblem() }
}

@Composable
private fun BackupOutcome(state: BackupViewModel.State) {
    when (state) {
        BackupViewModel.State.Working -> {
            OwnTVSpinner(sizeDp = 28)
            MobileText(stringResource(R.string.settings_backup_working), MobileType.Body, StageColors.Muted, Modifier.padding(top = 8.dp))
        }
        is BackupViewModel.State.Done -> if (state.kind == DoneKind.EXPORTED) {
            val line = if (state.passwordsOmitted) R.string.settings_backup_saved_to_without_passwords else R.string.settings_backup_saved_to
            MobileText(stringResource(line, state.path.orEmpty()), MobileType.Body, StageColors.Text)
        } else {
            RestoredLines(state)
        }
        is BackupViewModel.State.Error -> {
            val line = when (state.kind) {
                BackupError.EXPORT -> R.string.settings_backup_export_error
                BackupError.READ -> R.string.settings_backup_read_error
                BackupError.IMPORT -> R.string.settings_backup_import_error
            }
            MobileText(stringResource(line), MobileType.Body, StageColors.Danger)
        }
        else -> Unit
    }
}

@Composable
private fun RestoredLines(done: BackupViewModel.State.Done) {
    MobileText(pluralStringResource(R.plurals.settings_backup_restored, done.items, done.items), MobileType.Body, StageColors.Text)
    val more = listOfNotNull(
        stringResource(R.string.settings_backup_restore_resync).takeIf { !done.isFetching },
        stringResource(R.string.settings_backup_restore_password_note).takeIf { done.passwordsOmitted },
        pluralStringResource(R.plurals.settings_backup_skipped_sources, done.skippedSources, done.skippedSources).takeIf { done.skippedSources > 0 },
        stringResource(R.string.settings_backup_invalid_locale).takeIf { done.invalidLocale },
    )
    more.forEach { MobileText(it, MobileType.Line, StageColors.Muted, Modifier.padding(top = 6.dp)) }
}

/** Whose data goes into the file. A profile behind a PIN is taken once its PIN is typed. */
@Composable
private fun ProfilesSheet(
    choices: BackupViewModel.ProfileChoices,
    opens: (ProfileEntity, String) -> Boolean,
    onDone: (Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    var ticked by remember { mutableStateOf(openProfiles(choices.profiles, choices.activeId)) }
    var locked by remember { mutableStateOf<ProfileEntity?>(null) }
    var wrong by remember { mutableStateOf(false) }
    MobileSheet(stringResource(R.string.settings_backup_which_profiles), onDismiss) { close ->
        MobileScroll(Modifier.weight(1f, fill = false)) {
            choices.profiles.forEach { profile ->
                val isIn = profile.id in ticked
                MobileCheckRow(profile.name, isIn) {
                    when {
                        isIn -> ticked = ticked - profile.id
                        profile.id == choices.activeId || profile.pinHash == null -> ticked = ticked + profile.id
                        else -> { wrong = false; locked = profile }
                    }
                }
            }
        }
        MobileButton(
            stringResource(R.string.settings_backup_continue), { close { onDone(ticked) } }, Modifier.fillMaxWidth().padding(16.dp), enabled = ticked.isNotEmpty(),
        )
    }
    locked?.let { profile ->
        PinSheet(
            stringResource(R.string.profiles_enter_pin, profile.name), stringResource(R.string.profiles_wrong_pin).takeIf { wrong },
            onSubmit = { pin ->
                wrong = !opens(profile, pin)
                if (!wrong) { ticked = ticked + profile.id; locked = null }
            },
            onDismiss = { locked = null },
        )
    }
}

/** Asked before a backup is written: a password for the whole file, or none and no saved passwords in it. */
@Composable
internal fun NewBackupPassword(onDone: (String?) -> Unit, onDismiss: () -> Unit) = BackupPasswordSheet(
    title = stringResource(R.string.settings_backup_encrypt_title), text = stringResource(R.string.settings_backup_encrypt_message),
    action = stringResource(R.string.settings_backup_encrypt_export), skip = stringResource(R.string.settings_backup_export_unencrypted),
    onDone = onDone, onDismiss = onDismiss,
)

/** [onDone] gets null where [skip] was pressed; without [skip] the password is needed. */
@Composable
internal fun BackupPasswordSheet(
    title: String,
    text: String,
    action: String,
    skip: String?,
    onDone: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    MobileSheet(title, onDismiss) { close ->
        MobileScroll(Modifier.weight(1f, fill = false), Modifier.padding(horizontal = 16.dp)) {
            MobileText(text, MobileType.Body, StageColors.Muted)
            MobileField(
                stringResource(R.string.settings_backup_password), password, { password = it }, Modifier.padding(top = 8.dp), password = true, last = true,
            )
            MobileButton(action, { close { onDone(password) } }, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = password.isNotBlank())
            if (skip != null) MobileButton(skip, { close { onDone(null) } }, Modifier.fillMaxWidth().padding(top = 12.dp), filled = false)
        }
        MobileButton(stringResource(R.string.common_cancel), { close {} }, Modifier.fillMaxWidth().padding(16.dp), filled = false)
    }
}

/** What a picked file asks on its way in: its password, then what to take from it. */
@Composable
private fun RestoreSheets(state: BackupViewModel.State, vm: BackupViewModel) {
    if (state is BackupViewModel.State.ChooseRestore) SectionsSheet(state, vm)
    if (state is BackupViewModel.State.NeedPassword) {
        key(state) {
            RestorePassword(state.retry, state.sealed, onDismiss = vm::reset) { password ->
                val sections = state.sections
                when {
                    sections != null -> vm.import(state.file, sections, password, state.deviceSettings)
                    password != null -> vm.unlock(state.file, password)
                }
            }
        }
    }
}

/** [sealed]: nothing of the file is readable without the password, so it cannot be skipped. */
@Composable
internal fun RestorePassword(retry: Boolean, sealed: Boolean, onDismiss: () -> Unit, onDone: (String?) -> Unit) = BackupPasswordSheet(
    title = stringResource(if (retry) R.string.settings_backup_wrong_password else R.string.settings_backup_enter_password),
    text = stringResource(
        when {
            retry && sealed -> R.string.settings_backup_password_encrypted_mismatch
            retry -> R.string.settings_backup_password_mismatch
            sealed -> R.string.settings_backup_encrypted_description
            else -> R.string.settings_backup_saved_passwords_description
        },
    ),
    action = stringResource(if (sealed) R.string.settings_backup_unlock else R.string.settings_backup_restore_action),
    skip = if (sealed) null else stringResource(R.string.settings_backup_skip_passwords),
    onDone = onDone, onDismiss = onDismiss,
)

@Composable
private fun SectionsSheet(found: BackupViewModel.State.ChooseRestore, vm: BackupViewModel) {
    var ticked by remember(found) { mutableStateOf(found.available) }
    var device by remember(found) { mutableStateOf(false) }
    MobileSheet(stringResource(R.string.settings_backup_what_restore), vm::reset) { close ->
        MobileScroll(Modifier.weight(1f, fill = false)) {
            BackupManager.Section.entries.filter { it in found.available }.forEach { section ->
                val isIn = section in ticked
                MobileCheckRow(stringResource(sectionLabelRes(section)), isIn) { ticked = if (isIn) ticked - section else ticked + section }
            }
            if (found.fromOtherDevice && BackupManager.Section.SETTINGS in ticked) {
                MobileCheckRow(
                    stringResource(R.string.settings_backup_device_settings), device, stringResource(R.string.settings_backup_device_settings_desc),
                ) { device = !device }
            }
        }
        MobileButton(
            stringResource(R.string.settings_backup_restore_action),
            { close { vm.beginImport(found.file, ticked, found.encrypted, found.password, device) } },
            Modifier.fillMaxWidth().padding(16.dp), enabled = ticked.isNotEmpty(),
        )
    }
}
