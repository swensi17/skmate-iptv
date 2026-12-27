package tv.own.owntv.features.recordings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.recording.RecordingStorageInfo
import tv.own.owntv.core.storage.MediaFolders
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StorageBrowser
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

private val WarnColor = Color(0xFFFFB74D)

/** What the card counts as recorded: the finished ones and those going on. */
private val Recorded = setOf(RecordingStatus.COMPLETED, RecordingStatus.RECORDING)

/**
 * The recordings: what is on now, scheduled, ready and missed, and after them what was saved with an earlier
 * version. Opened from Settings › Watching & recording and from a channel's menu; Back returns there.
 *
 * Title with the storage left, the folder button and the path under it, the list on the left and the Recordings
 * card on the right.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun RecordingsScreen(
    /** Something plays now. True when the player should offer subtitles for it (a film or an episode). */
    onFullscreen: (Boolean) -> Unit,
    onChildFocused: () -> Unit,
    onOpenGuide: () -> Unit,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    /** The content's left edge: beside the resting capsule (150), or 64 inside a docked rail's reserve. */
    contentStart: Dp = 150.mpx,
    modifier: Modifier = Modifier,
) {
    val vm: RecordingsViewModel = koinViewModel()
    val earlierVm: EarlierDownloadsViewModel = koinViewModel()
    val recordings by vm.rows.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val earlier by earlierVm.downloads.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val folder by vm.folder.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val focus = remember { FileListFocus(listState) }
    val keys = remember(recordings, earlier) { recordingKeysInOrder(recordings) + earlier.map { earlierKey(it.id) } }
    SideEffect { focus.keys = keys }

    DisposableEffect(onEntryHook, keys.firstOrNull(), loaded) {
        onEntryHook?.invoke { focus.enter(loaded) }
        onDispose { onEntryHook?.invoke(null) }
    }
    FileListRestoreEffect(focus, restoreFocus, vm.lastPlayedKey, onRestored)
    FileListFocusEffects(focus, group = recordings.firstOrNull { recordingKey(it.id) == focus.last }?.status)
    var choosingFolder by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        // Horizontal geometry is a fraction of the 1920 design width, so every zoom reflows.
        val screenW = maxWidth
        fun fx(px: Int) = screenW * (px / 1920f)

        var headerPx by remember { mutableIntStateOf(0) }
        RecordingsHeader(
            storage, folder,
            Modifier.padding(start = contentStart + 20.mpx, top = 52.mpx).width(fx(1300) - contentStart)
                .onSizeChanged { headerPx = it.height },
        )
        // The warning takes a line under the title, and a larger font makes the title taller: the rest moves down.
        val headerEnd = 52.mpx + with(LocalDensity.current) { headerPx.toDp() } + 12.mpx
        val shift = maxOf(if (storage?.usingFallback == true) 24.mpx else 0.mpx, headerEnd - 124.mpx)

        Row(
            Modifier.padding(start = contentStart + 8.mpx, top = 124.mpx + shift)
                .width(fx(1856) - contentStart - 8.mpx).focusGroup(),
            horizontalArrangement = Arrangement.End,
        ) {
            StageTool(
                text = stringResource(R.string.settings_download_folder), icon = OwnTVIcon.FOLDER,
                onClick = { choosingFolder = true },
                modifier = Modifier.padding(bottom = 4.mpx).focusRequester(focus.folder),
            )
        }
        RecordingsPath(
            storage, folder,
            Modifier.padding(start = fx(1100), top = 178.mpx + shift).width(fx(1856) - fx(1100) - 14.mpx),
        )
        RecordingsList(
            vm, earlierVm, focus, loaded, onFullscreen,
            Modifier.padding(start = contentStart, top = 210.mpx + shift).width(fx(1260) - contentStart).fillMaxSize(),
        )
        RecordingsCard(
            recordings = recordings,
            recorded = recordings.count { it.status in Recorded },
            onOpenGuide = onOpenGuide,
            modifier = Modifier.padding(start = fx(1330), top = 236.mpx + shift).width(fx(526)),
        )
    }
    RecordingsFolderPicker(choosingFolder, focus.folder, onPick = vm::setFolder, onClose = { choosingFolder = false })
}

/** "Recordings" 46/800, "USB drive · **57.6 GB free of 57.7 GB**", a warning while the folder is out of reach. */
@Suppress("FunctionNaming")
@Composable
private fun RecordingsHeader(storage: RecordingStorageInfo?, folder: String, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(22.mpx), verticalAlignment = Alignment.Bottom) {
            Text(
                stringResource(R.string.recording_title),
                style = stageText(46, 800, (-1).mpxSp), color = StageColors.Text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            storage?.let { info ->
                val sep = stringResource(R.string.content_epg_bits_separator)
                val free = stringResource(R.string.content_downloads_storage_free, gigabytes(info.freeBytes), gigabytes(info.totalBytes))
                val volume = remember(folder, info.usingFallback) {
                    volumeName(context, folder.takeUnless { info.usingFallback })
                }
                Text(
                    buildAnnotatedString {
                        volume?.let { append(it); append(sep) }
                        withStyle(SpanStyle(color = StageColors.Text)) { append(free) }
                    },
                    style = stageText(20, 500), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 3.mpx),
                )
            }
        }
        // The chosen folder is missing (USB stick out): new recordings go to the app's own folder until it is back.
        if (storage?.usingFallback == true) {
            Text(
                stringResource(R.string.content_storage_folder_fallback),
                style = stageText(16, 500), color = WarnColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.mpx),
            )
        }
    }
}

/** Where the files go: the folder in use plus core's fixed subfolder, right under the button that changes it. */
@Suppress("FunctionNaming")
@Composable
private fun RecordingsPath(storage: RecordingStorageInfo?, folder: String, modifier: Modifier) {
    val info = storage ?: return
    val context = LocalContext.current
    val root = remember(folder, info.usingFallback) {
        folder.takeUnless { info.usingFallback }?.let(StorageAccess::folderLabel)
            ?: StorageAccess.defaultRoot(context).absolutePath
    }
    Text(
        root.trimEnd('/') + "/" + MediaFolders.TV,
        style = stageText(16, 500), color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End, modifier = modifier,
    )
}

/** [room] wider on each side than its place, the content staying where it was. */
private fun Modifier.widerBy(room: Dp): Modifier = layout { measurable, constraints ->
    val extra = room.roundToPx()
    val wide = constraints.copy(
        minWidth = constraints.minWidth + extra * 2,
        maxWidth = constraints.maxWidth + extra * 2,
    )
    val placeable = measurable.measure(wide)
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-extra, 0) }
}

@Suppress("FunctionNaming", "LongParameterList")
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordingsList(
    vm: RecordingsViewModel,
    earlierVm: EarlierDownloadsViewModel,
    focus: FileListFocus,
    loaded: Boolean,
    onFullscreen: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val recordings by vm.rows.collectAsStateWithLifecycle()
    val missing by vm.missingFiles.collectAsStateWithLifecycle()
    // Never mount the in-app player (it spins up mpv) when playback is handed to an external app.
    val externalOn by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val earlier by earlierVm.downloads.collectAsStateWithLifecycle()
    val details by earlierVm.details.collectAsStateWithLifecycle()
    val earlierMissing by earlierVm.missingFiles.collectAsStateWithLifecycle()
    val externalTypes by earlierVm.externalTypes.collectAsStateWithLifecycle()
    val door = LocalRecordingsDoor.current
    val earlierActions = EarlierActions(
        onPlay = { d ->
            vm.lastPlayedKey = earlierKey(d.id)
            earlierVm.play(d)
            door?.replay = { at -> earlierVm.play(d, at) }
            if (d.mediaType in externalTypes) focus.wentExternal = true else onFullscreen(true)
        },
        onExternal = { d -> focus.wentExternal = true; earlierVm.playExternal(d) },
        onDelete = { d -> focus.acted(earlierKey(d.id)); earlierVm.delete(d) },
    )
    // Laid out wider by the focused row's glow and padded back.
    val glowRoom = 24.mpx
    Box(modifier) {
        if (recordings.isEmpty() && earlier.isEmpty()) {
            if (loaded) NothingRecorded()
            return@Box
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            ListColumn(
                state = focus.listState,
                contentPadding = PaddingValues(start = glowRoom, end = glowRoom, bottom = ListFoot),
                modifier = Modifier.fillMaxSize().widerBy(glowRoom)
                    .onFocusChanged { focus.listFocusChanged(it.hasFocus) }.focusGroup(),
            ) {
                recordingItems(
                    recordings = recordings,
                    focusOf = focus::of,
                    onFocused = focus::focused,
                    onPlay = { r ->
                        vm.play(r)
                        door?.replay = { at -> vm.play(r, at) }
                        if (externalOn) focus.wentExternal = true else onFullscreen(false)
                    },
                    onStop = vm::stop,
                    onCancel = { r -> focus.acted(recordingKey(r.id)); vm.cancel(r) },
                    onRetry = vm::retry,
                    onDelete = { r -> focus.acted(recordingKey(r.id)); vm.delete(r) },
                    missing = missing,
                )
                earlierDownloadItems(
                    earlier, details, earlierMissing, first = recordings.isEmpty(),
                    focus::of, focus::focused, earlierActions,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun NothingRecorded() {
    Text(
        stringResource(R.string.recording_empty),
        style = stageText(20, 500),
        color = StageColors.Muted,
        modifier = Modifier.padding(start = 20.mpx, top = 26.mpx),
    )
}

/** The folder picker. Closing it returns to its button. */
@Suppress("FunctionNaming")
@Composable
private fun RecordingsFolderPicker(open: Boolean, button: FocusRequester, onPick: (String) -> Unit, onClose: () -> Unit) {
    if (open) {
        StorageBrowser(
            title = stringResource(R.string.settings_download_folder_title),
            mode = BrowseMode.FOLDER,
            onPick = { onPick(it.absolutePath); onClose() },
            onDismiss = onClose,
        )
    }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) wasOpen = true
        else if (wasOpen) { wasOpen = false; withFrameNanos { }; runCatching { button.requestFocus() } }
    }
}
