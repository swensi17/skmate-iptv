package tv.own.owntv.core.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.network.TrustedServers

/**
 * The servers of the playlists [ids]: the playlist's own, its guide's and those its channels and films are on. Read
 * again after each sync, since a provider moves its streams. With no such playlist nothing is read at all.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun trustedPlaylistServers(ids: Flow<Set<Long>>, sourceDao: SourceDao): Flow<Set<String>> = ids.flatMapLatest { trusted ->
    if (trusted.isEmpty()) return@flatMapLatest flowOf(emptySet<String>())
    sourceDao.observeAll()
        .map { all -> all.filter { it.id in trusted } }
        .distinctUntilChangedBy { all -> all.map { listOf(it.id, it.url, it.epgUrl, it.lastSyncAt) } }
        .map { sources ->
            sources.flatMap { listOfNotNull(it.url, it.epgUrl) + sourceDao.secureServers(it.id) }
                .mapNotNullTo(HashSet<String>()) { TrustedServers.hostOf(it) }
        }
}
