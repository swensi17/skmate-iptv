package tv.own.owntv.features.settings

import android.content.Context
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import coil3.SingletonImageLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * What the app keeps on the box and how to give the spare part back. The cache is only what is fetched
 * again by itself (pictures, a downloaded guide, subtitles); playlists, favourites and settings are
 * never in it, so clearing it asks no question.
 */
object AppStorage {
    /** How big the picture cache may grow: a share of the free space, smaller on a weak or nearly full box. */
    fun imageCacheBytes(context: Context): Long {
        val free = runCatching { context.cacheDir.usableSpace }.getOrDefault(0L).coerceAtLeast(0L)
        val lowSpec = runCatching { tv.own.owntv.core.player.PlayerBudget.of(context).lowSpec }.getOrDefault(false)
        val cap = if (lowSpec) LOW_SPEC_IMAGE_CACHE_BYTES else MAX_IMAGE_CACHE_BYTES
        val share = if (lowSpec) LOW_SPEC_SHARE else FREE_SHARE
        return minOf(cap, (free * share).toLong()).coerceAtLeast(MIN_IMAGE_CACHE_BYTES)
    }

    /** One look at the folders: what each part takes, in bytes. */
    data class Usage(val total: Long, val database: Long, val images: Long, val temporary: Long, val free: Long)

    fun measure(context: Context): Usage {
        val cache = context.cacheDir
        val images = sizeOf(File(cache, IMAGE_DIR)) + sizeOf(File(cache, LOGO_ART_DIR))
        val database = sizeOf(context.getDatabasePath(DB_PROBE).parentFile)
        val cacheAll = sizeOf(cache) + (context.externalCacheDir?.let(::sizeOf) ?: 0L)
        val total = sizeOf(File(context.applicationInfo.dataDir)) + (context.externalCacheDir?.let(::sizeOf) ?: 0L) +
            (context.getExternalFilesDir(null)?.let(::sizeOf) ?: 0L)
        return Usage(
            total = total,
            database = database,
            images = images,
            temporary = (cacheAll - images).coerceAtLeast(0L),
            free = runCatching { context.filesDir.usableSpace }.getOrDefault(0L),
        )
    }

    /**
     * Empties the cache and returns how much it freed. A file touched in the last minutes is left: a guide
     * still downloading or a recording being written lives there too.
     */
    fun clearCache(context: Context): Long {
        val before = sizeOf(context.cacheDir) + (context.externalCacheDir?.let(::sizeOf) ?: 0L)
        runCatching { SingletonImageLoader.get(context).diskCache?.clear() }
        runCatching { SingletonImageLoader.get(context).memoryCache?.clear() }
        val keepAfter = System.currentTimeMillis() - IN_USE_MS
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { dir ->
            dir.listFiles()?.forEach { f -> if (f.name != IMAGE_DIR) deleteOld(f, keepAfter) }
        }
        val after = sizeOf(context.cacheDir) + (context.externalCacheDir?.let(::sizeOf) ?: 0L)
        return (before - after).coerceAtLeast(0L)
    }

    /**
     * What may go when the box has no room left even to open the database, the least missed first: the pictures,
     * the other temporary files, a downloaded update. For the app's very start, before anything uses them.
     */
    fun spareParts(context: Context): List<() -> Unit> = listOf(
        { listOf(IMAGE_DIR, LOGO_ART_DIR).forEach { File(context.cacheDir, it).deleteRecursively() } },
        {
            val keepAfter = System.currentTimeMillis() - IN_USE_MS
            listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { deleteOld(it, keepAfter) }
        },
        { File(context.filesDir, UPDATES_DIR).deleteRecursively() },
        { tv.own.owntv.player.engine.VlcEngine.folder(context).deleteRecursively() },
    )

    private fun deleteOld(f: File, keepAfter: Long) {
        if (f.isDirectory) {
            f.listFiles()?.forEach { deleteOld(it, keepAfter) }
            if (f.listFiles().isNullOrEmpty()) f.delete()
        } else if (f.lastModified() < keepAfter) {
            f.delete()
        }
    }

    private fun sizeOf(f: File?): Long = when {
        f == null || !f.exists() -> 0L
        f.isFile -> f.length()
        else -> f.listFiles()?.sumOf { sizeOf(it) } ?: 0L
    }

    private const val IMAGE_DIR = "image_cache"
    private const val LOGO_ART_DIR = "tv-live-logo-art"
    private const val UPDATES_DIR = "updates"
    private const val DB_PROBE = "probe"
    private const val MB = 1024L * 1024
    private const val MAX_IMAGE_CACHE_BYTES = 250L * MB
    private const val LOW_SPEC_IMAGE_CACHE_BYTES = 100L * MB
    private const val MIN_IMAGE_CACHE_BYTES = 32L * MB
    private const val FREE_SHARE = 0.05
    private const val LOW_SPEC_SHARE = 0.03
    private const val IN_USE_MS = 5L * 60 * 1000
}

/** Five lines of what is taken and the button. */
private const val ROWS = 6

/** Settings › App › App storage: how much SkMate takes, by part, and the button that clears the cache. */
@Suppress("FunctionNaming")
@Composable
fun AppStorageScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var round by remember { mutableIntStateOf(0) }
    var freed by remember { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val usage by produceState<AppStorage.Usage?>(null, round) {
        value = withContext(Dispatchers.IO) { AppStorage.measure(context) }
    }
    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rowsFocus.requestFocus() } }
    val counting = stringResource(R.string.storage_counting)
    fun size(bytes: Long?): String = bytes?.let { Formatter.formatShortFileSize(context, it) } ?: counting
    val u = usage
    val rows = ROWS
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_app)),
        title = stringResource(R.string.storage_title),
        count = pluralStringResource(R.plurals.settings_setting_count, rows, rows),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
    ) {
        StageSettingRow(
            OwnTVIcon.LAYERS, stringResource(R.string.storage_total), stringResource(R.string.storage_total_desc),
            SettingValue.Choice(size(u?.total)), onClick = {},
        )
        StageSettingRow(
            OwnTVIcon.EPG, stringResource(R.string.storage_guide), stringResource(R.string.storage_guide_desc),
            SettingValue.Choice(size(u?.database)), onClick = {},
        )
        StageSettingRow(
            OwnTVIcon.IMAGE, stringResource(R.string.storage_images),
            stringResource(R.string.storage_images_desc, size(AppStorage.imageCacheBytes(context))),
            SettingValue.Choice(size(u?.images)), onClick = {},
        )
        StageSettingRow(
            OwnTVIcon.FOLDER, stringResource(R.string.storage_temp), stringResource(R.string.storage_temp_desc),
            SettingValue.Choice(size(u?.temporary)), onClick = {},
        )
        StageSettingRow(
            OwnTVIcon.DOWNLOADS, stringResource(R.string.storage_free), null,
            SettingValue.Choice(size(u?.free)), onClick = {},
        )
        ClearCacheRow(freed?.let(::size), clearing) {
            if (!clearing) {
                clearing = true
                scope.launch {
                    freed = withContext(Dispatchers.IO) { AppStorage.clearCache(context) }
                    clearing = false
                    round++
                }
            }
        }
    }
}

/** The button: "Clear", then what the last press freed. */
@Suppress("FunctionNaming")
@Composable
private fun ClearCacheRow(freed: String?, clearing: Boolean, onClick: () -> Unit) {
    val done = freed?.let { stringResource(R.string.storage_cleared, it) }
    StageSettingRow(
        OwnTVIcon.TRASH, stringResource(R.string.storage_clear),
        stringResource(R.string.storage_clear_desc),
        // In the settings sheet the value is the line under the title: it says what was freed.
        SettingValue.Action(done ?: stringResource(R.string.common_clear)),
        enabled = !clearing,
        onClick = onClick,
    )
}
