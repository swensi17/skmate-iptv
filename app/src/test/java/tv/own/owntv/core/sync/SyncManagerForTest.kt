package tv.own.owntv.core.sync

import android.content.Context
import okhttp3.OkHttpClient
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.BulkInsertHelper
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.live.ConnectionLimits
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.parser.M3uParser
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.stalker.StalkerAuthManager
import tv.own.owntv.core.stalker.StalkerClient
import tv.own.owntv.core.sync.work.CatalogSyncScheduler

/** The whole import as the app runs it, but for what only a portal asks. The network is as the app sets it. */
internal fun syncManager(context: Context, db: OwnTVDatabase): SyncManager {
    val http = HttpClient(OkHttpClient.Builder().retryOnConnectionFailure(false).build())
    return SyncManager(
        context = context,
        sourceDao = db.sourceDao(),
        categoryDao = db.categoryDao(),
        channelDao = db.channelDao(),
        movieDao = db.movieDao(),
        seriesDao = db.seriesDao(),
        xtream = XtreamClient(http),
        m3u = M3uParser(),
        http = http,
        bulkInsertHelper = BulkInsertHelper(db),
        stalkerClient = neverAsked<StalkerClient>(),
        stalkerAuth = neverAsked<StalkerAuthManager>(),
        activityTracker = SyncActivityTracker(),
        customize = CustomizationStore(context),
        settings = SettingsRepository(context, LocaleStore.from(context)),
        connectionLimits = neverAsked<ConnectionLimits>(),
        catalogBackfillDao = db.catalogBackfillDao(),
        catalogSyncScheduler = neverAsked<CatalogSyncScheduler>(),
        catalogPriority = neverAsked<CatalogPriority>(),
    )
}

internal inline fun <reified T> neverAsked(): T {
    val unsafe = Class.forName("sun.misc.Unsafe")
    val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return unsafe.getMethod("allocateInstance", Class::class.java).invoke(instance, T::class.java) as T
}
