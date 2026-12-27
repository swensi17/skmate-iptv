package tv.own.owntv.core.live

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.model.MediaType

/**
 * Same-named provider folders from different playlists shown as one: two playlists that both carry
 * "News" give one "News" folder holding the channels of both.
 *
 * [folders] are (category id, display name) in rail order. The result maps the first id of each name
 * (the one the rail keeps) to every id with that name, in rail order; names compare trimmed and
 * case-insensitively. A name that appears once maps to just its own id.
 */
fun mergeFoldersByName(folders: List<Pair<Long, String>>): LinkedHashMap<Long, List<Long>> {
    val byName = LinkedHashMap<String, MutableList<Long>>()
    folders.forEach { (id, name) -> byName.getOrPut(name.trim().lowercase()) { mutableListOf() } += id }
    return byName.values.associateTo(LinkedHashMap()) { ids -> ids.first() to ids.toList() }
}

/** The id the rail shows folder [id] under: the first of its same-named group in [merged], else its own. */
fun railFolderId(merged: Map<Long, List<Long>>, id: Long): Long =
    merged.entries.firstOrNull { id in it.value }?.key ?: id

/**
 * The selection once other playlists are on screen. A folder belongs to one playlist, and left as it was it went on
 * listing that playlist's items under the one just chosen: the new playlist's folder of the same name takes its
 * place, or everything when it has none. [here] are the (id, name) of the folders now on screen.
 */
fun folderAfterSwitch(key: LiveKey, name: String?, here: List<Pair<Long, String>>): LiveKey {
    if (key !is LiveKey.Folder || here.any { it.first == key.id }) return key
    val wanted = name?.trim()?.lowercase() ?: return LiveKey.All
    return here.firstOrNull { it.second.trim().lowercase() == wanted }?.let { LiveKey.Folder(it.first) } ?: LiveKey.All
}

/** [folderAfterSwitch] for the playlists [sourceIds]. */
suspend fun CategoryDao.afterSwitch(key: LiveKey, sourceIds: List<Long>, type: MediaType): LiveKey {
    if (key !is LiveKey.Folder) return key
    val here = observe(sourceIds.ifEmpty { listOf(-1L) }, type).first().map { it.id to it.name }
    return folderAfterSwitch(key, getById(key.id)?.name, here)
}
