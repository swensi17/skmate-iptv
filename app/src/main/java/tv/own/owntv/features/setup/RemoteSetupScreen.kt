package tv.own.owntv.features.setup

import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.companion.MqttMail
import tv.own.owntv.core.companion.PhoneRelay
import tv.own.owntv.core.companion.RelayWays
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.ui.stage.PartText as Text
import tv.own.owntv.ui.stage.listScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.em
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.core.companion.CompanionPayload
import tv.own.owntv.core.companion.CompanionServerState
import tv.own.owntv.ui.components.FollowHomeNetwork
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.displayText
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
    FollowHomeNetwork()

    var chosen by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    val far = chosen || state is CompanionServerState.Failed
    val relay = rememberPhoneRelay(far, round, companion::deliver)
    // A QR already on the screen is not taken away because Wi-Fi came up a moment later.
    LaunchedEffect(far, relay?.qr) {
        if (far && !chosen && relay?.qr != null) {
            chosen = true
            onStopListener()
        }
    }
    RemoteWindow(
        state, far, relay, onBack,
        onNewCode = { if (far) round++ else onStartListener(CompanionLink.DEFAULT_PORT) },
        onOther = {
            chosen = !far
            if (chosen) onStopListener() else onStartListener(CompanionLink.DEFAULT_PORT)
        },
        modifier,
    )
}

/** What to do with the card, or why there is none. */
private fun remoteLine(state: CompanionServerState, far: Boolean, relay: RelayShown?): Int = when {
    far && relay == null -> R.string.remote_no_service
    far -> R.string.remote_setup_point_camera
    state is CompanionServerState.Listening -> R.string.remote_lan_scan
    state == CompanionServerState.Expired -> R.string.remote_lan_expired
    else -> R.string.setup_opening
}

/** One white card with the QR, under it one line and two buttons. Back closes it. */
@Suppress("FunctionNaming", "LongParameterList", "LongMethod", "CyclomaticComplexMethod")
@Composable
private fun RemoteWindow(
    state: CompanionServerState,
    far: Boolean,
    relay: RelayShown?,
    onBack: () -> Unit,
    onNewCode: () -> Unit,
    onOther: () -> Unit,
    modifier: Modifier,
) {
    val cardFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    // Nothing to scan: no card, so that nobody waits in front of an empty one.
    val card = if (far) relay != null else state != CompanionServerState.Expired
    LaunchedEffect(card) {
        delay(FOCUS_WAIT_MS)
        runCatching { (if (card) cardFocus else buttonFocus).requestFocus() }
    }
    androidx.activity.compose.BackHandler { onBack() }
    val listening = state as? CompanionServerState.Listening
    Column(
        // Scrolls when a large font or a phone on its side leaves too little height.
        modifier.fillMaxSize().overMiniPlayer().background(Color.Black.copy(alpha = REMOTE_SCRIM))
            .listScroll(rememberScrollState()).padding(24.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (card) {
            PhoneCodeCard(
                qr = if (far) relay?.qr else listening?.qr,
                // Digits belong to the service's code; the address on the home network has its PIN in the line below.
                digits = if (far && relay?.byKeyOnly == false) relay.code?.code.orEmpty() else null,
                untilMs = if (far) relay?.code?.untilMs else null,
                modifier = Modifier.focusRequester(cardFocus).focusable(),
            )
        }
        RemoteText(stringResource(remoteLine(state, far, relay)), top = 24, lines = 4)
        if (!far && listening != null && listening.pin.isNotEmpty()) {
            val byHand = stringResource(R.string.remote_lan_by_hand, listening.urls.first(), listening.pin)
            RemoteText(byHand, top = 10, lines = 2)
        }
        if (far) {
            relay?.code?.typed?.let { key ->
                val typed = key.chunked(TYPED_GROUP).joinToString(" ")
                RemoteText(stringResource(R.string.remote_setup_from_computer, typed), top = 10, lines = 2)
            }
            (state as? CompanionServerState.Failed)?.let {
                Text(
                    it.failure.displayText(), style = stageText(PROBLEM_TEXT, PROBLEM_WEIGHT),
                    color = StageColors.Muted, maxLines = 2, overflow = Ellipsis,
                    modifier = Modifier.padding(top = 10.mpx),
                )
            }
        }
        Row(Modifier.padding(top = 22.mpx), horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
            // A fresh code when the one on screen was seen by someone it should not have been.
            tv.own.owntv.ui.stage.StageButton(
                stringResource(if (far && relay == null) R.string.settings_try_again else R.string.remote_new_code),
                onClick = onNewCode, icon = OwnTVIcon.REFRESH, height = NEW_CODE_H.mpx, textSize = LINE_TEXT,
                modifier = Modifier.widthIn(min = NEW_CODE_W.mpx).focusRequester(buttonFocus),
            )
            // Without a home network there is no other QR to go to.
            if (state !is CompanionServerState.Failed) {
                tv.own.owntv.ui.stage.StageButton(
                    stringResource(if (far) R.string.remote_same_network else R.string.remote_other_network),
                    onClick = onOther, icon = OwnTVIcon.PHONE, height = NEW_CODE_H.mpx, textSize = LINE_TEXT,
                    modifier = Modifier.widthIn(min = NEW_CODE_W.mpx),
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun RemoteText(text: String, top: Int, lines: Int) = Text(
    text, style = stageText(LINE_TEXT, LINE_WEIGHT), color = StageColors.Text, maxLines = lines, overflow = Ellipsis,
    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    modifier = Modifier.widthIn(max = LINE_MAX_W.mpx).padding(top = top.mpx),
)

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
private fun rememberPhoneRelay(on: Boolean, round: Int, onPayload: (CompanionPayload) -> Unit): RelayShown? {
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
            launch {
                val onCode: (RelayShown) -> Unit = { if (shown?.byKeyOnly != true) shown = it }
                waitAtService(client, ways, prefs, onPayload = ::got, onCode = onCode) {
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

/** One code of the service after another, until the phone sends a playlist. */
@Suppress("LongParameterList")
private suspend fun waitAtService(
    client: okhttp3.OkHttpClient,
    ways: RelayWays,
    prefs: android.content.SharedPreferences,
    onPayload: (CompanionPayload) -> Unit,
    onCode: (RelayShown) -> Unit,
    onMiss: () -> Unit,
) {
    while (true) {
        val code = PhoneRelay.restore(prefs, RELAY_MIN_LEFT_MS)
            ?: PhoneRelay.codeOnceReachable(client, ways, onMiss = onMiss).also { PhoneRelay.save(prefs, it) }
        onCode(RelayShown(code, withContext(Dispatchers.Default) { CompanionLink.renderQr(code.pageUrl) }))
        while (System.currentTimeMillis() < code.untilMs) {
            val got = runCatching { PhoneRelay.wait(client, code) }
                .getOrElse {
                    delay(RELAY_RETRY_SHORT_MS)
                    PhoneRelay.Wait.Nothing
                }
            if (got is PhoneRelay.Wait.Got) {
                PhoneRelay.save(prefs, null) // used: the next opening takes a new code
                onPayload(got.payload)
                return
            }
            if (got == PhoneRelay.Wait.Gone) { PhoneRelay.save(prefs, null); break }
        }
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

/**
 * The card on the TV: the QR on white; for a code of the SkMate service, under it on the same white the six digits and
 * the minutes and seconds it still lives, running down each second. [digits] null: a QR that has none.
 */
@Suppress("FunctionNaming")
@Composable
private fun PhoneCodeCard(qr: Bitmap?, digits: String?, untilMs: Long?, modifier: Modifier = Modifier) {
    val left by androidx.compose.runtime.produceState(0L, untilMs) {
        while (untilMs != null) {
            value = ((untilMs - System.currentTimeMillis()) / MS_PER_SEC).coerceAtLeast(0L)
            delay(MS_PER_SEC)
        }
    }
    Column(
        modifier.clip(RoundedCornerShape(24.mpx)).background(Color.White).padding(22.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val placeholder = if (qr == null) Modifier.background(LoadingGrey, RoundedCornerShape(16.mpx)) else Modifier
        Box(Modifier.size(REMOTE_QR.mpx).then(placeholder)) {
            qr?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(R.string.common_qr_code_companion_url),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (digits != null) {
            Text(
                digits.ifEmpty { LOADING_DIGITS }, style = stageText(REMOTE_PIN_TEXT, 700, 0.3.em),
                color = if (digits.isEmpty()) LoadingDash else CodeBlue,
                maxLines = 1, overflow = Ellipsis, modifier = Modifier.padding(top = 10.mpx),
            )
        }
        if (untilMs != null) {
            Text(
                String.format(java.util.Locale.ROOT, "%d:%02d", left / SEC_PER_MIN, left % SEC_PER_MIN),
                style = stageText(LINE_TEXT, LINE_WEIGHT).copy(fontFeatureSettings = "tnum"), color = TimerGrey,
                modifier = Modifier.padding(top = 2.mpx),
            )
        }
    }
}

private const val CODE_BLUE = 0xFF0A5BD8
private const val TIMER_GREY = 0xFF5F6670
private val CodeBlue = Color(CODE_BLUE)
private val LoadingGrey = Color(0xFFEEF0F3)
private val LoadingDash = Color(0xFFC4C9D1)
private const val LOADING_DIGITS = "––––––"
private val TimerGrey = Color(TIMER_GREY)
private const val REMOTE_SCRIM = 0.72f
private const val RELAY_PREFS = "phone_relay"
private const val WAYS_PREFS = "phone_relay_ways"
private const val RELAY_MIN_LEFT_MS = 45_000L
private const val NEW_CODE_H = 60
private const val NEW_CODE_W = 260
private const val FOCUS_WAIT_MS = 120L
private const val LINE_TEXT = 22
private const val LINE_WEIGHT = 600
private const val LINE_MAX_W = 900
private const val TYPED_GROUP = 4
private const val PROBLEM_TEXT = 18
private const val PROBLEM_WEIGHT = 500
private const val RELAY_RETRY_SHORT_MS = 5_000L
private const val MS_PER_SEC = 1000L
private const val SEC_PER_MIN = 60L

private const val REMOTE_QR = 340
private const val REMOTE_PIN_TEXT = 54
private val Ellipsis = androidx.compose.ui.text.style.TextOverflow.Ellipsis
