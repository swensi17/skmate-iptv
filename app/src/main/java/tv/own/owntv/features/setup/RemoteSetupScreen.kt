package tv.own.owntv.features.setup

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.own.owntv.core.companion.PhoneRelay
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.tv.material3.Text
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
    // service cannot be reached the TV's own server is shown instead. New PIN takes a fresh code too.
    var relayRound by remember { mutableIntStateOf(0) }
    // What the service brings goes the page's own way (the form is filled from it).
    val companion: tv.own.owntv.core.companion.CompanionController = org.koin.compose.koinInject()
    val relay = rememberPhoneRelay(relayRound, companion::deliver)
    DisposableEffect(Unit) { onDispose { onStopListener() } }

    // The heading is drawn above the QR by [RemotePanel], so the help itself carries none.
    val help = SettingHelp(
        title = "",
        text = stringResource(R.string.settings_remote_details_note),
        hints = listOf(stringResource(R.string.common_back) to stringResource(R.string.settings_key_stop_back)),
    )
    val panel: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = { RemotePanel(state) }
    if (windowed) {
        val newPin = remember { FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(Unit) { delay(120); runCatching { newPin.requestFocus() } }
        CenterWindow(onDismiss = onBack, modifier = modifier, width = REMOTE_WINDOW_W.mpx) {
            Text(
                stringResource(R.string.setup_from_phone),
                style = stageText(30, 800, (-0.02f).em),
                color = StageColors.Text,
                maxLines = 1,
                overflow = Ellipsis,
            )
            // What to do with the code, in one line: without it the QR and the six digits meant nothing to a newcomer.
            Text(
                stringResource(if (relay != null) R.string.remote_setup_hint_relay else R.string.remote_setup_hint),
                style = stageText(18, 500), color = StageColors.Muted,
                maxLines = 3, overflow = Ellipsis, modifier = Modifier.padding(top = 10.mpx),
            )
            RemoteCode(relay, state, Modifier.padding(top = 20.mpx).align(Alignment.CenterHorizontally))
            val problem = when (state) {
                is CompanionServerState.Failed -> state.failure.displayText()
                CompanionServerState.Locked -> companionLockedText()
                else -> null
            }
            if (problem != null && relay == null) {
                Text(
                    problem, style = stageText(18, 500), color = StageColors.Muted, maxLines = 2,
                    overflow = Ellipsis, modifier = Modifier.padding(top = 16.mpx),
                )
            }
            Row(Modifier.padding(top = 20.mpx).align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
                tv.own.owntv.ui.stage.StageButton(
                    stringResource(R.string.settings_remote_new_pin),
                    onClick = { relayRound++; onStopListener(); onStartListener(CompanionLink.DEFAULT_PORT) },
                    modifier = Modifier.focusRequester(newPin),
                )
            }
        }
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
            onClick = { onStopListener(); onStartListener(CompanionLink.DEFAULT_PORT) },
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

/**
 * As the TV sync's code card: the QR on its white plate, the PIN under it in large accent digits, the address
 * under that, all centred. The plate is the code's quiet margin, so a camera still reads it.
 */
@Suppress("FunctionNaming")
@Composable
private fun RemoteCompact(state: CompanionServerState, modifier: Modifier = Modifier) {
    val listening = state as? CompanionServerState.Listening
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(REMOTE_QR.mpx).clip(RoundedCornerShape(18.mpx)).background(Color.White).padding(14.mpx)) {
            listening?.qr?.let { qr ->
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = stringResource(R.string.common_qr_code_companion_url),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Text(
            listening?.pin.orEmpty(),
            style = stageText(REMOTE_PIN_TEXT, 700, 0.3.em),
            color = stageAccent.accent,
            maxLines = 1,
            overflow = Ellipsis,
            modifier = Modifier.padding(top = 18.mpx),
        )
        Text(
            listening?.urls?.firstOrNull()?.removePrefix("http://")?.trimEnd('/').orEmpty(),
            style = stageText(REMOTE_URL_TEXT, REMOTE_URL_WEIGHT),
            color = StageColors.Muted,
            maxLines = 1,
            overflow = Ellipsis,
            modifier = Modifier.padding(top = 6.mpx),
        )
    }
}

/** The code the SkMate service gave, its QR (with the sk mark) and when it runs out. */
private class RelayShown(val code: PhoneRelay.Code, val qr: Bitmap?)

/**
 * Takes a code from the SkMate service and waits on it for the phone; a code over (ten minutes, or used) is
 * replaced by a new one. Null while the service cannot be reached: the screen shows the TV's own server then.
 */
@Composable
private fun rememberPhoneRelay(round: Int, onPayload: (CompanionPayload) -> Unit): RelayShown? {
    var shown by remember { mutableStateOf<RelayShown?>(null) }
    LaunchedEffect(round) {
        while (true) {
            val code = PhoneRelay.newCode()
            if (code == null) {
                shown = null
                delay(RELAY_RETRY_MS)
                continue
            }
            val qr = withContext(Dispatchers.Default) { CompanionLink.renderQr(code.pageUrl) }
            shown = RelayShown(code, qr)
            while (System.currentTimeMillis() < code.untilMs) {
                val got = runCatching { PhoneRelay.wait(code) }
                    .getOrElse {
                        delay(RELAY_RETRY_SHORT_MS)
                        PhoneRelay.Wait.Nothing
                    }
                if (got is PhoneRelay.Wait.Got) {
                    onPayload(got.payload)
                    return@LaunchedEffect
                }
                if (got == PhoneRelay.Wait.Gone) break
            }
        }
    }
    return shown
}

/** The service's code while it can be reached, else the TV's own server's. */
@Suppress("FunctionNaming")
@Composable
private fun RemoteCode(relay: RelayShown?, state: CompanionServerState, modifier: Modifier) {
    if (relay != null) RelayCard(relay, modifier) else RemoteCompact(state, modifier)
}

/** As the TV sync's code card: the QR, the six digits under it, a thin bar of the time left, the address. */
@Suppress("FunctionNaming")
@Composable
private fun RelayCard(relay: RelayShown, modifier: Modifier = Modifier) {
    val left by androidx.compose.runtime.produceState(1f, relay.code) {
        val total = (relay.code.untilMs - System.currentTimeMillis()).coerceAtLeast(1L).toFloat()
        while (true) {
            value = ((relay.code.untilMs - System.currentTimeMillis()) / total).coerceIn(0f, 1f)
            delay(RELAY_TICK_MS)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(REMOTE_QR.mpx).clip(RoundedCornerShape(18.mpx)).background(Color.White).padding(14.mpx)) {
            relay.qr?.let { qr ->
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = stringResource(R.string.common_qr_code_companion_url),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Text(
            relay.code.code, style = stageText(REMOTE_PIN_TEXT, 700, 0.3.em), color = stageAccent.accent,
            maxLines = 1, overflow = Ellipsis, modifier = Modifier.padding(top = 18.mpx),
        )
        // How long the code still lives, without words: a thin bar that runs down.
        Box(
            Modifier.padding(top = 8.mpx).width(RELAY_BAR_W.mpx).height(4.mpx).clip(RoundedCornerShape(2.mpx))
                .background(StageColors.Dim.copy(alpha = RELAY_TRACK_ALPHA)),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(left).background(stageAccent.accent))
        }
        Text(
            PhoneRelay.PAGE.removePrefix("https://").trimEnd('/'),
            style = stageText(REMOTE_URL_TEXT, REMOTE_URL_WEIGHT), color = StageColors.Muted,
            maxLines = 1, overflow = Ellipsis, modifier = Modifier.padding(top = 10.mpx),
        )
    }
}

private const val RELAY_RETRY_MS = 30_000L
private const val RELAY_RETRY_SHORT_MS = 5_000L
private const val RELAY_TICK_MS = 1_000L
private const val RELAY_BAR_W = 240
private const val RELAY_TRACK_ALPHA = 0.3f

private const val REMOTE_WINDOW_W = 620
private const val REMOTE_QR = 280
private const val REMOTE_URL_TEXT = 20
private const val REMOTE_URL_WEIGHT = 600
private const val REMOTE_PIN_TEXT = 52
private val Ellipsis = androidx.compose.ui.text.style.TextOverflow.Ellipsis

private val PanelText: Color @Composable get() = stageTone(Color(0xFFD3DCD8), StageColors.Body)
