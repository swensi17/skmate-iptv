@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.start

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.features.mobile.kit.FormWidth
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileProblem
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.features.mobile.playlist.MobileAddPlaylist
import tv.own.owntv.features.mobile.playlist.SetupImport
import tv.own.owntv.features.mobile.settings.RestorePassword
import tv.own.owntv.features.mobile.settings.rememberBackupPicker
import tv.own.owntv.features.setup.PhoneWelcomeScreen
import tv.own.owntv.features.setup.SetupViewModel
import tv.own.owntv.features.setup.displayText
import tv.own.owntv.ui.components.OwnTVAvatars
import tv.own.owntv.ui.components.OwnTVIcon

private enum class StartStep { WELCOME, PROFILE, PLAYLISTS, ADD }

/** From nothing to the channels: the welcome (or a new profile's name), then a playlist. */
@Composable
internal fun MobileOnboarding(firstRun: Boolean, onDone: (Long?) -> Unit, onCancel: () -> Unit) {
    val vm: SetupViewModel = koinViewModel()
    var step by rememberSaveable(firstRun) { mutableStateOf(if (firstRun) StartStep.WELCOME else StartStep.PROFILE) }
    val avatar = remember { (0 until OwnTVAvatars.COUNT).random() }
    val profileName = stringResource(R.string.setup_default_profile)
    val import = remember(vm) { SetupImport(vm) }
    when (step) {
        // A playlist belongs to a profile, so the default one is made on the way.
        StartStep.WELCOME -> Welcome(
            vm, onDone,
            onAddPlaylist = { vm.createProfile(profileName, avatar, false, null, null) { step = StartStep.ADD } },
            onSettings = { vm.createProfile(profileName, avatar, false, null, null) { vm.finish(onDone) } },
        )
        StartStep.PROFILE -> NewProfile(vm, onCancel) { name, kids, pin -> vm.createProfile(name, avatar, kids, pin, null) { step = StartStep.PLAYLISTS } }
        StartStep.PLAYLISTS -> ExistingPlaylists(vm, onAdd = { step = StartStep.ADD }, onDone = { vm.finish(onDone) })
        StartStep.ADD -> MobileAddPlaylist(
            import, onDone = { vm.finish(onDone) }, onBackground = { vm.continueInBackground(onDone) },
            onBack = { if (firstRun) vm.finish(onDone) else step = StartStep.PLAYLISTS },
        )
    }
}

/** The first page; a backup picked here brings back its profiles with everything of theirs. */
@Composable
private fun Welcome(vm: SetupViewModel, onDone: (Long?) -> Unit, onAddPlaylist: () -> Unit, onSettings: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var refused by remember { mutableStateOf(false) }
    // Done stands no longer than it takes to go on: the next import would look finished at once.
    val restored: (Long?) -> Unit = { id -> vm.reset(); onDone(id) }
    val pick = rememberBackupPicker(onPick = { vm.importBackup(it, restored) }, onProblem = { refused = true })
    val now = state
    if (now == SourceImporter.ImportState.Running) {
        MobileFullPage(stringResource(R.string.setup_restore_a_backup), {}, swipes = false) { MobileLoading() }
        return
    }
    PhoneWelcomeScreen(onAddPlaylist, onSettings, onRestore = pick)
    if (now is SourceImporter.ImportState.NeedPassword) {
        key(now) {
            RestorePassword(now.retry, now.sealed, onDismiss = vm::reset) { vm.restoreWithPassword(now.file, it, restored) }
        }
    }
    val problem = if (refused) stringResource(R.string.settings_backup_read_error) else (now as? SourceImporter.ImportState.Failed)?.failure?.displayText()
    if (problem != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MobileProblem(problem, MobileArt.LINK) { refused = false; vm.reset() } }
    }
}

@Composable
private fun NewProfile(vm: SetupViewModel, onBack: () -> Unit, onCreate: (String, Boolean, String?) -> Unit) {
    val existing by vm.profileList.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    var kids by rememberSaveable { mutableStateOf(false) }
    val taken = existing.any { it.name.trim().equals(name.trim(), ignoreCase = true) }
    BackHandler(onBack = onBack)
    MobileFullPage(stringResource(R.string.profiles_new), onBack, widest = FormWidth) {
        MobileScroll(Modifier.fillMaxSize()) {
            MobileField(
                stringResource(R.string.profiles_name), name, { name = it }, Modifier.padding(horizontal = 16.dp),
                problem = if (taken) stringResource(R.string.profiles_name_taken) else null,
            )
            MobileField(
                stringResource(R.string.profiles_optional_pin), pin, { pin = pinDigits(it) }, Modifier.padding(horizontal = 16.dp),
                example = stringResource(R.string.profiles_pin_digits), keyboard = KeyboardType.NumberPassword, password = true, last = true,
            )
            MobileRow(stringResource(R.string.profiles_kids), { kids = !kids }, line = stringResource(R.string.profiles_kids_description), touch = if (kids) MobileHaptics.OFF else MobileHaptics.ON) {
                MobileSwitch(kids)
            }
            MobileButton(
                stringResource(R.string.profiles_create), { onCreate(name.trim(), kids, pin.ifEmpty { null }) }, Modifier.fillMaxWidth().padding(16.dp),
                enabled = name.isNotBlank() && !taken && (pin.isEmpty() || pin.length >= PIN_MIN),
            )
        }
    }
}

/** Another profile's playlists can be shared with the new one; without any, only a new one is offered. */
@Composable
private fun ExistingPlaylists(vm: SetupViewModel, onAdd: () -> Unit, onDone: () -> Unit) {
    val sources by produceState<List<SourceEntity>>(emptyList()) { value = runCatching { vm.availableExistingSources() }.getOrDefault(emptyList()) }
    BackHandler(onBack = onDone)
    MobileFullPage(stringResource(R.string.settings_playlists), onDone) {
        MobileScroll {
            // The import before this one, for another profile, may still stand as finished: the page would close at once.
            MobileRow(stringResource(R.string.setup_add_playlist), { vm.reset(); onAdd() }, icon = OwnTVIcon.ADD)
            if (sources.isNotEmpty()) {
                MobileRow(
                    stringResource(R.string.setup_use_existing_playlists), { vm.linkExisting(sources.mapTo(HashSet()) { it.id }); onAdd() },
                    line = sources.joinToString { it.name }, icon = OwnTVIcon.PLAYLIST,
                )
            }
            MobileRow(stringResource(R.string.setup_skip_for_now), onDone, icon = OwnTVIcon.CHEVRON)
        }
    }
}
