package tv.own.owntv.features.setup

import androidx.compose.runtime.mutableIntStateOf
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.companion.MqttMail
import tv.own.owntv.core.companion.PhoneFile
import tv.own.owntv.core.companion.PhoneRelay
import tv.own.owntv.core.companion.RelayWays
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import tv.own.owntv.ui.stage.PartText as Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.em
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.core.companion.CompanionPayload
import tv.own.owntv.core.companion.CompanionServerState
import tv.own.owntv.ui.components.FollowHomeNetwork
import tv.own.owntv.ui.components.QrBeside
import tv.own.owntv.ui.components.StageCompanionStatus
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupBack
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * Add a source › From your phone. The first QR leads to this device itself ([CompanionServerState.Listening]): the
 * phone needs the same Wi-Fi and nothing else, no internet and no service. "Phone on another network" shows a QR
 * through the SkMate service instead; that one comes by itself only where this device has no home network or cannot
 * open a port. What the phone sends hands off to the Type it here form, pre-filled ([onPayloadReceived]), where the
 * user presses Start import. The port closes when this page leaves composition, and while the other QR is shown.
 */
@Suppress("FunctionNaming", "LongParameterList", "CyclomaticComplexMethod")
@Composable
fun RemoteSetupScreen(
    state: CompanionServerState,
    payloads: Flow<CompanionPayload>,
    onStartListener: (port: Int) -> Unit,
    onStopListener: () -> Unit,
    onPayloadReceived: (CompanionPayload) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val companion: tv.own.owntv.core.companion.CompanionController = org.koin.compose.koinInject()
    LaunchedEffect(Unit) { onStartListener(CompanionLink.DEFAULT_PORT) }
    LaunchedEffect(payloads) { payloads.collect(onPayloadReceived) }
    DisposableEffect(Unit) { onDispose { onStopListener() } }
    if (state is CompanionServerState.Failed) FollowHomeNetwork()

    var chosen by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    val far = chosen || state is CompanionServerState.Failed
    // Why the file the phone sent was not taken; a new code or a good file takes it away.
    var refused by remember { mutableStateOf<Int?>(null) }
    val relay = rememberPhoneRelay(far, round, companion::deliver) { file ->
        val lost = file is PhoneFile.Playlist && !companion.deliver(file)
        refused = if (lost) R.string.companion_could_not_read else refusalOf(file)
        refused == null
    }
    // A QR already on the screen is not taken away because Wi-Fi came up a moment later.
    LaunchedEffect(far, relay?.qr) {
        if (far && !chosen && relay?.qr != null) {
            chosen = true
            onStopListener()
        }
    }
    RemoteWindow(
        state, far, relay, refused, onBack,
        onNewCode = { refused = null; if (far) round++ else onStartListener(CompanionLink.DEFAULT_PORT) },
        onOther = {
            chosen = !far
            if (chosen) onStopListener() else onStartListener(CompanionLink.DEFAULT_PORT)
        },
        modifier,
    )
}

/** The same window as the other ones with a QR: a title, the code, the address beside it. Back closes it. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun RemoteWindow(
    state: CompanionServerState,
    far: Boolean,
    relay: RelayShown?,
    refused: Int?,
    onBack: () -> Unit,
    onNewCode: () -> Unit,
    onOther: () -> Unit,
    modifier: Modifier,
) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(FOCUS_WAIT_MS)
        runCatching { backFocus.requestFocus() }
    }
    StagePopup(
        onDismiss = onBack,
        title = stringResource(R.string.setup_add_source),
        width = WINDOW_W.mpx,
        modifier = modifier,
        buttons = {
            // Without a home network there is no other QR to go to.
            if (state !is CompanionServerState.Failed) {
                WindowButton(if (far) R.string.remote_same_network else R.string.remote_other_network, onOther)
            }
            // A fresh code when the one on screen was seen by someone it should not have been.
            WindowButton(if (far && relay == null) R.string.settings_try_again else R.string.remote_new_code, onNewCode)
        },
        back = { StagePopupBack(onBack, Modifier.focusRequester(backFocus)) },
    ) {
        if (far) RelayStatus(relay, refused) else StageCompanionStatus(state)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun WindowButton(label: Int, onClick: () -> Unit) =
    StageButton(
        stringResource(label), onClick = onClick, height = BUTTON_H.mpx, textSize = BUTTON_TEXT,
    )

/** The QR of the way through the internet, beside it the digits and the time they still live, or why there is none. */
@Suppress("FunctionNaming")
@Composable
private fun RelayStatus(relay: RelayShown?, refused: Int?) {
    val body = stageText(LINE_TEXT, LINE_WEIGHT)
    if (relay == null) {
        Text(stringResource(R.string.remote_no_service), style = body, color = StageColors.Text)
        return
    }
    QrBeside(relay.qr) {
        Text(
            stringResource(refused ?: R.string.remote_setup_point_camera), style = body,
            color = if (refused == null) StageColors.Text else StageColors.Danger,
        )
        if (!relay.byKeyOnly) RelayCode(relay.code)
        relay.code?.typed?.let { key ->
            Text(
                stringResource(R.string.remote_setup_from_computer, key.chunked(TYPED_GROUP).joinToString(" ")),
                style = body, color = StageColors.Muted, modifier = Modifier.padding(top = 12.mpx),
            )
        }
    }
}

/** The six digits and the minutes and seconds they still live, running down each second. */
@Suppress("FunctionNaming")
@Composable
private fun RelayCode(code: PhoneRelay.Code?) {
    val untilMs = code?.untilMs
    val left by androidx.compose.runtime.produceState(0L, untilMs) {
        while (untilMs != null) {
            value = ((untilMs - System.currentTimeMillis()) / MS_PER_SEC).coerceAtLeast(0L)
            delay(MS_PER_SEC)
        }
    }
    Text(
        code?.code ?: LOADING_DIGITS, style = stageText(REMOTE_PIN_TEXT, PIN_WEIGHT, 0.18.em),
        color = if (code == null) StageColors.Muted else stageAccent.accent,
        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 12.mpx),
    )
    if (untilMs != null) {
        Text(
            String.format(java.util.Locale.ROOT, "%d:%02d", left / SEC_PER_MIN, left % SEC_PER_MIN),
            style = stageText(LINE_TEXT, LINE_WEIGHT).copy(fontFeatureSettings = "tnum"), color = StageColors.Muted,
        )
    }
}

/**
 * The way through the internet: the service's [code] and its QR, or with [byKeyOnly] the QR of a broker, which has no
 * digits. [qr] null while it is on its way (the card keeps its shape, a grey square in place of the QR).
 */
private class RelayShown(val code: PhoneRelay.Code?, val qr: Bitmap?, val byKeyOnly: Boolean = false)

/**
 * While [on]: takes a code from the SkMate service and waits on it for the phone; a code over (ten minutes, or used) is
 * replaced by a new one. Null when the service does not answer; it is asked on, and the brokers of the site's list, if
 * there are any, are tried beside it.
 */
@Composable
private fun rememberPhoneRelay(
    on: Boolean,
    round: Int,
    onPayload: (CompanionPayload) -> Unit,
    /** True when the file was taken; otherwise another one is waited for. */
    onFile: suspend (PhoneFile) -> Boolean,
): RelayShown? {
    var shown by remember { mutableStateOf<RelayShown?>(RelayShown(null, null)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences(RELAY_PREFS, android.content.Context.MODE_PRIVATE) }
    val shared: okhttp3.OkHttpClient = org.koin.compose.koinInject()
    val client = remember(shared) { PhoneRelay.client(shared) }
    val ways = remember { RelayWays(context.getSharedPreferences(WAYS_PREFS, android.content.Context.MODE_PRIVATE)) }
    var asked by remember { mutableIntStateOf(0) }
    LaunchedEffect(on, round) {
        if (!on) return@LaunchedEffect
        shown = RelayShown(null, null)
        // The code on screen stays while it lives (a reopened window shows the same QR); the button asks for a new one.
        if (round != asked) {
            asked = round
            PhoneRelay.save(prefs, null)
        }
        kotlinx.coroutines.coroutineScope {
            val all = this
            var mail: kotlinx.coroutines.Job? = null
            fun got(payload: CompanionPayload) {
                onPayload(payload)
                all.coroutineContext[kotlinx.coroutines.Job]?.cancelChildren()
            }
            suspend fun gotFile(file: PhoneFile): Boolean =
                onFile(file).also { taken -> if (taken) mail?.cancel() }
            launch {
                val onCode: (RelayShown) -> Unit = { if (shown?.byKeyOnly != true) shown = it }
                waitAtService(client, ways, prefs, onPayload = ::got, onFile = ::gotFile, onCode = onCode) {
                    if (mail == null) {
                        shown = null
                        mail = all.launch {
                            waitAtBrokers(client, ways, onPayload = ::got) { if (shown?.code == null) shown = it }
                        }
                    }
                }
            }
        }
    }
    return shown
}

/** The words for a file that is not taken; null for a list. */
private fun refusalOf(file: PhoneFile): Int? = when (file) {
    is PhoneFile.Playlist -> null
    PhoneFile.NotPlaylist -> R.string.mobile_file_not_playlist
    PhoneFile.TooLarge -> R.string.companion_file_too_large
}

/** One code of the service after another, until the phone sends a playlist. */
@Suppress("LongParameterList")
private suspend fun waitAtService(
    client: okhttp3.OkHttpClient,
    ways: RelayWays,
    prefs: android.content.SharedPreferences,
    onPayload: (CompanionPayload) -> Unit,
    onFile: suspend (PhoneFile) -> Boolean,
    onCode: (RelayShown) -> Unit,
    onMiss: () -> Unit,
) {
    while (true) {
        val code = PhoneRelay.restore(prefs, RELAY_MIN_LEFT_MS)
            ?: PhoneRelay.codeOnceReachable(client, ways, onMiss = onMiss).also { PhoneRelay.save(prefs, it) }
        onCode(RelayShown(code, withContext(Dispatchers.Default) { CompanionLink.renderQr(code.pageUrl) }))
        if (takenBy(client, prefs, code, onPayload, onFile)) return
    }
}

/** Waits on [code] while it lives; true when something was taken and nothing more is waited for. */
private suspend fun takenBy(
    client: okhttp3.OkHttpClient,
    prefs: android.content.SharedPreferences,
    code: PhoneRelay.Code,
    onPayload: (CompanionPayload) -> Unit,
    onFile: suspend (PhoneFile) -> Boolean,
): Boolean {
    var got: PhoneRelay.Wait = PhoneRelay.Wait.Nothing
    while (got == PhoneRelay.Wait.Nothing && System.currentTimeMillis() < code.untilMs) {
        got = runCatching { PhoneRelay.wait(client, code) }
            .getOrElse {
                delay(RELAY_RETRY_SHORT_MS)
                PhoneRelay.Wait.Nothing
            }
    }
    // Used or over: the next opening takes a new code.
    PhoneRelay.save(prefs, null)
    return when (got) {
        is PhoneRelay.Wait.Got -> {
            onPayload(got.payload)
            true
        }
        is PhoneRelay.Wait.GotFile -> onFile(got.file)
        PhoneRelay.Wait.Gone, PhoneRelay.Wait.Nothing -> false
    }
}

/** The brokers of the site's list in turn; one whose line was cut is taken again with the same QR. */
@Suppress("NestedBlockDepth")
private suspend fun waitAtBrokers(
    client: okhttp3.OkHttpClient,
    ways: RelayWays,
    onPayload: (CompanionPayload) -> Unit,
    onShown: (RelayShown?) -> Unit,
) {
    for (way in ways.brokers()) {
        val box = MqttMail.Box(way)
        val qr = withContext(Dispatchers.Default) { CompanionLink.renderQr(box.pageUrl) }
        do {
            var held = false
            try {
                MqttMail.wait(client, box).collect { event ->
                    when (event) {
                        MqttMail.Event.Ready -> {
                            held = true
                            onShown(RelayShown(null, qr, byKeyOnly = true))
                        }
                        is MqttMail.Event.Got -> onPayload(event.payload)
                    }
                }
            } catch (_: java.io.IOException) {
                if (held) delay(RELAY_RETRY_SHORT_MS)
            }
        } while (held)
        onShown(null)
    }
}

private const val LOADING_DIGITS = "––––––"
private const val RELAY_PREFS = "phone_relay"
private const val WAYS_PREFS = "phone_relay_ways"
private const val RELAY_MIN_LEFT_MS = 45_000L
private const val FOCUS_WAIT_MS = 120L
private const val TYPED_GROUP = 4
private const val RELAY_RETRY_SHORT_MS = 5_000L
private const val MS_PER_SEC = 1000L
private const val SEC_PER_MIN = 60L
private const val WINDOW_W = 980
private const val BUTTON_H = 56
private const val BUTTON_TEXT = 19
private const val LINE_TEXT = 18
private const val LINE_WEIGHT = 500
private const val REMOTE_PIN_TEXT = 52
private const val PIN_WEIGHT = 800
