package tv.own.owntv.launcher

import android.app.SearchManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.BaseColumns
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.EpgMatchResolver
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.epg.EpgShift
import tv.own.owntv.core.epg.linkedLogoUrl
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.live.withRepeats
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/**
 * The TV's own search (the microphone on the home screen) asks this for channels: each answer is the
 * channel's logo, its name and what is on now, and choosing it opens the channel in SkMate.
 *
 * Read-only and bounded: the name index answers, a handful of rows come back, and a slow database gives
 * an empty answer after a short wait instead of holding the system search.
 *
 * Hidden channels and groups stay hidden, and adult groups never show here on any profile: this search
 * is outside the app, where there is no PIN to ask for.
 */
class GlobalSearchProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(COLUMNS)
        val text = (selectionArgs?.firstOrNull() ?: uri.lastPathSegment).orEmpty().trim()
        if (text.length < MIN_QUERY || text == SearchManager.SUGGEST_URI_PATH_QUERY) return cursor
        val koin = GlobalContext.getOrNull() ?: return cursor
        val fts = SearchReader.ftsQuery(text) ?: return cursor
        runCatching {
            runBlocking {
                withTimeoutOrNull(TIMEOUT_MS) {
                    val sources = activeProfileSources(koin.get<SettingsRepository>(), koin.get<SourceDao>()).first()
                    val ids = sources.liveSourceIds.ifEmpty { return@withTimeoutOrNull }
                    val epg = koin.get<EpgDao>()
                    val offset = koin.get<SettingsRepository>().epgOffsetMinutes.first()
                    val now = System.currentTimeMillis()
                    val cust = koin.get<CustomizationStore>().observe(sources.profileId, MediaType.LIVE).first()
                    val hiddenGroups = AdultCategoryClassifier.hiddenCategoryIds(
                        koin.get<CategoryDao>().observe(ids, MediaType.LIVE).first(),
                        cust.hiddenCategories,
                        isKidsProfile = true,
                    )
                    val channels = koin.get<ChannelDao>()
                    val found = channels.searchListDetailedFts(fts, ids, MAX_ROWS_READ)
                    val rules = channels.withRepeats(cust.copy(hideAdult = true), ids, found.map { it.channel })
                    val shown = found.asSequence()
                        .filter {
                            val ch = it.channel
                            // The TV's own search never shows adult channels, locked or not.
                            !rules.hidesChannel(ch) && !rules.isRepeat(ch) && ch.categoryId !in hiddenGroups &&
                                !cust.isAdultItem(CustomizeKeys.channel(ch), ch.name)
                        }
                        .take(MAX_RESULTS)
                        .toList()
                    val guides = EpgMatchResolver(cust.epgMatches)
                    shown.forEach { found ->
                        val ch = found.channel
                        val name = cust.itemNames[CustomizeKeys.channel(ch)] ?: ch.name
                        // The guide this channel has in the app: its own link and time shift come first.
                        val at = EpgShift.toStored(now, EpgShift.minutesFor(cust, ch, offset))
                        val guide = guides.epgIdFor(ch) ?: ch.epgChannelId
                        val onAir = guide?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                            ?.let { key -> epg.upcomingOnce(key, at, 1).firstOrNull()?.takeIf { it.startMs <= at }?.title }
                        val link = LauncherDeepLink.Live(sourceId = ch.sourceId, remoteId = ch.remoteId, name = ch.name, itemId = ch.id).toUri()
                        cursor.addRow(
                            arrayOf<Any?>(
                                ch.id,
                                name,
                                onAir ?: found.categoryName,
                                ch.linkedLogoUrl,
                                link.toString(),
                                "application/vnd.skmate.channel",
                                1,
                                ch.id.toString(),
                            ),
                        )
                    }
                }
            }
        }
        return cursor
    }

    override fun getType(uri: Uri): String = SearchManager.SUGGEST_MIME_TYPE
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        val COLUMNS = arrayOf(
            BaseColumns._ID,
            SearchManager.SUGGEST_COLUMN_TEXT_1,
            SearchManager.SUGGEST_COLUMN_TEXT_2,
            SearchManager.SUGGEST_COLUMN_RESULT_CARD_IMAGE,
            SearchManager.SUGGEST_COLUMN_INTENT_DATA,
            SearchManager.SUGGEST_COLUMN_CONTENT_TYPE,
            SearchManager.SUGGEST_COLUMN_IS_LIVE,
            SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID,
        )
        const val MIN_QUERY = 2
        const val MAX_RESULTS = 12

        /** Read past the answers wanted, so hidden rows do not leave the list short. */
        const val MAX_ROWS_READ = 80
        const val TIMEOUT_MS = 1_500L
    }
}
