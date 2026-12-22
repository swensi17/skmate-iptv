package tv.own.owntv.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.features.profiles.ProfileEditorDialog
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageTag
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent

private const val ADD_ROW = -1L

/** How many profiles Settings › Profile lists, for the page's count. */
@Composable
internal fun profileCount(): Int {
    val vm: ProfilesViewModel = koinViewModel()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    return profiles.size
}

/**
 * Settings › Profile: the profiles themselves, then Add a profile. OK edits a profile (the profile
 * editor), a held OK offers to delete it while more than one exists. The panel explains
 * profiles as a whole.
 */
@Composable
internal fun ProfileSettingsRows() {
    val vm: ProfilesViewModel = koinViewModel()
    val gateSession: ProfileGateSessionViewModel = koinViewModel()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val activeProfileId by vm.activeProfileId.collectAsStateWithLifecycle()
    val defaultProfileName = stringResource(R.string.profiles_default_name)
    var editing by remember { mutableStateOf<ProfileEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<ProfileEntity?>(null) }
    var pinAsk by remember { mutableStateOf<ProfilePinAsk?>(null) }
    // A closing editor or confirmation hands focus back to the row it came from (Add a profile, or the
    // profile — its neighbour when it was deleted).
    val rowFocus = remember { HashMap<Long, FocusRequester>() }
    val addFocus = remember { FocusRequester() }
    var returnTo by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(editing, creating, confirmDelete, pinAsk, profiles) {
        val windowOpen = listOf(editing, confirmDelete, pinAsk).any { it != null } || creating
        if (windowOpen) return@LaunchedEffect
        val id = returnTo ?: return@LaunchedEffect
        withFrameNanos { }
        val target = rowFocus[id].takeIf { profiles.any { it.id == id } } ?: profiles.lastOrNull()?.let { rowFocus[it.id] } ?: addFocus
        if (id == ADD_ROW) runCatching { addFocus.requestFocus() } else runCatching { target.requestFocus() }
        returnTo = null
    }

    fun guarded(target: ProfileEntity?, change: ProfileChange, open: () -> Unit) {
        val active = profiles.firstOrNull { it.id == activeProfileId }
        val pins = pinsGuarding(change, target, active, profiles)
        if (pins.isEmpty()) open() else pinAsk = ProfilePinAsk(pins, open)
    }

    val help = SettingHelp(
        title = stringResource(R.string.profiles_title),
        text = stringResource(R.string.settings_help_profiles),
        hints = listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.common_edit),
            stringResource(R.string.common_back) to stringResource(R.string.common_nav_settings),
        ),
    )
    val sep = stringResource(R.string.content_epg_bits_separator)
    profiles.forEach { p ->
        val inUse = p.id == activeProfileId
        val line = listOfNotNull(
            if (inUse) stringResource(R.string.settings_profile_in_use) else null,
            if (p.isKids) stringResource(R.string.settings_profile_kids) else null,
            stringResource(if (p.pinHash != null) R.string.settings_profile_pin_lock else R.string.settings_profile_no_lock),
        ).joinToString(sep)
        val inUseTag = stringResource(R.string.settings_profile_in_use).uppercase()
        val kidsTag = stringResource(R.string.profiles_kids_tag).uppercase()
        val pinTag = stringResource(R.string.profiles_pin).uppercase()
        val accent = stageAccent.accent
        StageSettingRow(
            icon = OwnTVIcon.PERSON,
            title = p.name,
            desc = line,
            value = SettingValue.Custom {
                Row(horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
                    if (inUse) StageTag(inUseTag, tint = accent)
                    if (p.isKids) StageTag(kidsTag)
                    if (p.pinHash != null) StageTag(pinTag)
                    if (!inUse) OwnTVIcon(OwnTVIcon.CHEVRON, StageColors.Muted, Modifier.size(20.mpx))
                }
            },
            onClick = { returnTo = p.id; guarded(p, ProfileChange.EDIT) { editing = p } },
            onLongClick = {
                returnTo = p.id
                guarded(p, ProfileChange.DELETE) { confirmDelete = p }
            }.takeIf { profiles.size > 1 },
            help = help,
            modifier = Modifier.focusRequester(remember(p.id) { rowFocus.getOrPut(p.id) { FocusRequester() } }),
        )
    }
    StageSettingRow(
        icon = OwnTVIcon.ADD,
        title = stringResource(R.string.settings_profile_add),
        desc = stringResource(R.string.settings_profile_add_line),
        value = null,
        onClick = { returnTo = ADD_ROW; guarded(null, ProfileChange.ADD) { creating = true } },
        help = help,
        modifier = Modifier.focusRequester(addFocus),
    )
    adultLockRow(profiles.firstOrNull { it.id == activeProfileId })

    pinAsk?.let { ask -> ProfilePinWindow(ask, onDone = { pinAsk = null }) }
    if (creating) {
        ProfileEditorDialog(
            initial = null,
            onConfirm = { name, avatarId, isKids, pin, picture -> vm.create(name, avatarId, isKids, pin, defaultProfileName, picture); creating = false },
            onDismiss = { creating = false },
            // Names must stay unique (backup restore matches profiles by name).
            takenNames = profiles.map { it.name.trim().lowercase() }.toSet(),
        )
    }
    editing?.let { p ->
        ProfileEditorDialog(
            initial = p,
            onConfirm = { name, avatarId, isKids, pin, _ -> vm.edit(p, name, avatarId, isKids, pin); editing = null },
            onDismiss = { editing = null },
            takenNames = profiles.filter { it.id != p.id }.map { it.name.trim().lowercase() }.toSet(),
            // From the live list, not [p]: [p] is the row as it was when the dialog opened, and a
            // picture chosen here applies at once.
            customPath = profiles.firstOrNull { it.id == p.id }?.avatarPath.orEmpty(),
            onPickPicture = { file -> vm.setPicture(p.id, file) },
            onClearPicture = { vm.clearPicture(p.id) },
        )
    }
    confirmDelete?.let { p ->
        ConfirmDialog(
            title = stringResource(R.string.profiles_delete_title, p.name),
            message = stringResource(R.string.profiles_delete_message),
            onConfirm = {
                // Only an active-profile deletion changes the identity this Activity authenticated.
                gateSession.invalidateIfDeletingActiveProfile(p.id, activeProfileId)
                // The row is still there when this window closes: the remote goes to its neighbour, not with it.
                val at = profiles.indexOfFirst { it.id == p.id }
                returnTo = (profiles.getOrNull(at + 1) ?: profiles.getOrNull(at - 1))?.id ?: ADD_ROW
                vm.delete(p)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

/** What is about to be done to a profile. */
internal enum class ProfileChange { ADD, EDIT, DELETE }

/** A PIN wanted before [then]: any of [pins] opens it. */
private class ProfilePinAsk(val pins: List<String>, val then: () -> Unit)

/**
 * The PINs that allow [change], or none when it is free. From a kids profile everything asks for a grown-up's
 * PIN, when there is one: otherwise the kids mode was lifted in its own settings. Editing a locked profile asks
 * for its PIN, which could be changed or taken off there; the one in use too, since it may be left open on the TV.
 * Deleting stays possible without it from a grown-up's profile: the way out when that PIN is forgotten.
 */
internal fun pinsGuarding(
    change: ProfileChange,
    target: ProfileEntity?,
    active: ProfileEntity?,
    all: List<ProfileEntity>,
): List<String> {
    if (active?.isKids == true) return all.filter { !it.isKids }.mapNotNull { it.pinHash }.filter { it.isNotBlank() }
    val asks = change == ProfileChange.EDIT
    return if (asks) listOfNotNull(target?.pinHash?.takeIf { it.isNotBlank() }) else emptyList()
}

@Suppress("FunctionNaming")
@Composable
private fun ProfilePinWindow(ask: ProfilePinAsk, onDone: () -> Unit) {
    var wrong by remember(ask) { mutableStateOf(false) }
    tv.own.owntv.features.profiles.PinDialog(
        title = stringResource(if (wrong) R.string.profiles_wrong_pin else R.string.settings_customize_enter_pin),
        onSubmit = { pin ->
            if (ask.pins.any { tv.own.owntv.core.util.Pin.verify(pin, it) }) {
                onDone()
                ask.then()
            } else {
                wrong = true
            }
        },
        onDismiss = onDone,
        compact = true,
    )
}

/** What the 18+ PIN window is being asked for. */
private enum class AdultAsk { OFF, NEW, REPEAT, CURRENT }

/**
 * The 18+ lock: off on a new install; switching it on the first time asks for a PIN of its own, twice.
 * Switching it off and changing the PIN ask for that PIN. "Forgot the PIN" lifts the lock after a day of use.
 */
@Composable
private fun adultLockRow(active: ProfileEntity?) {
    val settings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val on by settings.adultLockEnabled.collectAsStateWithLifecycle(initialValue = false)
    val ownPin by settings.adultPinHash.collectAsStateWithLifecycle(initialValue = null)
    val resetLeft by settings.adultResetLeftMs.collectAsStateWithLifecycle(initialValue = null)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var ask by remember { mutableStateOf<AdultAsk?>(null) }
    val title = stringResource(R.string.settings_adult_lock)
    StageSettingRow(
        icon = OwnTVIcon.EYE_OFF,
        title = title,
        desc = stringResource(R.string.settings_adult_lock_line),
        value = SettingValue.Switch(on),
        onClick = {
            when {
                on -> ask = AdultAsk.OFF
                ownPin == null -> ask = AdultAsk.NEW
                else -> scope.launch { settings.setAdultLock(true) }
            }
        },
        help = SettingHelp(title, stringResource(R.string.settings_adult_lock_help)),
    )
    if (on) {
        StageSettingRow(
            icon = OwnTVIcon.PENCIL,
            title = stringResource(R.string.settings_adult_change_pin),
            desc = null,
            value = null,
            onClick = { ask = AdultAsk.CURRENT },
        )
        val hours = resetLeft?.let { ((it + HOUR_MS - 1) / HOUR_MS).toInt() }
        StageSettingRow(
            icon = OwnTVIcon.HISTORY,
            title = stringResource(
                if (hours == null) R.string.settings_adult_forgot else R.string.settings_adult_reset_cancel,
            ),
            desc = if (hours == null) stringResource(R.string.settings_adult_forgot_line)
            else {
                stringResource(R.string.settings_adult_reset_left, hours)
            },
            value = null,
            onClick = { scope.launch { settings.setAdultReset(hours == null) } },
        )
    }
    ask?.let { step ->
        AdultPinWindow(step, ownPin, active?.pinHash, onStep = { ask = it })
    }
}

/** One window of the 18+ PIN: [onStep] gives the next one, or null when done. */
@Suppress("FunctionNaming")
@Composable
private fun AdultPinWindow(step: AdultAsk, ownPin: String?, profilePin: String?, onStep: (AdultAsk?) -> Unit) {
    val settings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Held above the steps: the new PIN is typed twice, and a wrong answer says so in the window's title.
    var first by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val heading = when (step) {
        AdultAsk.OFF, AdultAsk.CURRENT -> R.string.live_adult_pin_title
        AdultAsk.NEW -> R.string.settings_adult_new_pin
        AdultAsk.REPEAT -> R.string.settings_adult_repeat_pin
    }
    fun submit(pin: String) {
        wrong = false
        val right = tv.own.owntv.core.content.AdultLock.matches(pin, ownPin, profilePin)
        when (step) {
            AdultAsk.OFF -> if (right) {
                // The window goes after the write: its scope goes with it, and took an unfinished write along.
                scope.launch { settings.setAdultLock(false); onStep(null) }
            } else wrong = true
            AdultAsk.CURRENT -> if (right) onStep(AdultAsk.NEW) else wrong = true
            AdultAsk.NEW -> { first = pin; onStep(AdultAsk.REPEAT) }
            AdultAsk.REPEAT -> if (pin == first) {
                scope.launch { settings.setAdultPin(pin); settings.setAdultLock(true); onStep(null) }
            } else {
                wrong = true
                onStep(AdultAsk.NEW)
            }
        }
    }
    val title = stringResource(if (wrong) R.string.live_adult_pin_wrong else heading)
    androidx.compose.runtime.key(step) {
        val close = { onStep(null) }
        tv.own.owntv.features.profiles.PinDialog(title = title, onSubmit = ::submit, onDismiss = close, compact = true)
    }
}

private const val HOUR_MS = 3_600_000L
