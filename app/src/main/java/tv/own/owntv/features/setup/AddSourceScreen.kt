package tv.own.owntv.features.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.focus.focusRequester
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.textColumn
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.stageText
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionPayload
import tv.own.owntv.core.companion.PlaylistInput
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.HlsSupport
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.parser.HlsProbe
import tv.own.owntv.core.parser.HlsTest
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.setup.addingText
import tv.own.owntv.core.sync.M3uContent
import tv.own.owntv.core.sync.SyncScopeChoice
import tv.own.owntv.core.util.FriendlySyncFailure
import tv.own.owntv.core.util.classifySyncFailure
import tv.own.owntv.features.settings.PickerDialog
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageAction
import tv.own.owntv.features.settings.StageActionColumn
import tv.own.owntv.features.settings.StageFieldRow
import tv.own.owntv.features.settings.StageFormPage
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.features.settings.StageSettingsHeading
import androidx.compose.ui.focus.focusProperties
import tv.own.owntv.features.settings.SourceTestDialog
import tv.own.owntv.features.settings.SourceTestUi
import tv.own.owntv.core.repository.SourceTester
import tv.own.owntv.core.setup.MAG_USER_AGENTS
import tv.own.owntv.core.setup.PlaylistNames
import tv.own.owntv.core.setup.displayText
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.DayStepperDialog

internal enum class SourceKind { XTREAM, M3U, STALKER }

/** UI state of the Xtream "Test HLS support" probe. Local to this screen — the probe is one short
 *  request and saves nothing unless the source already exists. */
private sealed interface HlsTestUi {
    data object Idle : HlsTestUi
    data object Testing : HlsTestUi
    data class Complete(val test: HlsTest) : HlsTestUi
    data class Failed(val rawMessage: String) : HlsTestUi
}


@Composable
fun AddSourceScreen(
    onStartXtream: (
        name: String,
        server: String,
        user: String,
        pass: String,
        userAgent: String,
        referer: String,
        epgUrl: String,
        autoRefresh: PlaylistRefresh,
        live: SyncScopeChoice,
        movies: SyncScopeChoice,
        series: SyncScopeChoice,
        isDefault: Boolean,
        preferHls: Boolean,
    ) -> Unit,
    onStartM3u: (
        name: String, url: String, userAgent: String, referer: String, epgUrl: String,
        autoRefresh: PlaylistRefresh, isDefault: Boolean, content: M3uContent,
    ) -> Unit,
    // The last submission from the Remote companion screen, retained as a StateFlow so it survives the
    // Remote → Manual hand-off (this screen mounts after the remote browser posted). When present, the matching
    // type is selected and the fields pre-filled; the user then presses Start Import. Consumed once via
    // [onRemotePayloadConsumed] so it can't re-fill a later, unrelated Manual add.
    remotePayload: kotlinx.coroutines.flow.StateFlow<CompanionPayload?>? = null,
    onRemotePayloadConsumed: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initial: SourceEntity? = null,
    initialAutoRefresh: PlaylistRefresh = PlaylistRefresh.OFF,
    initialIsDefault: Boolean = false,
    showDefaultToggle: Boolean = true,
    // Stalker portal. Null = the Stalker option is hidden (e.g. the setup wizard).
    onStartStalker: ((
        name: String,
        portalUrl: String,
        mac: String,
        serialNumber: String,
        deviceId: String,
        deviceId2: String,
        signature: String,
        login: String,
        password: String,
        userAgent: String,
        referer: String,
        autoRefresh: PlaylistRefresh,
        isDefault: Boolean,
        live: SyncScopeChoice,
        movies: SyncScopeChoice,
        series: SyncScopeChoice,
    ) -> Unit)? = null,
) {
    val editing = initial != null
    // A new source's form comes back as it was left after a failed import: retyping a long address on a
    // remote to fix one letter was the worst part of a mistake.
    val draft = if (editing) null else AddSourceDraft.last
    // Adding asks only what the source cannot work without; everything else keeps its default and is
    // changed later by editing the source in Settings, where the whole form is shown.
    val full = editing
    var kind by remember {
        mutableStateOf(
            when (initial?.type) {
                SourceType.M3U -> SourceKind.M3U
                SourceType.STALKER -> SourceKind.STALKER
                // A new source starts on M3U, the commonest kind of playlist (or where the last try left it).
                null -> draft?.kind ?: SourceKind.M3U
                else -> SourceKind.XTREAM
            },
        )
    }
    var name by remember(initial) { mutableStateOf(initial?.name ?: draft?.name ?: "") }
    var server by remember(initial) { mutableStateOf(initial.urlIf(SourceType.XTREAM) ?: draft?.server ?: "") }
    var username by remember(initial) { mutableStateOf(initial?.username ?: draft?.username ?: "") }
    var password by remember(initial) { mutableStateOf(initial?.password ?: draft?.password ?: "") }
    var fileName by remember { mutableStateOf<String?>(null) }
    var m3uUrl by remember(initial) { mutableStateOf(initial.urlIf(SourceType.M3U) ?: draft?.m3uUrl ?: "") }
    var portalUrl by remember(initial) { mutableStateOf(initial.urlIf(SourceType.STALKER) ?: draft?.portalUrl ?: "") }
    var mac by remember(initial) { mutableStateOf(initial?.mac ?: draft?.mac ?: "") }

    var stalkerSerialNumber by remember(initial) { mutableStateOf(initial?.stalkerSerialNumber ?: "") }
    var stalkerDeviceId by remember(initial) { mutableStateOf(initial?.stalkerDeviceId ?: "") }
    var stalkerDeviceId2 by remember(initial) { mutableStateOf(initial?.stalkerDeviceId2 ?: "") }
    var stalkerSignature by remember(initial) { mutableStateOf(initial?.stalkerSignature ?: "") }
    var showUaPresetPicker by remember { mutableStateOf(false) }
    var epgUrl by remember(initial) { mutableStateOf(initial?.epgUrl ?: "") }
    var userAgent by remember(initial) { mutableStateOf(initial?.userAgent ?: "") }
    var referer by remember(initial) { mutableStateOf(initial?.httpReferer ?: "") }
    // A new source refreshes itself every day unless the caller says otherwise; the full form
    // (editing from Settings) shows and changes it.
    var autoRefresh by remember(initialAutoRefresh) {
        mutableStateOf(if (initial == null && initialAutoRefresh.mode == PlaylistAutoRefresh.OFF) PlaylistRefresh(PlaylistAutoRefresh.MANUAL, 1) else initialAutoRefresh)
    }
    var isDefault by remember(initialIsDefault) { mutableStateOf(initialIsDefault) }
    var preferHls by remember(initial) { mutableStateOf(initial?.preferHls == true) }
    // Edit: On(=Now)/Off from persisted flags. Add: default all Now for Xtream; Stalker defaults
    // Live Now + Movies/Series Later when the kind switches (see LaunchedEffect below).
    var syncLive by remember(initial) {
        mutableStateOf(if (initial?.syncLive == false) SyncScopeChoice.Off else SyncScopeChoice.Now)
    }
    var syncMovies by remember(initial) {
        mutableStateOf(if (initial?.syncMovies == false) SyncScopeChoice.Off else SyncScopeChoice.Now)
    }
    var syncSeries by remember(initial) {
        mutableStateOf(if (initial?.syncSeries == false) SyncScopeChoice.Off else SyncScopeChoice.Now)
    }
    var m3uContent by remember(initial) {
        mutableStateOf(if (editing) M3uContent.of(initial) else draft?.content ?: M3uContent.AUTO)
    }
    var hasRemoteStalkerScopes by remember { mutableStateOf(false) }
    var showAutoRefreshPicker by remember { mutableStateOf(false) }
    var showManualDaysPicker by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val startImportFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    // Profile-wide "hide new categories on sync" default. Written straight to
    // DataStore — no callback signature change — so it lands on the ACTIVE profile at add time. The row
    // is only shown while ADDING (an edit re-syncs nothing new) and only when a profile exists (the
    // setup wizard may still be profile-less; the value defaults to off there).
    val settings: SettingsRepository = koinInject()
    val profileDao: ProfileDao = koinInject()
    val scope = rememberCoroutineScope()
    var hideNewCatsProfile by remember { mutableStateOf(-1L) }
    LaunchedEffect(Unit) {
        val preferred = settings.activeProfileId.first()
        hideNewCatsProfile = profileDao.resolveExistingProfileId(preferred) ?: -1L
    }
    val hideNewCats by settings.hideNewCategoriesDefault(hideNewCatsProfile)
        .collectAsStateWithLifecycle(initialValue = false)

    // ---- "Test HLS support" (Xtream) ----
    // A panel's `allowed_output_formats` is a claim, and a common one to get wrong in both directions,
    // so the button also *requests* an `.m3u8` channel and reads the answer. Driven from here rather
    // than a ViewModel so both hosts (the setup wizard and Settings › Sources & guide › Playlists) get it without
    // duplicating the plumbing — it's one short request that stores nothing unless the source exists.
    val xtreamClient: XtreamClient = koinInject()
    val channelDao: ChannelDao = koinInject()
    val sourceDao: SourceDao = koinInject()
    var hlsTest by remember { mutableStateOf<HlsTestUi>(HlsTestUi.Idle) }
    // A tested verdict outranks whatever the last sync recorded, so the note under the toggle updates
    // right away — including while ADDING, where there is no row to write to yet.
    var testedSupport by remember(initial) { mutableStateOf<HlsSupport?>(null) }
    // A verdict belongs to the credentials it was measured against. Editing any of them drops it —
    // a green "HLS works" sitting next to a server URL it never tested is worse than no answer.
    LaunchedEffect(server, username, password) {
        hlsTest = HlsTestUi.Idle
        testedSupport = null
    }

    // ---- "Test connection" (all three source types) ----
    // Runs against what is TYPED, not what is saved, so an account can be checked while adding it.
    // Read-only: it asks the provider for its account status and stores nothing.
    val sourceTester: SourceTester = koinInject()
    var sourceTest by remember { mutableStateOf<SourceTestUi?>(null) }
    // True while the "this stops playback and takes a while" confirmation is up.
    var confirmMeasure by remember { mutableStateOf(false) }
    // Cancelling this closes the probe's streams — it releases them in a `finally` — so Skip hands
    // the provider's connections straight back instead of leaving them held.
    var measureJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val connectionLimits: tv.own.owntv.core.live.ConnectionLimits = koinInject()
    val player: tv.own.owntv.player.OwnTVPlayer = koinInject()
    val livePreview: tv.own.owntv.player.LivePreviewEngine = koinInject()
    val enginePool: tv.own.owntv.player.LiveEnginePool = koinInject()

    fun formSource(): SourceEntity {
        fun opt(value: String) = value.trim().takeIf { it.isNotBlank() }
        val ua = opt(userAgent)
        val ref = opt(referer)
        return when (kind) {
            SourceKind.XTREAM -> SourceEntity(
                id = initial?.id ?: 0L, name = name, type = SourceType.XTREAM,
                url = PlaylistInput.typed(server), username = username.trim(), password = password,
                userAgent = ua, httpReferer = ref,
            )
            SourceKind.M3U -> SourceEntity(
                id = initial?.id ?: 0L, name = name, type = SourceType.M3U,
                url = PlaylistInput.typed(m3uUrl), userAgent = ua, httpReferer = ref,
            )
            SourceKind.STALKER -> SourceEntity(
                id = initial?.id ?: 0L, name = name, type = SourceType.STALKER,
                url = portalUrl.trim(), mac = mac.trim(),
                stalkerSerialNumber = opt(stalkerSerialNumber),
                stalkerDeviceId = opt(stalkerDeviceId),
                stalkerDeviceId2 = opt(stalkerDeviceId2),
                stalkerSignature = opt(stalkerSignature),
                username = opt(username), password = password.takeIf { it.isNotEmpty() },
                userAgent = ua,
                httpReferer = ref,
            )
        }
    }

    /**
     * The credentials check: one short request, and the reason this button exists before saving.
     *
     * It does *not* measure the connection limit. There is no playlist row to store an answer
     * against yet, and the first sync measures it anyway — so doing it here would spend two minutes
     * and two connections producing a number that is thrown away.
     */
    fun runSourceTest() {
        val probe = formSource()
        val label = name.ifBlank { probe.url }
        sourceTest = SourceTestUi.Running(label)
        scope.launch {
            val result = sourceTester.test(probe)
            // Dismissed while the request was in flight — don't reopen the dialog behind the user.
            if (sourceTest != null) sourceTest = SourceTestUi.Done(label, result)
        }
    }

    /**
     * Measure the limit from the edit form, for a playlist that already exists.
     *
     * Offered only when editing, because the result is saved against the playlist's row. Playback is
     * stopped first and the user has already agreed to the warning that says so.
     */
    fun runConnectionMeasurement() {
        val source = initial ?: return
        val label = name.ifBlank { source.url }
        measureJob?.cancel()
        measureJob = scope.launch {
            runCatching { player.stop() }
            runCatching { livePreview.stop() }
            runCatching { enginePool.releaseAll() }
            sourceTest = SourceTestUi.Measuring(label, tv.own.owntv.core.live.ProbeProgress(1, 1, tv.own.owntv.core.live.MAX_PROBE_STREAMS))
            val limit = connectionLimits.measureAndStore(source, force = true) { progress ->
                if (sourceTest is SourceTestUi.Measuring) sourceTest = SourceTestUi.Measuring(label, progress)
            }
            val result = sourceTester.test(source)
            if (sourceTest != null) sourceTest = SourceTestUi.Done(label, result, limit)
        }
    }

    fun runHlsTest() {
        hlsTest = HlsTestUi.Testing
        scope.launch {
            val probeSource = SourceEntity(
                id = initial?.id ?: 0L,
                name = name,
                type = SourceType.XTREAM,
                url = server.trim(),
                username = username.trim(),
                password = password,
                userAgent = userAgent.trim().takeIf { it.isNotBlank() },
            )
            // Stream ids belong to the panel that issued them, so a saved channel is only a valid
            // shortcut while the form still points at the same account.
            val sameAccount = initial != null && initial.type == SourceType.XTREAM &&
                initial.url.trim() == probeSource.url &&
                initial.username?.trim() == probeSource.username &&
                initial.password == probeSource.password
            val result = try {
                val known = if (sameAccount && probeSource.id > 0) channelDao.anyRemoteId(probeSource.id) else null
                xtreamClient.testHlsSupport(probeSource, known)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Exception) {
                hlsTest = HlsTestUi.Failed(e.message ?: e.javaClass.simpleName)
                return@launch
            }
            hlsTest = HlsTestUi.Complete(result)
            // Only a decisive probe is worth storing. "Busy" and "couldn't verify" fall back to the
            // panel's claim for the wording, but must not overwrite an earlier proven answer.
            val proven = when (result.probe) {
                HlsProbe.Served -> HlsSupport.SUPPORTED
                is HlsProbe.NotServed -> HlsSupport.UNSUPPORTED
                else -> null
            }
            testedSupport = proven ?: result.declared?.let(HlsSupport::of) ?: HlsSupport.UNKNOWN
            if (proven != null && sameAccount && probeSource.id > 0) {
                sourceDao.updateHlsSupport(probeSource.id, proven)
            }
        }
    }

    // Pre-fill from a Remote (companion) submission handed off by the host. StateFlow replays its
    // current value to this new collector, so the payload posted before this screen mounted still lands.
    LaunchedEffect(remotePayload) {
        remotePayload?.collect { payload ->
            if (payload == null || editing) return@collect
            name = payload.name.ifBlank { PlaylistNames.ofFile(payload.playlistFileName) }
            userAgent = payload.userAgent
            epgUrl = payload.epgUrl
            isDefault = payload.isDefault
            autoRefresh = PlaylistRefresh.parse(payload.autoRefresh)
            when (payload.type) {
                SourceType.M3U -> {
                    hasRemoteStalkerScopes = false
                    m3uUrl = payload.server
                    kind = SourceKind.M3U
                }
                SourceType.STALKER -> {
                    portalUrl = payload.portalUrl
                    mac = payload.mac
                    stalkerSerialNumber = payload.serialNumber
                    stalkerDeviceId = payload.deviceId
                    stalkerDeviceId2 = payload.deviceId2
                    stalkerSignature = payload.signature
                    syncLive = payload.syncLive
                    syncMovies = payload.syncMovies
                    syncSeries = payload.syncSeries
                    hasRemoteStalkerScopes = true
                    kind = SourceKind.STALKER
                }
                else -> {
                    server = payload.server
                    username = payload.user
                    password = payload.pass
                    syncLive = payload.syncLive
                    syncMovies = payload.syncMovies
                    syncSeries = payload.syncSeries
                    hasRemoteStalkerScopes = false
                    kind = SourceKind.XTREAM
                }
            }
            onRemotePayloadConsumed() // one-shot: don't re-fill a later, unrelated Manual add
            runCatching { kotlinx.coroutines.delay(150); startImportFocus.requestFocus() }
        }
    }

    // Stalker add defaults: Live Now, Movies/Series Later (VOD has no bulk endpoint). Skip when
    // editing, retrying a failed add, or applying explicit choices from a remote Stalker payload.
    LaunchedEffect(kind, initial, hasRemoteStalkerScopes) {
        if (initial != null || kind != SourceKind.STALKER || hasRemoteStalkerScopes) return@LaunchedEffect
        if (syncLive == SyncScopeChoice.Now && syncMovies == SyncScopeChoice.Now && syncSeries == SyncScopeChoice.Now) {
            syncMovies = SyncScopeChoice.Later
            syncSeries = SyncScopeChoice.Later
        }
    }

    val showContentToggles = kind == SourceKind.XTREAM || kind == SourceKind.STALKER
    val hasAnySectionOn = syncLive != SyncScopeChoice.Off || syncMovies != SyncScopeChoice.Off || syncSeries != SyncScopeChoice.Off
    val macValid = tv.own.owntv.core.stalker.StalkerClient.canonicalizeMac(mac) != null
    // What is wrong with what was typed, shown in red under the form; nothing for an empty field.
    val hasScheme = { url: String -> url.contains("://") }
    val errorScheme = stringResource(R.string.setup_error_address_scheme)
    val errorForeign = stringResource(R.string.setup_error_foreign_link)
    val errorPortal = stringResource(R.string.setup_error_portal_address)
    val errorMac = stringResource(R.string.setup_error_mac, stringResource(R.string.setup_mac_invalid))
    val errors = when (kind) {
        SourceKind.XTREAM -> listOfNotNull(
            errorForeign.takeIf { PlaylistInput.isForeign(server) }
                ?: errorScheme.takeIf { server.isNotBlank() && !hasScheme(PlaylistInput.typed(server)) },
        )
        SourceKind.M3U -> listOfNotNull(
            errorForeign.takeIf { PlaylistInput.isForeign(m3uUrl) } ?: errorScheme.takeIf {
                m3uUrl.isNotBlank() && !m3uUrl.startsWith("/") && !hasScheme(PlaylistInput.typed(m3uUrl))
            },
        )
        SourceKind.STALKER -> listOfNotNull(
            errorPortal.takeIf { portalUrl.isNotBlank() && !tv.own.owntv.core.stalker.StalkerClient.isValidPortalUrl(portalUrl) },
            errorMac.takeIf { mac.isNotBlank() && !macValid },
        )
    }
    // The portal's two fields say what is wrong right under themselves, not at the foot of a long form.
    val inlineErrors = if (kind == SourceKind.STALKER) setOf(errorPortal, errorMac) else emptySet()
    // The source is checked on its own once the address (and the login) look complete: a short pause
    // after the last keystroke, then the same request "Test connection" makes. A green check in the
    // address field means it answered; otherwise the reason shows in red under the form, and import
    // stays off until the check passes.
    val localFile = kind == SourceKind.M3U && m3uUrl.startsWith("/")
    val checkReady = !editing && errors.isEmpty() && !localFile && when (kind) {
        SourceKind.XTREAM -> server.isNotBlank() && username.isNotBlank() && password.isNotBlank()
        SourceKind.M3U -> m3uUrl.isNotBlank()
        SourceKind.STALKER -> portalUrl.isNotBlank() && mac.isNotBlank()
    }
    val connectivity: tv.own.owntv.core.network.ConnectivityObserver = koinInject()
    var check by remember { mutableStateOf<SourceCheck>(SourceCheck.Idle) }
    LaunchedEffect(kind, m3uUrl, server, username, password, portalUrl, mac, userAgent, checkReady) {
        check = SourceCheck.Idle
        if (!checkReady) return@LaunchedEffect
        kotlinx.coroutines.delay(CheckPauseMs)
        check = SourceCheck.Checking
        // A first request often meets a server still waking up (or Wi-Fi just reconnected), and failing
        // it at once said "wrong playlist" about one that was fine — retyping a letter only re-ran it.
        // Unreachable is tried again twice before it is reported; a login or expiry answer is final.
        var r: tv.own.owntv.core.repository.SourceTestResult? = null
        for (attempt in 0 until CheckAttempts) {
            if (attempt > 0) kotlinx.coroutines.delay(CheckRetryMs)
            r = runCatching { sourceTester.test(formSource()) }.getOrNull()
            // Typed over meanwhile: this answer is about the old address and must not land on the new check.
            ensureActive()
            if (r != null && r !is tv.own.owntv.core.repository.SourceTestResult.Unreachable) break
        }
        check = when (r) {
            is tv.own.owntv.core.repository.SourceTestResult.Ok -> SourceCheck.Ok
            is tv.own.owntv.core.repository.SourceTestResult.AuthFailed -> SourceCheck.Failed(R.string.setup_error_login)
            is tv.own.owntv.core.repository.SourceTestResult.Expired -> SourceCheck.Failed(R.string.setup_error_expired)
            tv.own.owntv.core.repository.SourceTestResult.NotPlaylist ->
                SourceCheck.Failed(R.string.setup_error_not_playlist)
            is tv.own.owntv.core.repository.SourceTestResult.Denied -> SourceCheck.Failed(R.string.setup_error_denied)
            is tv.own.owntv.core.repository.SourceTestResult.Unreachable -> SourceCheck.Failed(
                R.string.setup_error_unreachable, classifySyncFailure(r.detail, connectivity.isOnlineNow()),
            )
            null -> SourceCheck.Failed(R.string.setup_error_unreachable)
        }
    }
    val checkError = (check as? SourceCheck.Failed)?.let {
        it.cause?.addingText(LocalContext.current.resources) ?: stringResource(it.message)
    }
    val checkMark: @Composable () -> Unit = {
        when (check) {
            SourceCheck.Ok -> OwnTVIcon(OwnTVIcon.CHECK, CheckGreen, Modifier.size(28.mpx))
            is SourceCheck.Failed -> OwnTVIcon(OwnTVIcon.CLOSE, StageColors.Danger, Modifier.size(26.mpx))
            SourceCheck.Checking -> Text(stringResource(R.string.setup_testing), style = stageText(16, 600), color = StageColors.Dim, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            SourceCheck.Idle -> Unit
        }
    }
    // An M3U link the quick probe could not confirm may still sync: some servers answer the full
    // download and not a short probe, or only through the user's VPN. The error stays on screen.
    val m3uTried = kind == SourceKind.M3U && check is SourceCheck.Failed
    val canStart = errors.isEmpty() && (editing || localFile || check == SourceCheck.Ok || m3uTried) && when (kind) {
        SourceKind.XTREAM -> server.isNotBlank() && username.isNotBlank() && password.isNotBlank() && hasAnySectionOn
        SourceKind.M3U -> m3uUrl.isNotBlank()
        SourceKind.STALKER -> tv.own.owntv.core.stalker.StalkerClient.isValidPortalUrl(portalUrl) && macValid && hasAnySectionOn
    }

    val canTest = when (kind) {
        SourceKind.XTREAM -> server.isNotBlank() && username.isNotBlank() && password.isNotBlank()
        SourceKind.M3U -> m3uUrl.isNotBlank() && !m3uUrl.startsWith("/")
        SourceKind.STALKER -> tv.own.owntv.core.stalker.StalkerClient.isValidPortalUrl(portalUrl) && macValid
    }

    // Left empty, a new playlist is called as the field shows: its kind, with a number when there is one already.
    val kindName = stringResource(
        when (kind) {
            SourceKind.M3U -> R.string.setup_name_default_playlist
            SourceKind.XTREAM -> R.string.setup_default_iptv
            SourceKind.STALKER -> R.string.setup_default_portal
        },
    )
    val takenNames by produceState(emptyList<String>()) {
        value = runCatching { sourceDao.getAllOnce().map { it.name } }.getOrDefault(emptyList())
    }
    val ownName = remember(kindName, takenNames) { PlaylistNames.free(kindName, takenNames) }

    // Every field is a row (label + value or placeholder, OK = keyboard); Start import sits in the
    // panel, reached with ▶ from any row.
    val submit = {
        // Kept only for this try: a failed import brings the form back filled in; a success, or leaving the
        // form, forgets it — the password is never held for a later form or another profile.
        if (!editing) {
            AddSourceDraft.last =
                AddSourceDraft(kind, name, server, username, password, m3uUrl, portalUrl, mac, m3uContent)
        }
        val called = if (editing) name else name.ifBlank { ownName }
        when (kind) {
            SourceKind.XTREAM -> onStartXtream(
                called, PlaylistInput.typed(server), username, password, userAgent, referer, epgUrl, autoRefresh,
                syncLive, syncMovies, syncSeries, isDefault, preferHls,
            )
            SourceKind.M3U ->
                onStartM3u(
                    called, PlaylistInput.typed(m3uUrl), userAgent, referer, epgUrl, autoRefresh, isDefault, m3uContent,
                )
            SourceKind.STALKER -> onStartStalker?.invoke(
                called, portalUrl, mac, stalkerSerialNumber, stalkerDeviceId, stalkerDeviceId2,
                stalkerSignature, username, password, userAgent, referer, autoRefresh, isDefault,
                syncLive, syncMovies, syncSeries,
            )
        }
    }
    val pageTitle = stringResource(if (editing) R.string.setup_edit_source else R.string.settings_add_type_here)
    val parent = stringResource(if (editing) R.string.settings_playlists else R.string.setup_add_source)
    val ok = stringResource(R.string.common_ok)
    val back = stringResource(R.string.common_back)
    val fieldHelp = stringResource(R.string.settings_form_field_help)
    // TV-box look: the same barely rounded corners as every other button.
    val submitShape = if (tv.own.owntv.features.shell.TvBoxNav) {
        tv.own.owntv.ui.stage.FocusBarShape
    } else {
        RoundedCornerShape(16.mpx)
    }
    val submitLabel = stringResource(if (editing) R.string.setup_update_source_save else R.string.setup_start_import)
    // The panel's button: only while the form can be sent, so ▶ never lands on a dead control.
    val submitButton: @Composable () -> Unit = {
        if (canStart) StageActionColumn(listOf(StageAction(OwnTVIcon.DOWNLOADS, submitLabel, { submit() })), back = null, first = startImportFocus)
    }
    val toSubmit = Modifier.focusProperties { right = startImportFocus }
    // ▶ reaches the panel's button from any row; said in the keys while the button is there.
    val submitHint = if (canStart) "▶" to submitLabel else null
    fun help(title: String, text: String, keys: List<Pair<String, String>>) =
        SettingHelp(title, text, hints = if (submitHint != null) keys.dropLast(1) + submitHint + keys.last() else keys, extra = submitButton)
    val openKeys = listOf(ok to stringResource(R.string.settings_key_open), back to parent)
    val changeKeys = listOf(ok to stringResource(R.string.settings_key_change), back to parent)
    val switchKeys = listOf(ok to stringResource(R.string.settings_key_switch), back to parent)

    @Composable
    fun field(
        label: String,
        value: String,
        onChange: (String) -> Unit,
        placeholder: String = "",
        password: Boolean = false,
        keyboardType: KeyboardType = KeyboardType.Text,
        about: String? = null,
        modifier: Modifier = Modifier,
        trailing: (@Composable () -> Unit)? = null,
    ) = StageFieldRow(
        icon = OwnTVIcon.PENCIL,
        label = label,
        value = value,
        onValueChange = onChange,
        help = SettingHelp(label, listOfNotNull(about, fieldHelp).joinToString(" "), extra = submitButton),
        placeholder = placeholder,
        password = password,
        keyboardType = keyboardType,
        backLabel = parent,
        submitHint = submitHint,
        modifier = modifier.then(toSubmit),
        trailing = trailing,
    )

    @Composable
    fun nameField() = field(
        stringResource(R.string.setup_source_name_optional), name, { name = it },
        placeholder = if (full) kindName else ownName,
    )

    // Asked when adding too: some servers let in only the player they know, and such a playlist failed its first
    // download before there was a source to edit.
    @Composable
    fun agentField() = field(
        stringResource(R.string.setup_user_agent_optional), userAgent, { userAgent = it },
        placeholder = stringResource(R.string.setup_user_agent_example),
    )

    // A link copied on the TV (or sent to it) goes into the field with one press: a remote has no Ctrl+V.
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    @Composable
    fun pasteRow(current: String, onPaste: (String) -> Unit) {
        val copied = remember(current) { clipboard.getText()?.text?.trim()?.takeIf { it.contains("://") && it != current.trim() } }
        if (copied != null) {
            StageSettingRow(
                icon = OwnTVIcon.DOWNLOADS,
                title = stringResource(R.string.setup_paste_link),
                desc = copied,
                value = null,
                onClick = { onPaste(copied) },
                modifier = toSubmit,
            )
        }
    }

    Box(modifier.fillMaxSize()) {
    StageFormPage(
        parents = listOf(parent),
        title = pageTitle,
        icon = when (kind) {
            SourceKind.XTREAM -> OwnTVIcon.PERSON
            SourceKind.STALKER -> OwnTVIcon.LIVE_TV
            SourceKind.M3U -> OwnTVIcon.PLAYLIST
        },
        description = stringResource(
            if (editing) R.string.setup_edit_source_description else R.string.setup_byo_source_description,
        ),
        onBack = { AddSourceDraft.clear(); onBack() },
        rowsFocus = firstFocus,
        footer = {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.mpx)) {
            (errors.filterNot { it in inlineErrors } + listOfNotNull(checkError)).forEach { error ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
                    // Calm, as every other hint in the app: the line says what to fix, red only alarmed.
                    OwnTVIcon(OwnTVIcon.INFO, StageColors.Muted, Modifier.size(24.mpx))
                    Text(error, style = stageText(18, 600), color = StageColors.Text)
                }
            }
            // The form's one button, under the rows; dim and out of the focus path until the form can be sent.
            tv.own.owntv.ui.stage.StageSurface(
                onClick = { submit() },
                radius = if (tv.own.owntv.features.shell.TvBoxNav) 4.mpx else 16.mpx,
                focusStyle = tv.own.owntv.ui.stage.StageFocus.NONE,
                enabled = canStart,
                idle = Modifier.background(
                    if (canStart) StageColors.Text else StageColors.Text.copy(alpha = 0.08f),
                    submitShape,
                ),
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(440.textColumn()).height(76.mpx).focusRequester(startImportFocus),
            ) { focused ->
                if (focused) {
                    Box(
                        Modifier.matchParentSize().background(tv.own.owntv.ui.theme.liveAccent, submitShape)
                            .chosenFocusRing(true, plain = androidx.compose.ui.graphics.Color.White),
                    )
                }
                // Over the text-coloured fill the label takes the page colour, so it reads in both themes.
                val tint = when {
                    focused -> androidx.compose.ui.graphics.Color.White
                    canStart -> tv.own.owntv.ui.theme.LocalStagePalette.current.page
                    else -> StageColors.Dim
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
                    OwnTVIcon(OwnTVIcon.DOWNLOADS, tint, Modifier.size(textIcon(26.mpx)))
                    Text(submitLabel, style = stageText(22, 800), color = tint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
          }
        },
    ) {
        // Type: locked while editing (a source can't change its type).
        // M3U first: it is the default and the commonest.
        val kinds = listOfNotNull(SourceKind.M3U, SourceKind.XTREAM, SourceKind.STALKER.takeIf { onStartStalker != null })
        val kindLabels = kinds.map {
            stringResource(
                when (it) {
                    SourceKind.XTREAM -> R.string.setup_xtream
                    SourceKind.M3U -> R.string.setup_m3u
                    SourceKind.STALKER -> R.string.setup_stalker_mac
                },
            )
        }
        val typeTitle = stringResource(R.string.settings_source_type)
        StageSettingRow(
            icon = OwnTVIcon.LIST,
            title = typeTitle,
            desc = stringResource(R.string.settings_line_source_type),
            value = if (editing) SettingValue.Action(kindLabels[kinds.indexOf(kind)]) else SettingValue.Segmented(kindLabels, kinds.indexOf(kind)),
            onClick = { if (!editing) kind = kinds[(kinds.indexOf(kind) + 1) % kinds.size] },
            onStep = if (editing) null else { step -> kind = kinds[(kinds.indexOf(kind) + step).coerceIn(0, kinds.lastIndex)] },
            help = help(
                typeTitle,
                stringResource(if (editing) R.string.setup_edit_source_description else R.string.setup_byo_source_description),
                if (editing) listOf(back to parent) else listOf("◀ ▶" to stringResource(R.string.settings_key_change), back to parent),
            ),
        )
        if (full) nameField()

        when (kind) {
            SourceKind.XTREAM -> {
                // A whole "M3U" link pasted here (get.php?username=…&password=…) is the account itself: it is
                // split into server, user name and password, the way most people are handed it.
                field(stringResource(R.string.setup_server_url), server, { typed ->
                    val link = tv.own.owntv.core.parser.XtreamM3uLink.parse(typed)
                    if (link == null) {
                        server = typed
                    } else {
                        server = link.server
                        username = link.username
                        password = link.password
                    }
                }, placeholder = stringResource(R.string.setup_server_example), keyboardType = KeyboardType.Uri,
                    trailing = checkMark,
                )
                pasteRow(server) { pasted ->
                    val link = tv.own.owntv.core.parser.XtreamM3uLink.parse(pasted)
                    if (link == null) {
                        server = pasted
                    } else {
                        server = link.server
                        username = link.username
                        password = link.password
                    }
                }
                field(stringResource(R.string.setup_username), username, { username = it })
                field(stringResource(if (editing) R.string.setup_password_keep else R.string.setup_password), password, { password = it }, password = true)
                if (!full) {
                    nameField()
                    agentField()
                }
            }
            SourceKind.M3U -> {
                field(
                    stringResource(R.string.setup_playlist_url_local_file), m3uUrl, { m3uUrl = it },
                    placeholder = stringResource(R.string.setup_playlist_example), keyboardType = KeyboardType.Uri,
                    about = stringResource(R.string.settings_help_playlist_url), trailing = checkMark,
                )
                pasteRow(m3uUrl) { m3uUrl = it }
                if (!full) {
                    nameField()
                    agentField()
                }
                M3uContentRow(m3uContent, { m3uContent = it }, toSubmit) { title, text ->
                    help(title, text, changeKeys)
                }
                // Playlist files on the TV are listed right here, like any other choice in the form: Android TV
                // has no system file picker, and a separate file browser window was one step too many.
                LocalPlaylistRows(
                    selected = m3uUrl,
                    onPick = { file ->
                        m3uUrl = file.absolutePath
                        // The name follows the file until it is typed over.
                        val called = PlaylistNames.ofFile(file.name)
                        if (name.isBlank() || name == fileName) name = called
                        fileName = called
                    },
                    modifier = toSubmit,
                )
            }
            SourceKind.STALKER -> {
                field(stringResource(R.string.setup_portal_url), portalUrl, { portalUrl = it }, placeholder = stringResource(R.string.setup_portal_example), keyboardType = KeyboardType.Uri, trailing = checkMark)
                pasteRow(portalUrl) { portalUrl = it }
                fieldError(errorPortal.takeIf { it in errors })
                field(
                    stringResource(R.string.setup_mac_address), mac, { mac = it },
                    placeholder = stringResource(R.string.setup_mac_example),
                    about = if (mac.isNotBlank() && !macValid) stringResource(R.string.setup_mac_invalid) else null,
                )
                fieldError(stringResource(R.string.setup_mac_invalid).takeIf { errorMac in errors })
                // A protected portal needs these to pass the very first check, so they are offered when
                // adding too, not only when editing a source that could never have been saved without them.
                field(stringResource(R.string.setup_stalker_login_optional), username, { username = it })
                field(
                    stringResource(R.string.setup_stalker_password_optional), password, { password = it },
                    password = true,
                )
                if (!full) nameField()
                StageSettingsHeading(stringResource(R.string.setup_stalker_advanced_identity), 5)
                field(stringResource(R.string.setup_stalker_serial_number_optional), stalkerSerialNumber, { stalkerSerialNumber = it })
                field(stringResource(R.string.setup_stalker_device_id_optional), stalkerDeviceId, { stalkerDeviceId = it })
                field(stringResource(R.string.setup_stalker_device_id2_optional), stalkerDeviceId2, { stalkerDeviceId2 = it })
                field(stringResource(R.string.setup_stalker_signature_optional), stalkerSignature, { stalkerSignature = it })
                val presetTitle = stringResource(R.string.setup_device_model_preset)
                StageSettingRow(
                    icon = OwnTVIcon.PHONE,
                    title = presetTitle,
                    desc = MAG_USER_AGENTS.firstOrNull { it.userAgent == userAgent }?.let { stringResource(it.labelRes) },
                    value = SettingValue.Opens(null),
                    onClick = { showUaPresetPicker = true },
                    modifier = toSubmit,
                    help = help(presetTitle, stringResource(R.string.setup_device_model_preset_title), openKeys),
                )
            }
        }

        if (full) {

        StageSettingsHeading(stringResource(R.string.settings_form_optional), null)
        agentField()
        field(stringResource(R.string.setup_referer_optional), referer, { referer = it }, placeholder = stringResource(R.string.setup_referer_example))
        val refreshTitle = stringResource(R.string.setup_auto_refresh)
        StageSettingRow(
            icon = OwnTVIcon.REFRESH,
            title = refreshTitle,
            desc = stringResource(R.string.setup_auto_refresh_description),
            value = SettingValue.Choice(playlistAutoRefreshLabel(autoRefresh)),
            onClick = { showAutoRefreshPicker = true },
            modifier = toSubmit,
            help = help(refreshTitle, stringResource(R.string.setup_auto_refresh_description), changeKeys),
        )
        if (showDefaultToggle) {
            val defaultTitle = stringResource(R.string.setup_default_playlist)
            val defaultDesc = stringResource(R.string.setup_default_playlist_description)
            StageSettingRow(
                icon = OwnTVIcon.STAR,
                title = defaultTitle,
                desc = defaultDesc,
                value = SettingValue.Switch(isDefault),
                onClick = { isDefault = !isDefault },
                modifier = toSubmit,
                help = help(defaultTitle, defaultDesc, switchKeys),
            )
        }
        val testTitle = stringResource(if (sourceTest is SourceTestUi.Running) R.string.setup_testing else R.string.setup_test_connection)
        StageSettingRow(
            icon = OwnTVIcon.INFO,
            title = testTitle,
            desc = null,
            value = null,
            onClick = { if (sourceTest == null && canTest) runSourceTest() },
            enabled = canTest,
            modifier = toSubmit,
            help = help(testTitle, stringResource(R.string.setup_byo_source_description), listOf(ok to testTitle, back to parent)),
        )
        // Every Xtream source, add and edit: support is only known after a sync, so the choice is never hidden.
        if (kind == SourceKind.XTREAM) {
            val hlsTitle = stringResource(if (hlsTest is HlsTestUi.Testing) R.string.setup_hls_testing else R.string.setup_hls_test_support)
            val hlsLine = when (val t = hlsTest) {
                is HlsTestUi.Complete -> t.test.displayText(LocalContext.current.resources)
                is HlsTestUi.Failed -> stringResource(R.string.setup_hls_test_failed, t.rawMessage)
                else -> null
            }
            StageSettingRow(
                icon = OwnTVIcon.LIVE_TV,
                title = hlsTitle,
                desc = hlsLine,
                value = null,
                // Re-entry blocked here, not by disabling: a disabled row would drop focus mid-probe.
                onClick = { if (hlsTest !is HlsTestUi.Testing && server.isNotBlank() && username.isNotBlank() && password.isNotBlank()) runHlsTest() },
                modifier = toSubmit,
                help = help(hlsTitle, hlsLine ?: stringResource(R.string.setup_prefer_hls_description), listOf(ok to hlsTitle, back to parent)),
            )
            val preferTitle = stringResource(R.string.setup_prefer_hls_live_tv)
            val preferDesc = stringResource(
                when (testedSupport ?: initial?.hlsSupported ?: HlsSupport.UNKNOWN) {
                    HlsSupport.SUPPORTED -> R.string.setup_prefer_hls_description_supported
                    HlsSupport.UNSUPPORTED -> R.string.setup_prefer_hls_description_unsupported
                    HlsSupport.UNKNOWN -> R.string.setup_prefer_hls_description
                },
            )
            StageSettingRow(
                icon = OwnTVIcon.LIVE_TV,
                title = preferTitle,
                desc = preferDesc,
                value = SettingValue.Switch(preferHls),
                onClick = { preferHls = !preferHls },
                modifier = toSubmit,
                help = help(preferTitle, preferDesc, switchKeys),
            )
        }

        if (showContentToggles) {
            StageSettingsHeading(stringResource(R.string.setup_what_to_sync), 3)
            val scopeHelp = stringResource(if (editing) R.string.setup_sync_off_editing else R.string.setup_sync_choices)
            SyncScopeStageRow(OwnTVIcon.LIVE_TV, stringResource(R.string.setup_live_tv), stringResource(R.string.setup_channels_categories), syncLive, editing, help(stringResource(R.string.setup_live_tv), scopeHelp, changeKeys), toSubmit) { syncLive = it }
            SyncScopeStageRow(OwnTVIcon.MOVIES, stringResource(R.string.setup_movies), stringResource(R.string.setup_vod_movie_catalog), syncMovies, editing, help(stringResource(R.string.setup_movies), scopeHelp, changeKeys), toSubmit) { syncMovies = it }
            SyncScopeStageRow(OwnTVIcon.SERIES, stringResource(R.string.setup_series), stringResource(R.string.setup_tv_series_catalog), syncSeries, editing, help(stringResource(R.string.setup_series), scopeHelp, changeKeys), toSubmit) { syncSeries = it }
        }
        if (!editing && hideNewCatsProfile >= 0) {
            val hideTitle = stringResource(R.string.setup_hide_new_categories)
            val hideDesc = stringResource(R.string.setup_hide_new_categories_description)
            StageSettingRow(
                icon = OwnTVIcon.EYE_OFF,
                title = hideTitle,
                desc = hideDesc,
                value = SettingValue.Switch(hideNewCats),
                onClick = { scope.launch { settings.setHideNewCategoriesDefault(hideNewCatsProfile, !hideNewCats) } },
                modifier = toSubmit,
                help = help(hideTitle, hideDesc, switchKeys),
            )
        }
        }
    }
      if (showUaPresetPicker) {
          PickerDialog(
              title = stringResource(R.string.setup_device_model_preset_title),
              options = MAG_USER_AGENTS.map { it.labelRes.toString() to stringResource(it.labelRes) },
              selected = MAG_USER_AGENTS.firstOrNull { it.userAgent == userAgent }?.labelRes?.toString()
                  ?: MAG_USER_AGENTS.first().labelRes.toString(),
              onSelect = { labelRes ->
                  userAgent = MAG_USER_AGENTS.firstOrNull { it.labelRes.toString() == labelRes }?.userAgent.orEmpty()
                  showUaPresetPicker = false
              },
              onDismiss = { showUaPresetPicker = false },
          )
      }
      if (showAutoRefreshPicker) {
          PickerDialog(
              title = stringResource(R.string.setup_auto_refresh_title),
              options = PlaylistAutoRefresh.entries.map { it.name to refreshModeLabel(it) },
              selected = autoRefresh.mode.name,
              onSelect = { value ->
                  val mode = runCatching { PlaylistAutoRefresh.valueOf(value) }.getOrDefault(PlaylistAutoRefresh.OFF)
                  showAutoRefreshPicker = false
                  // Manual needs a day count, so it hands straight over to the stepper; cancelling
                  // there leaves the previous selection untouched.
                  if (mode == PlaylistAutoRefresh.MANUAL) showManualDaysPicker = true
                  else autoRefresh = PlaylistRefresh(mode, autoRefresh.manualDays)
              },
              onDismiss = { showAutoRefreshPicker = false },
          )
      }
      if (showManualDaysPicker) {
          ManualDaysDialog(
              initialDays = autoRefresh.manualDays,
              onConfirm = { days ->
                  autoRefresh = PlaylistRefresh(PlaylistAutoRefresh.MANUAL, days)
                  showManualDaysPicker = false
              },
              onDismiss = { showManualDaysPicker = false },
          )
      }
      if (confirmMeasure) {
          tv.own.owntv.features.settings.ConfirmDialog(
              title = stringResource(R.string.settings_sources_probe_title),
              message = stringResource(R.string.settings_sources_probe_warning),
              onConfirm = { confirmMeasure = false; runConnectionMeasurement() },
              onDismiss = { confirmMeasure = false },
              confirmLabel = R.string.settings_sources_retest,
          )
      }
      sourceTest?.let { state ->
          SourceTestDialog(
              state = state,
              // Closed, a measurement stops too: it holds the provider's connections.
              onDismiss = {
                  if (sourceTest is SourceTestUi.Measuring) measureJob?.cancel()
                  sourceTest = null
              },
              // Editing only: an unsaved playlist has nowhere to keep the answer.
              onRetest = if (initial != null) { { confirmMeasure = true } } else null,
              onSkip = { measureJob?.cancel(); measureJob = null; sourceTest = null },
          )
      }
    }
}

/** Picker entry for a mode. Manual reads as an ellipsis label — it opens the day stepper. */
@Composable
private fun refreshModeLabel(mode: PlaylistAutoRefresh): String = stringResource(
    when (mode) {
        PlaylistAutoRefresh.OFF -> R.string.settings_sources_refresh_off
        PlaylistAutoRefresh.STARTUP -> R.string.settings_sources_refresh_startup
        PlaylistAutoRefresh.HOURS_2 -> R.string.settings_sources_refresh_2h
        PlaylistAutoRefresh.HOURS_6 -> R.string.settings_sources_refresh_6h
        PlaylistAutoRefresh.HOURS_12 -> R.string.settings_sources_refresh_12h
        PlaylistAutoRefresh.MANUAL -> R.string.settings_sources_refresh_manual
    },
)

/** The chosen selection as shown on a row: Manual spells out the day count it resolved to. */
@Composable
internal fun playlistAutoRefreshLabel(refresh: PlaylistRefresh): String =
    if (refresh.mode == PlaylistAutoRefresh.MANUAL) {
        tv.own.owntv.features.settings.refreshDaysLabel(refresh.manualDays)
    } else {
        refreshModeLabel(refresh.mode)
    }

/**
 * Day stepper for the Manual auto-refresh interval — [DayStepperDialog] with the playlist's own
 * wording and bounds.
 */
@Composable
private fun ManualDaysDialog(initialDays: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    DayStepperDialog(
        title = stringResource(R.string.settings_sources_refresh_days_title),
        hint = stringResource(R.string.settings_sources_refresh_days_hint),
        initialDays = initialDays,
        minDays = PlaylistRefresh.MIN_MANUAL_DAYS,
        maxDays = PlaylistRefresh.MAX_MANUAL_DAYS,
        label = { days -> tv.own.owntv.features.settings.refreshDaysLabel(days) },
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** What to sync, one row per section: ◀ ▶ (or OK) step Now / Later / Off — On / Off while editing. */
@Composable
private fun SyncScopeStageRow(
    icon: OwnTVIcon,
    label: String,
    desc: String,
    value: SyncScopeChoice,
    editing: Boolean,
    help: tv.own.owntv.features.settings.SettingHelp,
    modifier: Modifier,
    onChange: (SyncScopeChoice) -> Unit,
) {
    val options = if (editing) listOf(SyncScopeChoice.Now, SyncScopeChoice.Off) else listOf(SyncScopeChoice.Now, SyncScopeChoice.Later, SyncScopeChoice.Off)
    val labels = options.map {
        when (it) {
            SyncScopeChoice.Now -> stringResource(if (editing) R.string.setup_on else R.string.setup_now)
            SyncScopeChoice.Later -> stringResource(R.string.setup_later)
            SyncScopeChoice.Off -> stringResource(R.string.setup_off)
        }
    }
    val at = options.indexOf(value).coerceAtLeast(0)
    StageSettingRow(
        icon = icon,
        title = label,
        desc = desc,
        value = SettingValue.Segmented(labels, at),
        onClick = { onChange(options[(at + 1) % options.size]) },
        onStep = { step -> onChange(options[(at + step).coerceIn(0, options.lastIndex)]) },
        modifier = modifier,
        help = help,
    )
}

/** The automatic check of a new source while its form is filled in. */
private sealed interface SourceCheck {
    data object Idle : SourceCheck
    data object Checking : SourceCheck
    data object Ok : SourceCheck

    /** [cause]: what kept the server from answering, said in its own words instead of [message]. */
    data class Failed(val message: Int, val cause: FriendlySyncFailure? = null) : SourceCheck
}

/** How long typing must pause before the source is checked. */
private const val CheckPauseMs = 900L

/** How many times an unreachable source is tried before the error shows, and how far apart. */
private const val CheckAttempts = 3
private const val CheckRetryMs = 1_500L

/** The check mark of a source that answered. */
private val CheckGreen = androidx.compose.ui.graphics.Color(0xFF1FA34A)

/**
 * The .m3u / .m3u8 files on the TV (Downloads, a USB drive), newest first, one row each: OK picks it.
 * Without storage access a single row asks for it; with none found, a row says where to put one.
 */
@Suppress("FunctionNaming")
@Composable
private fun LocalPlaylistRows(selected: String, onPick: (java.io.File) -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val access = tv.own.owntv.core.storage.StorageAccess
    var hasAccess by remember { mutableStateOf(access.hasStorageAccess(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) hasAccess = access.hasStorageAccess(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val files by androidx.compose.runtime.produceState<List<java.io.File>?>(null, hasAccess) {
        value = if (hasAccess) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { findPlaylistFiles(context) }
        } else {
            null
        }
    }
    val found = files
    // The explorer page, not the system settings: the files are browsed here, and access is asked for there.
    var exploring by remember { mutableStateOf(false) }
    StageSettingRow(
        icon = OwnTVIcon.FOLDER,
        title = stringResource(R.string.setup_files_hidden_grant_access),
        desc = stringResource(R.string.settings_line_local_file),
        value = SettingValue.Opens(null),
        onClick = { exploring = true },
        modifier = modifier,
    )
    if (exploring) {
        tv.own.owntv.ui.components.FileExplorer(
            title = stringResource(R.string.setup_files_hidden_grant_access),
            fileExtensions = EXPLORER_EXTENSIONS,
            onPick = { file -> exploring = false; onPick(file) },
            onDismiss = { exploring = false },
            emptyText = stringResource(R.string.files_empty_playlists),
        )
    }
    found?.forEach { file ->
        StageSettingRow(
            icon = OwnTVIcon.PLAYLIST,
            title = file.name,
            desc = file.parentFile?.name.orEmpty(),
            value = SettingValue.Switch(file.absolutePath == selected),
            onClick = { onPick(file) },
            modifier = modifier,
        )
    }
}

/** Walks each storage a few folders deep (Android/ and hidden folders skipped) for playlist files. */
private fun findPlaylistFiles(context: android.content.Context): List<java.io.File> {
    val access = tv.own.owntv.core.storage.StorageAccess
    val roots = access.storageRoots(context)
        .filter { it.kind != tv.own.owntv.core.storage.StorageAccess.RootKind.APP }
        .map { it.file }
    val out = mutableListOf<java.io.File>()
    fun walk(dir: java.io.File, depth: Int) {
        if (out.size >= MAX_LOCAL_PLAYLISTS) return
        val entries = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (f in entries) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth < LOCAL_SCAN_DEPTH && f.name != "Android") walk(f, depth + 1)
            } else if (f.extension.lowercase() in PLAYLIST_EXTENSIONS) {
                out += f
            }
        }
    }
    roots.forEach { walk(it, 0) }
    return out.sortedByDescending { it.lastModified() }.take(MAX_LOCAL_PLAYLISTS)
}

private const val MAX_LOCAL_PLAYLISTS = 8
private const val LOCAL_SCAN_DEPTH = 3
private val PLAYLIST_EXTENSIONS = setOf("m3u", "m3u8")

/** What the explorer offers: a playlist saved as text counts too. */
private val EXPLORER_EXTENSIONS = setOf("m3u", "m3u8", "txt")

/**
 * What was typed into the add-a-source form last, kept for this run of the app until an import succeeds
 * ([clear]), so the form a failed import goes back to is filled in as it was.
 */
internal data class AddSourceDraft(
    val kind: SourceKind,
    val name: String,
    val server: String,
    val username: String,
    val password: String,
    val m3uUrl: String,
    val portalUrl: String,
    val mac: String,
    val content: M3uContent = M3uContent.AUTO,
) {
    companion object {
        @Volatile var last: AddSourceDraft? = null

        fun clear() { last = null }
    }
}

/** The source's address when it is of [type] — what the form's field for that type starts with. */
private fun tv.own.owntv.core.database.entity.SourceEntity?.urlIf(type: SourceType): String? =
    this?.takeIf { it.type == type }?.url

/** What is wrong with the field just above, on its text's line: an alert mark and the reason. */
@Composable
private fun fieldError(text: String?) {
    if (text == null) return
    Row(
        Modifier.fillMaxWidth().padding(start = FIELD_ERROR_START.mpx, end = 24.mpx, bottom = 10.mpx),
        horizontalArrangement = Arrangement.spacedBy(10.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.INFO, StageColors.Danger, Modifier.size(22.mpx))
        Text(
            text, style = stageText(18, 600), color = StageColors.Danger,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Where a form row's text starts (after its icon): the error under it lines up with it. */
private const val FIELD_ERROR_START = 78
