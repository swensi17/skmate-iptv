@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.playlist

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionController
import tv.own.owntv.core.companion.PlaylistInput
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.features.mobile.kit.FeelOnce
import tv.own.owntv.features.mobile.kit.FormWidth
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileArtwork
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileProblem
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.lowWindow
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.TvNotices
import tv.own.owntv.ui.theme.StageColors

/**
 * Adding a playlist: pick where it comes from, fill in what it needs, watch it load. [onDone] leaves with the
 * playlist added, [onBackground] while it is still loading; [onBack] without one.
 */
@Composable
internal fun MobileAddPlaylist(
    import: PlaylistImport,
    onDone: () -> Unit,
    onBackground: () -> Unit,
    onBack: () -> Unit,
    title: String = stringResource(R.string.setup_add_playlist),
) {
    var draft by remember { mutableStateOf<PlaylistDraft?>(null) }
    val view = import.view()
    val names = defaultNames()
    val start = { filled: PlaylistDraft -> import.start(filled.copy(name = filled.name.ifBlank { names.getValue(filled.type) }, address = PlaylistInput.typed(filled.address))) }
    val back = {
        when {
            view is ImportView.Done -> onDone()
            view != ImportView.Idle -> { import.cancel(); import.reset() }
            draft != null -> draft = null
            else -> onBack()
        }
    }
    BackHandler(onBack = back)
    val form = draft
    // A swipe must not stop a playlist that is loading, and between the steps the page itself stays.
    val idle = view == ImportView.Idle
    MobileFullPage(title, back, swipes = idle, slides = idle && form == null, widest = if (form == null) Dp.Unspecified else FormWidth) {
        when (view) {
            is ImportView.Running -> ImportRunning(view, onBackground, back)
            is ImportView.Done -> ImportDone(view, import::loadTheRest, onDone)
            is ImportView.Failed -> ImportFailed(view, onTrust = import::trust, onRetry = import::reset)
            ImportView.Idle -> if (form == null) {
                PlaylistWays(onType = { draft = PlaylistDraft(type = it) }, onReady = { draft = it })
            } else {
                PlaylistForm(form, editing = false, onChange = { draft = it }, onSubmit = { start(form) })
            }
        }
    }
}

@Composable
private fun defaultNames(): Map<SourceType, String> {
    val list = stringResource(R.string.setup_name_default_playlist)
    return mapOf(
        SourceType.M3U to list, SourceType.LOCAL_BACKUP to list,
        SourceType.XTREAM to stringResource(R.string.setup_default_iptv), SourceType.STALKER to stringResource(R.string.setup_default_portal),
    )
}

/** Where the playlist comes from. [onReady] gets one whose address is known: only its name is left to ask. */
@Composable
private fun PlaylistWays(onType: (SourceType) -> Unit, onReady: (PlaylistDraft) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val companion = koinInject<CompanionController>()
    val clipboard = LocalClipboard.current
    val noLink = stringResource(R.string.setup_clipboard_no_link)
    val foreign = stringResource(R.string.setup_error_foreign_link)
    val badFile = stringResource(R.string.mobile_file_not_playlist)
    var problem by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            reading = true
            val picked = pickedPlaylist(context, companion, uri)
            reading = false
            problem = if (picked == null) badFile else null
            picked?.let(onReady)
        }
    }
    // A long playlist is read for a while: something must turn meanwhile.
    if (reading) {
        MobileLoading()
        return
    }
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MobileCard {
            MobileRow(
                stringResource(R.string.mobile_playlist_link), { onType(SourceType.M3U) }, line = stringResource(R.string.setup_m3u), icon = OwnTVIcon.PLAYLIST,
            )
            MobileRow(
                stringResource(R.string.setup_from_clipboard),
                {
                    scope.launch {
                        val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                        val address = copiedPlaylist(companion, text)
                        problem = if (address != null) null else if (isForeignLink(text)) foreign else noLink
                        address?.let { onReady(PlaylistDraft(address = it)) }
                    }
                },
                icon = OwnTVIcon.LIST,
            )
            MobileRow(
                stringResource(R.string.setup_local_file), { runCatching { pick.launch(arrayOf("*/*")) }.onFailure { problem = badFile } },
                line = stringResource(R.string.setup_local_file_hint_mobile), icon = OwnTVIcon.FOLDER,
            )
            MobileRow(
                stringResource(R.string.setup_xtream), { onType(SourceType.XTREAM) }, line = stringResource(R.string.mobile_xtream_line), icon = OwnTVIcon.PERSON,
            )
            MobileRow(
                stringResource(R.string.setup_stalker_mac), { onType(SourceType.STALKER) }, line = stringResource(R.string.mobile_stalker_line),
                icon = OwnTVIcon.NETWORK,
            )
        }
    }
    problem?.let { text -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MobileProblem(text, MobileArt.LINK) { problem = null } } }
}

/** The file as a playlist named after it, or null when it is none. */
private suspend fun pickedPlaylist(context: Context, companion: CompanionController, uri: Uri): PlaylistDraft? = withContext(Dispatchers.IO) {
    companion.savePlaylistFile { context.contentResolver.openInputStream(uri) }?.let { PlaylistDraft(address = it, name = playlistNameOf(fileName(context, uri))) }
}

private fun fileName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull()

@Composable
private fun ImportPage(title: String, lines: List<String?>, spinner: Boolean = false, art: MobileArt? = null, buttons: @Composable () -> Unit) {
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (art != null) Box(Modifier.padding(bottom = 16.dp)) { MobileArtwork(art, if (lowWindow) 96.dp else 168.dp) }
        if (spinner) OwnTVSpinner(Modifier.padding(bottom = 16.dp), sizeDp = 40, color = mobileAccent)
        Text(title, style = MobileType.Title, color = StageColors.Text, textAlign = TextAlign.Center)
        lines.filterNotNull().filter { it.isNotBlank() }.distinct().forEach {
            MobileText(it, MobileType.Body, StageColors.Muted, Modifier.padding(top = 10.dp), TextAlign.Center)
        }
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(top = 20.dp)) { buttons() }
    }
}

@Composable
private fun ImportRunning(view: ImportView.Running, onBackground: () -> Unit, onCancel: () -> Unit) = ImportPage(
    stringResource(R.string.settings_sources_importing), listOf(view.line, view.detail, stringResource(R.string.setup_watching_during_import)), spinner = true,
) {
    MobileButton(stringResource(R.string.setup_run_in_background), onBackground, Modifier.fillMaxWidth())
    MobileButton(stringResource(R.string.common_cancel), onCancel, Modifier.fillMaxWidth().padding(top = 12.dp), filled = false)
}

/**
 * Nothing to press: the page leaves for the channels at once, what was found is said over them. Only what did not load
 * keeps it here.
 */
@Composable
private fun ImportDone(view: ImportView.Done, onRetry: () -> Unit, onDone: () -> Unit) {
    val title = stringResource(R.string.setup_all_set)
    if (view.lost != null) {
        val imported = stringResource(R.string.settings_sources_import_title)
        ImportPage(imported, listOf(view.summary, view.lost), art = MobileArt.LINK) {
            MobileButton(stringResource(R.string.common_retry), onRetry, Modifier.fillMaxWidth())
            val below = Modifier.fillMaxWidth().padding(top = 12.dp)
            MobileButton(stringResource(R.string.common_done), onDone, below, filled = false)
        }
        return
    }
    val rest = if (view.more) stringResource(R.string.mobile_import_rest) else null
    FeelOnce(MobileHaptics.DONE)
    val found = listOfNotNull(view.summary, rest).joinToString("\n").ifBlank { null }
    LaunchedEffect(Unit) {
        TvNotices.show(title, found, millis = DONE_MS, done = true)
        onDone()
    }
    MobileLoading()
}

private const val DONE_MS = 7_000L

@Composable
private fun ImportFailed(view: ImportView.Failed, onTrust: () -> Unit, onRetry: () -> Unit) =
    ImportPage(stringResource(R.string.settings_sources_import_failed), listOf(view.reason), art = MobileArt.LINK) {
        FeelOnce(MobileHaptics.FAIL)
        MobileButton(stringResource(R.string.settings_sources_try_again), onRetry, Modifier.fillMaxWidth())
        if (view.offersTrust) {
            MobileButton(stringResource(R.string.setup_trust_server), onTrust, Modifier.fillMaxWidth().padding(top = 12.dp), filled = false)
        }
    }
