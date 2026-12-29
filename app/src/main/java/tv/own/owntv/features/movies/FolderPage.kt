package tv.own.owntv.features.movies

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.compose.koinInject
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveCategoryEntry
import tv.own.owntv.features.shell.components.vodCategoryEntries

/** What the page of folders shows and where the cursor stands on it. */
internal class FolderPage(
    val tiles: List<LiveCategoryEntry>,
    val covers: Map<Long, String>,
    val current: LiveKey,
    val open: (LiveKey) -> Unit,
)

/** Two groups or more of a playlist that is a file: with one there is nothing to choose from. */
internal fun opensOnFolders(m3uOnly: Boolean, entries: List<LiveCategoryEntry>): Boolean =
    m3uOnly && entries.count { it.item.key is LiveKey.Folder } > 1

/** All films first, then what has something in it: an empty "Favourites" would only stand in the way. */
internal fun folderTiles(entries: List<LiveCategoryEntry>): List<LiveCategoryEntry> =
    entries.filter { it.item.key == LiveKey.All || it.count != 0 }

/**
 * The folders to show now, or null while the titles of one are on screen. Back leads from the titles to the
 * folders, but only from the titles themselves: with the remote in the side menu it is the menu's.
 */
@Composable
internal fun rememberVodFolders(
    vm: MovieViewModel,
    contentFocus: MutableState<Boolean>,
    fromFolder: MutableState<Boolean>,
): FolderPage? {
    val settings: SettingsRepository = koinInject()
    val layout by settings.vodLayout.collectAsStateWithLifecycle(null)
    val m3uOnly by vm.m3uOnly.collectAsStateWithLifecycle()
    val shown by vm.foldersShown.collectAsStateWithLifecycle()
    val rail by vm.railItems.collectAsStateWithLifecycle()
    // Counting every category of a large portal is work for the folders alone.
    val none = remember { MutableStateFlow(emptyMap<LiveKey, Int>()) }
    val counts by (if (m3uOnly && shown) vm.railCounts else none).collectAsStateWithLifecycle()
    val (entries, _) = vodCategoryEntries(rail, counts, emptyMap(), series = false)
    // The other layout keeps the groups in a column beside the titles: they are in sight already.
    val on = layout == SettingsRepository.VodLayout.CINEMATIC && opensOnFolders(m3uOnly, entries)
    BackHandler(enabled = on && !shown && contentFocus.value) { vm.showFolders() }
    if (!on || !shown) return null
    val covers by vm.folderCovers.collectAsStateWithLifecycle()
    val current by vm.selectedKey.collectAsStateWithLifecycle()
    val picks by vm.picks.collectAsStateWithLifecycle()
    // A folder whose films bring no picture takes the poster of a film TMDB knows in it.
    val pictures = remember(covers, picks.folders) { picks.folders + covers }
    return FolderPage(folderTiles(entries), pictures, current) { key ->
        fromFolder.value = true
        vm.openFolder(key)
    }
}
