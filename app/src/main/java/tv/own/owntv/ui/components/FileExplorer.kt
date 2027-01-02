package tv.own.owntv.ui.components

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** A place the explorer starts from: internal memory, a USB drive or card, Downloads, Documents. */
private data class Place(val icon: OwnTVIcon, val label: String, val dir: File, val volume: Boolean)

/** One folder's contents: folders first, then the files that can be picked, each by name ignoring case. */
private data class Folder(val folders: List<File>, val files: List<File>, val readable: Boolean)

/**
 * The app's own file explorer, a page of its own like the add-a-source form: on the left a large mark, the
 * title and what can be picked; on the right the path, every part of it a button, and the folder's contents.
 *
 * OK on a folder opens it and OK on a file picks it; Back climbs a folder, and from the list of places
 * closes the page. A television often has no system file picker at all, so nothing here depends on one:
 * files are read directly, with All-files access when Android hides them without it.
 */
@Composable
fun FileExplorer(
    title: String,
    fileExtensions: Set<String>?,
    onPick: (File) -> Unit,
    onDismiss: () -> Unit,
    emptyText: String = stringResource(R.string.files_empty),
) {
    OwnTVPopup(onDismissRequest = onDismiss, dismissOnBackPress = false, stageLayout = true, stageScaled = false) {
        FileExplorerPage(title, fileExtensions, onPick, onDismiss, emptyText)
    }
}

@Composable
private fun FileExplorerPage(
    title: String,
    fileExtensions: Set<String>?,
    onPick: (File) -> Unit,
    onDismiss: () -> Unit,
    emptyText: String,
) {
    val context = LocalContext.current
    var hasAccess by remember { mutableStateOf(StorageAccess.hasStorageAccess(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        // The settings screen returns no result: look again when the app is back in front.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasAccess = StorageAccess.hasStorageAccess(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val places = rememberPlaces()
    val volumes = remember(places) { places.filter { it.volume } }
    var current by remember { mutableStateOf<File?>(null) }
    var cameFrom by remember { mutableStateOf<File?>(null) }
    val open: (File?) -> Unit = { dir -> cameFrom = current; current = dir }
    val up: () -> Unit = {
        val dir = current
        when {
            dir == null -> onDismiss()
            volumes.any { it.dir.absolutePath == dir.absolutePath } -> open(null)
            else -> open(dir.parentFile)
        }
    }
    BackHandler { up() }

    val listing by produceState<Folder?>(null, current, hasAccess) {
        value = null
        val dir = current ?: return@produceState
        value = withContext(Dispatchers.IO) { readFolder(dir, fileExtensions) }
    }
    val crumbs = crumbsOf(current, volumes)
    val mark = if (fileExtensions.orEmpty().any { it.startsWith("m3u") }) OwnTVIcon.PLAYLIST else OwnTVIcon.FOLDER
    val types = fileExtensions?.sorted()?.joinToString(", ") { ".$it" }

    CompositionLocalProvider(
        tv.own.owntv.ui.theme.LocalStageAccentOverride provides
            tv.own.owntv.ui.theme.sheetAccent,
    ) {
        Row(Modifier.fillMaxSize().overMiniPlayer().background(tv.own.owntv.ui.theme.LocalStagePalette.current.page)) {
            tv.own.owntv.features.settings.StageFormSide(
                icon = mark,
                parents = emptyList(),
                title = title,
                description = types?.let { stringResource(R.string.files_types, it) },
                modifier = Modifier.weight(tv.own.owntv.features.settings.FORM_SIDE_SHARE),
            )
            Column(
                Modifier.weight(1f - tv.own.owntv.features.settings.FORM_SIDE_SHARE).fillMaxHeight()
                    .padding(start = 56.mpx, end = 72.mpx, top = 56.mpx, bottom = ListFoot),
            ) {
                Crumbs(crumbs, onOpen = open)
                val noAccess = !hasAccess || listing?.readable == false
                val dir = current
                val folder = listing
                val listEmpty = folder != null && folder.folders.isEmpty() && folder.files.isEmpty()
                // The list takes focus when it has something in it; the grant button only on the list of
                // places opened afresh, or in a folder that shows nothing without access.
                val buttonFirst = if (dir == null) cameFrom == null else listEmpty
                if (noAccess) NoAccess(focusFirst = buttonFirst, backup = "own" in fileExtensions.orEmpty())
                if (noAccess && mark == OwnTVIcon.PLAYLIST) systemPicker(fileExtensions.orEmpty(), onPick)
                if (dir == null) {
                    PlaceList(places, focusFirst = !noAccess || !buttonFirst, cameFrom = cameFrom, onOpen = open)
                } else {
                    when {
                        folder == null -> Unit
                        listEmpty -> if (!noAccess) Empty(emptyText)
                        else -> FolderList(folder, focusFirst = true, cameFrom = cameFrom, onOpen = open, onPick = onPick)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberPlaces(): List<Place> {
    val context = LocalContext.current
    val memory = stringResource(R.string.files_memory)
    val usb = stringResource(R.string.files_usb)
    val downloads = stringResource(R.string.files_downloads)
    val documents = stringResource(R.string.files_documents)
    return remember(memory) {
        val roots = StorageAccess.storageRoots(context).filter { it.kind != StorageAccess.RootKind.APP }
        val out = mutableListOf<Place>()
        roots.forEach { root ->
            val label = when (root.kind) {
                StorageAccess.RootKind.INTERNAL -> memory
                else -> listOfNotNull(usb, root.volumeName).joinToString(" · ")
            }
            out += Place(OwnTVIcon.FOLDER, label, root.file, volume = true)
        }
        val internal = roots.firstOrNull { it.kind == StorageAccess.RootKind.INTERNAL }?.file
        if (internal != null) {
            File(internal, Environment.DIRECTORY_DOWNLOADS).takeIf { it.isDirectory }
                ?.let { out += Place(OwnTVIcon.DOWNLOADS, downloads, it, volume = false) }
            File(internal, Environment.DIRECTORY_DOCUMENTS).takeIf { it.isDirectory }
                ?.let { out += Place(OwnTVIcon.FOLDER, documents, it, volume = false) }
        }
        out
    }
}

/** The path as buttons: the place it starts from, then each folder down to this one. */
@Composable
private fun crumbsOf(dir: File?, volumes: List<Place>): List<Pair<String, File?>> {
    val places = stringResource(R.string.files_places)
    val downloads = stringResource(R.string.files_downloads)
    val documents = stringResource(R.string.files_documents)
    if (dir == null) return listOf(places to null)
    val volume = volumes.firstOrNull { dir.absolutePath == it.dir.absolutePath || dir.absolutePath.startsWith(it.dir.absolutePath + "/") }
        ?: return listOf(places to null, dir.name to dir)
    val out = mutableListOf<Pair<String, File?>>(volume.label to volume.dir)
    var at = volume.dir
    dir.absolutePath.removePrefix(volume.dir.absolutePath).split('/').filter { it.isNotEmpty() }.forEachIndexed { i, part ->
        at = File(at, part)
        val label = when {
            i == 0 && part == Environment.DIRECTORY_DOWNLOADS -> downloads
            i == 0 && part == Environment.DIRECTORY_DOCUMENTS -> documents
            else -> part
        }
        out += label to at
    }
    return out
}

@Composable
private fun Crumbs(crumbs: List<Pair<String, File?>>, onOpen: (File?) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(crumbs.size) { state.scrollToItem((crumbs.size - 1).coerceAtLeast(0)) }
    LazyRow(
        Modifier.fillMaxWidth().padding(bottom = 18.mpx).focusGroup(),
        state = state,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(crumbs) { i, (label, dir) ->
            val last = i == crumbs.lastIndex
            StageSurface(onClick = { if (!last) onOpen(dir) }, radius = StageRadii.Row, focusStyle = StageFocus.FX) { _ ->
                Text(
                    label, style = stageText(22, if (last) 700 else 500),
                    color = if (last) StageColors.Text else StageColors.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.mpx, vertical = 10.mpx),
                )
            }
            if (!last) Text("›", style = stageText(22, 500), color = StageColors.Dim, modifier = Modifier.padding(horizontal = 4.mpx))
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun NoAccess(focusFirst: Boolean, backup: Boolean) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusFirst) { if (focusFirst) { delay(FOCUS_DELAY_MS); runCatching { focus.requestFocus() } } }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.mpx)
            .background(StageColors.Text.copy(alpha = 0.06f), androidx.compose.foundation.shape.RoundedCornerShape(4.mpx))
            .padding(horizontal = 22.mpx, vertical = 16.mpx),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.mpx),
    ) {
        OwnTVIcon(OwnTVIcon.WARNING, StageColors.Muted, Modifier.size(32.mpx))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.files_no_access), style = stageText(21, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(if (backup) R.string.files_no_access_backup else R.string.files_no_access_line),
                style = stageText(16, 500), color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        StageButton(
            stringResource(R.string.files_grant),
            onClick = { StorageAccess.openStoragePermissionSettings(context) },
            height = 56.mpx, textSize = 19, tinted = true,
            modifier = Modifier.focusRequester(focus),
        )
    }
}

/** The system's own file picker, where there is one: it hands a file over without any access being granted. */
@Composable
private fun systemPicker(fileExtensions: Set<String>, onPick: (File) -> Unit) {
    val context = LocalContext.current
    if (!remember { StorageAccess.hasSystemPicker(context) }) return
    val scope = rememberCoroutineScope()
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val file = withContext(Dispatchers.IO) { StorageAccess.keepPicked(context, uri, fileExtensions) }
                refused = file == null
                file?.let(onPick)
            }
        }
    }
    val line = if (refused) stringResource(R.string.files_empty) else null
    ExplorerRow(OwnTVIcon.FOLDER, stringResource(R.string.files_system), line, Modifier.padding(bottom = 14.mpx)) {
        refused = runCatching { ask.launch(arrayOf("*/*")) }.isFailure
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 80.mpx), contentAlignment = Alignment.Center) {
        Text(text, style = stageText(24, 600), color = StageColors.Muted)
    }
}

@Composable
private fun PlaceList(places: List<Place>, focusFirst: Boolean, cameFrom: File?, onOpen: (File?) -> Unit) {
    val target = places.indexOfFirst { it.dir.absolutePath == cameFrom?.absolutePath }.takeIf { it >= 0 } ?: 0
    val focus = remember(places, target) { FocusRequester() }
    LaunchedEffect(places, focusFirst) { if (focusFirst) { delay(FOCUS_DELAY_MS); runCatching { focus.requestFocus() } } }
    val context = LocalContext.current
    ListColumn(Modifier.fillMaxWidth().focusGroup(), verticalArrangement = Arrangement.spacedBy(4.mpx)) {
        itemsIndexed(places) { i, place ->
            val free = if (place.volume) {
                runCatching { android.text.format.Formatter.formatShortFileSize(context, place.dir.usableSpace) }.getOrNull()
                    ?.let { stringResource(R.string.files_free, it) }
            } else null
            ExplorerRow(place.icon, place.label, free, if (i == target) Modifier.focusRequester(focus) else Modifier) { onOpen(place.dir) }
        }
    }
}

@Composable
private fun FolderList(folder: Folder, focusFirst: Boolean, cameFrom: File?, onOpen: (File?) -> Unit, onPick: (File) -> Unit) {
    val context = LocalContext.current
    val folderWord = stringResource(R.string.files_folder)
    val target = folder.folders.indexOfFirst { it.absolutePath == cameFrom?.absolutePath }.takeIf { it >= 0 } ?: 0
    val focus = remember(folder) { FocusRequester() }
    val state = rememberLazyListState()
    LaunchedEffect(folder, focusFirst) {
        if (!focusFirst) return@LaunchedEffect
        state.scrollToItem(target)
        delay(FOCUS_DELAY_MS)
        runCatching { focus.requestFocus() }
    }
    ListColumn(Modifier.fillMaxWidth().focusGroup(), state = state, verticalArrangement = Arrangement.spacedBy(4.mpx)) {
        itemsIndexed(folder.folders, key = { _, f -> f.absolutePath }) { i, f ->
            ExplorerRow(OwnTVIcon.FOLDER, f.name, folderWord, if (i == target) Modifier.focusRequester(focus) else Modifier) { onOpen(f) }
        }
        itemsIndexed(folder.files, key = { _, f -> f.absolutePath }) { i, f ->
            val first = folder.folders.isEmpty() && i == 0
            val size = android.text.format.Formatter.formatShortFileSize(context, f.length())
            ExplorerRow(OwnTVIcon.PLAYLIST, f.name, size, if (first) Modifier.focusRequester(focus) else Modifier) { onPick(f) }
        }
    }
}

/** One row of the explorer, 72 high: the mark, the name, and on the right its size or "folder". */
@Composable
private fun ExplorerRow(icon: OwnTVIcon, name: String, trailing: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    StageSurface(
        onClick = onClick, radius = StageRadii.Row, focusStyle = StageFocus.FX,
        modifier = modifier.fillMaxWidth().height(ROW_H.mpx),
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.mpx),
            horizontalArrangement = Arrangement.spacedBy(18.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnTVIcon(icon, StageColors.Muted, Modifier.size(32.mpx))
            Text(
                name, style = stageText(21, 600), color = StageColors.Text, maxLines = 1,
                overflow = marqueeOverflow(focused), modifier = Modifier.weight(1f).focusMarquee(focused),
            )
            if (trailing != null) Text(trailing, style = stageText(17, 500), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun readFolder(dir: File, fileExtensions: Set<String>?): Folder {
    val children = runCatching { dir.listFiles() }.getOrNull() ?: return Folder(emptyList(), emptyList(), readable = false)
    val visible = children.filter { !it.name.startsWith(".") }
    return Folder(
        folders = visible.filter { it.isDirectory }.sortedBy { it.name.lowercase() },
        files = visible.filter { it.isFile && (fileExtensions == null || it.extension.lowercase() in fileExtensions) }
            .sortedBy { it.name.lowercase() },
        readable = true,
    )
}

private const val ROW_H = 72
private const val FOCUS_DELAY_MS = 120L
