@file:OptIn(ExperimentalCoroutinesApi::class)
@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.start.PinSheet
import tv.own.owntv.ui.components.OwnTVIcon

private const val HOUR_MS = 3_600_000L

/** What the PIN is asked for: to open the lists, to switch the lock off, to change it; or the new one, twice. */
private enum class PinAsk(val title: Int) {
    OPEN(R.string.live_adult_pin_title),
    OFF(R.string.live_adult_pin_title),
    CURRENT(R.string.live_adult_pin_title),
    NEW(R.string.settings_adult_new_pin),
    REPEAT(R.string.settings_adult_repeat_pin),
}

/** The same lock as on the TV, with the same PIN: 18+ is out of every list until it is opened. */
@Composable
internal fun AdultSettings(live: LiveViewModel) {
    val settings = koinInject<SettingsRepository>()
    val on by settings.adultLockEnabled.collectAsStateWithLifecycle(initialValue = false)
    val ownPin by settings.adultPinHash.collectAsStateWithLifecycle(initialValue = null)
    val locked by AdultLock.locked.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<PinAsk?>(null) }
    MobileCard(stringResource(R.string.tel_adult)) {
        SwitchRow(OwnTVIcon.EYE_OFF, stringResource(R.string.settings_adult_lock), on, stringResource(R.string.settings_adult_lock_line)) {
            when {
                on -> ask = PinAsk.OFF
                ownPin == null -> ask = PinAsk.NEW
                else -> scope.launch { settings.setAdultLock(true) }
            }
        }
        if (on) {
            MobileRow(
                stringResource(if (locked) R.string.live_adult_open else R.string.live_adult_close),
                { if (locked) ask = PinAsk.OPEN else live.lockAdult() }, icon = OwnTVIcon.PERSON,
            )
            MobileRow(stringResource(R.string.settings_adult_change_pin), { ask = PinAsk.CURRENT }, icon = OwnTVIcon.PENCIL) { MobileChevron() }
            ForgottenRow(settings)
        }
    }
    ask?.let { AdultPin(it, ownPin, settings, live) { next -> ask = next } }
}

/** A forgotten PIN is taken off after a day; until then it can be called off. */
@Composable
private fun ForgottenRow(settings: SettingsRepository) {
    val left by settings.adultResetLeftMs.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val hours = left?.let { ((it + HOUR_MS - 1) / HOUR_MS).toInt() }
    MobileRow(
        stringResource(if (hours == null) R.string.settings_adult_forgot else R.string.settings_adult_reset_cancel),
        { scope.launch { settings.setAdultReset(hours == null) } },
        line = if (hours == null) stringResource(R.string.settings_adult_forgot_line) else stringResource(R.string.settings_adult_reset_left, hours),
        icon = OwnTVIcon.HISTORY,
    )
}

@Composable
private fun AdultPin(ask: PinAsk, ownPin: String?, settings: SettingsRepository, live: LiveViewModel, onStep: (PinAsk?) -> Unit) {
    val profiles = koinInject<ProfileDao>()
    val profilePin by remember { settings.activeProfileId.flatMapLatest { profiles.observeById(it) }.map { it?.pinHash } }.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    // Held above the steps: the new PIN is typed twice.
    var first by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    fun submit(pin: String) {
        wrong = when (ask) {
            PinAsk.OPEN, PinAsk.NEW -> false
            PinAsk.OFF, PinAsk.CURRENT -> !AdultLock.matches(pin, ownPin, profilePin)
            PinAsk.REPEAT -> pin != first
        }
        if (wrong) {
            if (ask == PinAsk.REPEAT) onStep(PinAsk.NEW)
            return
        }
        when (ask) {
            PinAsk.OPEN -> live.unlockAdult(pin) { ok -> if (ok) onStep(null) else wrong = true }
            // The sheet goes after the write: its scope goes with it.
            PinAsk.OFF -> scope.launch { settings.setAdultLock(false); onStep(null) }
            PinAsk.CURRENT -> onStep(PinAsk.NEW)
            PinAsk.NEW -> { first = pin; onStep(PinAsk.REPEAT) }
            PinAsk.REPEAT -> scope.launch { settings.setAdultPin(pin); settings.setAdultLock(true); onStep(null) }
        }
    }
    val problem = if (wrong) stringResource(R.string.live_adult_pin_wrong) else null
    key(ask) { PinSheet(stringResource(ask.title), problem, ::submit) { onStep(null) } }
}
