package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionController
import tv.own.owntv.core.companion.CompanionFailure
import tv.own.owntv.core.companion.CompanionServerState
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.theme.mpx

@Composable
fun CompanionFailure.displayText(): String = when (this) {
    CompanionFailure.InvalidPort -> stringResource(R.string.setup_companion_invalid_port)
    is CompanionFailure.PortInUse -> stringResource(R.string.setup_companion_port_in_use, port)
    CompanionFailure.NoHomeNetwork -> stringResource(R.string.remote_no_home_network)
    CompanionFailure.Unavailable -> stringResource(R.string.setup_companion_unavailable)
}

@Composable
fun companionLockedText(): String = stringResource(R.string.setup_companion_locked)

/** While a window with a QR is up: a Wi-Fi that came up or changed gives it a new address, and so a new QR. */
@Suppress("FunctionNaming")
@Composable
fun FollowHomeNetwork() {
    val companion = koinInject<CompanionController>()
    LaunchedEffect(companion) {
        while (true) {
            delay(FOLLOW_MS)
            withContext(Dispatchers.IO) { companion.follow() }
        }
    }
}

/** The way out of a window with a QR that is closed: a new QR, with a new key and new digits. */
@Suppress("FunctionNaming")
@Composable
fun NewQrButton(state: CompanionServerState) {
    val companion = koinInject<CompanionController>()
    val label = when (state) {
        is CompanionServerState.Failed -> R.string.settings_try_again
        CompanionServerState.Expired, CompanionServerState.Locked -> R.string.remote_new_code
        else -> return
    }
    StageButton(stringResource(label), onClick = companion::renew, height = 56.mpx, textSize = 19)
}

private const val FOLLOW_MS = 3_000L
