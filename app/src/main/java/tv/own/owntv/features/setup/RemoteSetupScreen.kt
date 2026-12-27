package tv.own.owntv.features.setup

import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.own.owntv.core.companion.PhoneRelay
import tv.own.owntv.core.companion.RelayWays
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.ui.stage.PartText as Text
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.ui.theme.stageTone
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
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingPanelHeading
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.CenterWindow
import tv.own.owntv.features.settings.StageFullPage
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.companionLockedText
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/**
 * Add a source › From your phone: the small LAN web server starts as the page opens;
 * the panel shows the QR, the address and the PIN. A submission hands off to the Type it here
 * form, pre-filled, where the user presses Start import ([onPayloadReceived]). New PIN restarts the server
 * with a fresh PIN. The listener stops when this page leaves composition.
 */
@Composable
fun RemoteSetupScreen(
    state: CompanionServerState,
    payloads: Flow<CompanionPayload>,
    onStartListener: (port: Int) -> Unit,
    onStopListener: () -> Unit,
    onPayloadReceived: (CompanionPayload) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** A window in the middle of the screen instead of the side sheet. */
    windowed: Boolean = false,
) {
    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (state == CompanionServerState.Idle) onStartListener(CompanionLink.DEFAULT_PORT)
        runCatching { rowsFocus.requestFocus() }
    }
    // A remote submission hands off to the Type it here form; the host navigates away (which stops the server).
    LaunchedEffect(payloads) { payloads.collect(onPayloadReceived) }
    // The QR leads to skmate.uz through the SkMate service, so the phone needs no Wi-Fi of the TV's; while the
    // service cannot be reached the TV's own server is shown instead. A code that runs out is replaced by itself.
    // What the service brings goes the page's own way (the form is filled from it).
    val companion: tv.own.owntv.core.companion.CompanionController = org.koin.compose.koinInject()
    var relayRound by remember { mutableIntStateOf(0) }
    val relay = rememberPhoneRelay(relayRound, companion::deliver)
    DisposableEffect(Unit) { onDispose { onStopListener() } }

    val help = remoteHelp()
    val panel: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = { RemotePanel(state) }
    val restart = { onStopListener(); onStartListener(CompanionLink.DEFAULT_PORT) }
    if (windowed) {
        // Without the service the TV's own server is the way in: one that failed is started again too.
        val renew: () -> Unit = {
            if (relay == null && state.stuck) restart()
            relayRound++
        }
        RemoteWindow(state, relay, onBack, onNewCode = renew, modifier)
        return
    }
    StageFullPage(
        parents = listOf(stringResource(R.string.setup_add_source)),
        title = stringResource(R.string.setup_from_phone),
        count = "",
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
        settingsRoot = false,
        panelTop = panel,
    ) {
        val (line, problem) = when (state) {
            CompanionServerState.Idle, CompanionServerState.Starting -> stringResource(R.string.setup_opening) to false
            is CompanionServerState.Listening -> stringResource(R.string.settings_remote_nothing_yet) to false
            is CompanionServerState.Failed -> state.failure.displayText() to true
            CompanionServerState.Locked -> companionLockedText() to true
        }
        StageSettingRow(
            icon = OwnTVIcon.PHONE,
            title = stringResource(R.string.settings_remote_waiting),
            desc = line,
            value = if (problem) null else SettingValue.Custom {
                Text("…", style = stageText(18, 700), color = StageColors.Dim)
            },
            onClick = {},
            help = help,
        )
        StageSettingRow(
            icon = OwnTVIcon.REFRESH,
            title = stringResource(R.string.settings_remote_new_pin),
            desc = stringResource(R.string.settings_line_remote_new_pin),
            value = null,
            // Restarting mints a fresh PIN — also the way out of a failed or locked server.
            onClick = restart,
            help = help,
        )
    }
}

/** The panel: SCAN WITH YOUR PHONE, the QR beside "or open" + the address + the PIN, then the note. */
@Composable
private fun RemotePanel(state: CompanionServerState) {
    SettingPanelHeading(stringResource(R.string.settings_remote_scan))
    val listening = state as? CompanionServerState.Listening ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(24.mpx), verticalAlignment = Alignment.CenterVertically) {
        listening.qr?.let { qr ->
            Box(Modifier.size(200.mpx).clip(RoundedCornerShape(18.mpx)).background(Color.White).padding(12.mpx)) {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = stringResource(R.string.common_qr_code_companion_url),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Column {
            Text(stringResource(R.string.settings_remote_or_open), style = stageText(17, 500), color = PanelText)
            listening.urls.forEach { url ->
                Text(url, style = stageText(21, 800), color = StageColors.Text, modifier = Modifier.padding(top = 4.mpx))
            }
            Row(Modifier.padding(top = 6.mpx), horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.local_sync_pin_label), style = stageText(17, 500), color = PanelText)
                Text(listening.pin, style = stageText(30, 800, 0.4.em), color = stageAccent.accent)
            }
        }
    }
}

/** The heading is drawn above the QR by [RemotePanel], so the help itself carries none. */
@Composable
private fun remoteHelp() = SettingHelp(
    title = "",
    text = stringResource(R.string.settings_remote_details_note),
    hints = listOf(stringResource(R.string.common_back) to stringResource(R.string.settings_key_stop_back)),
)

/** The TV's own server is not coming up by itself. */
private val CompanionServerState.stuck: Boolean
    get() = this is CompanionServerState.Failed || this == CompanionServerState.Locked

/** What to do with the card: scan it, scan it on the same Wi-Fi, or how to go on without the internet. */
private fun remoteLine(state: CompanionServerState, viaService: Boolean): Int = when {
    viaService -> R.string.remote_setup_point_camera
    state is CompanionServerState.Listening -> R.string.remote_setup_same_wifi
    state.stuck -> R.string.remote_setup_offline
    else -> R.string.setup_opening
}

/** One white card: the QR, the six digits and how long they still live; under it one line. Back closes it. */
@Suppress("FunctionNaming")
@Composable
private fun RemoteWindow(
    state: CompanionServerState,
    relay: RelayShown?,
    onBack: () -> Unit,
    onNewCode: () -> Unit,
    modifier: Modifier,
) {
    val cardFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(FOCUS_WAIT_MS); runCatching { cardFocus.requestFocus() } }
    androidx.activity.compose.BackHandler { onBack() }
    val listening = state as? CompanionServerState.Listening
    Column(
        // Scrolls when a large font or a phone on its side leaves too little height.
        modifier.fillMaxSize().overMiniPlayer().background(Color.Black.copy(alpha = REMOTE_SCRIM))
            .listScroll(rememberScrollState()).padding(24.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PhoneCodeCard(
            qr = if (relay != null) relay.qr else listening?.qr,
            digits = if (relay != null) relay.code?.code.orEmpty() else listening?.pin.orEmpty(),
            untilMs = relay?.code?.untilMs,
            modifier = Modifier.focusRequester(cardFocus).focusable(),
        )
        Text(
            stringResource(remoteLine(state, viaService = relay != null)), style = stageText(LINE_TEXT, LINE_WEIGHT),
            color = StageColors.Text, maxLines = 4, overflow = Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.widthIn(max = LINE_MAX_W.mpx).padding(top = 24.mpx),
        )
        relay?.code?.typed?.let { key ->
            Text(
                stringResource(R.string.remote_setup_from_computer, key.chunked(TYPED_GROUP).joinToString(" ")),
                style = stageText(LINE_TEXT, LINE_WEIGHT), color = StageColors.Text, maxLines = 2, overflow = Ellipsis,
                modifier = Modifier.padding(top = 10.mpx),
            )
        }
        val problem = when (state) {
            is CompanionServerState.Failed -> state.failure.displayText()
            CompanionServerState.Locked -> companionLockedText()
            else -> null
        }
        if (problem != null && relay == null) {
            Text(
                problem, style = stageText(PROBLEM_TEXT, PROBLEM_WEIGHT), color = StageColors.Muted, maxLines = 2,
                overflow = Ellipsis, modifier = Modifier.padding(top = 10.mpx),
            )
        }
        // ▼ from the card: a fresh code when the one on screen was seen by someone it should not have been.
        // Without the service the same button asks it again.
        tv.own.owntv.ui.stage.StageButton(
            stringResource(if (relay != null) R.string.remote_new_code else R.string.settings_try_again),
            onClick = onNewCode, icon = OwnTVIcon.REFRESH, height = NEW_CODE_H.mpx, textSize = LINE_TEXT,
            modifier = Modifier.padding(top = 22.mpx).widthIn(min = NEW_CODE_W.mpx),
        )
    }
}

/**
 * The code the SkMate service gave, its QR and when it runs out; [code] null while one is on its way (the card
 * keeps its shape, a grey square and dashes in place of the QR and the digits).
 */
private class RelayShown(val code: PhoneRelay.Code?, val qr: Bitmap?)

/**
 * Takes a code from the SkMate service and waits on it for the phone; a code over (ten minutes, or used) is
 * replaced by a new one. Null while the service cannot be reached: the screen shows the TV's own server then.
 */
@Composable
private fun rememberPhoneRelay(round: Int, onPayload: (CompanionPayload) -> Unit): RelayShown? {
    var shown by remember { mutableStateOf<RelayShown?>(RelayShown(null, null)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences(RELAY_PREFS, android.content.Context.MODE_PRIVATE) }
    val shared: okhttp3.OkHttpClient = org.koin.compose.koinInject()
    val client = remember(shared) { PhoneRelay.client(shared) }
    val ways = remember { RelayWays(context.getSharedPreferences(WAYS_PREFS, android.content.Context.MODE_PRIVATE)) }
    var asked by remember { mutableIntStateOf(0) }
    LaunchedEffect(round) {
        // The code on screen stays while it lives (a reopened window shows the same QR); the button asks for a new one.
        if (round != asked) {
            asked = round
            PhoneRelay.save(prefs, null)
            shown = RelayShown(null, null)
        }
        while (true) {
            val code = PhoneRelay.restore(prefs, RELAY_MIN_LEFT_MS)
                // The TV's own server is offered while the service is asked once more.
                ?: PhoneRelay.codeOnceReachable(client, ways, onMiss = { shown = null })
                    .also { PhoneRelay.save(prefs, it) }
            val qr = withContext(Dispatchers.Default) { CompanionLink.renderQr(code.pageUrl) }
            shown = RelayShown(code, qr)
            while (System.currentTimeMillis() < code.untilMs) {
                val got = runCatching { PhoneRelay.wait(client, code) }
                    .getOrElse {
                        delay(RELAY_RETRY_SHORT_MS)
                        PhoneRelay.Wait.Nothing
                    }
                if (got is PhoneRelay.Wait.Got) {
                    PhoneRelay.save(prefs, null) // used: the next opening takes a new code
                    onPayload(got.payload)
                    return@LaunchedEffect
                }
                if (got == PhoneRelay.Wait.Gone) { PhoneRelay.save(prefs, null); break }
            }
        }
    }
    return shown
}

/**
 * The card on the TV: the QR on white, under it on the same white the six digits and, for a code of the
 * SkMate service, the minutes and seconds it still lives, running down each second.
 */
@Suppress("FunctionNaming")
@Composable
private fun PhoneCodeCard(qr: Bitmap?, digits: String, untilMs: Long?, modifier: Modifier = Modifier) {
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
        Text(
            digits.ifEmpty { LOADING_DIGITS }, style = stageText(REMOTE_PIN_TEXT, 700, 0.3.em),
            color = if (digits.isEmpty()) LoadingDash else CodeBlue,
            maxLines = 1, overflow = Ellipsis, modifier = Modifier.padding(top = 10.mpx),
        )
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

private val PanelText: Color @Composable get() = stageTone(Color(0xFFD3DCD8), StageColors.Body)
