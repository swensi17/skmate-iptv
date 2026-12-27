package tv.own.owntv.player.engine

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import org.videolan.libvlc.LibVLC
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.player.LiveDiagnosticsLog
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * libVLC's native libraries, a third of the app's size and not in the APK: fetched in the background after the first
 * screen, and loaded from the app's private folder. Until they are here live channels play on the system player, and
 * nothing ever waits for them. A box where they cannot be had stays on the system player.
 */
object VlcEngine {
    private val _percent = MutableStateFlow<Int?>(null)

    /** How much of it has come while it is not here yet; null once it is, or where there is nothing to fetch. */
    val percent: StateFlow<Int?> = _percent.asStateFlow()

    private val _here = MutableStateFlow(false)

    /** It is in its place: a channel that needs it can be opened. */
    val here: StateFlow<Boolean> = _here.asStateFlow()

    @Volatile private var loaded = false

    /** It would not load in this process. Half of it may be in memory, so it is not tried again before the next start. */
    @Volatile private var broken = false
    @Volatile private var store: EngineStore? = null
    @Volatile private var fetching: Thread? = null

    /** The viewer is waiting for it: no holding back, and no waiting for the next try. */
    @Volatile private var wanted = false
    private val turn = Object()

    /**
     * Puts it in place in the background if it is not there, and says so with [onReady] (off the interface thread);
     * at once when it already is. Called once, from the application's start.
     */
    fun start(context: Context, onReady: () -> Unit) {
        val app = context.applicationContext
        val own = open(app)
        if (bundled(app) || own?.installed() == true) {
            _here.value = true
            onReady()
            own?.let { s -> background("engine-tidy") { s.tidy() } }
            return
        }
        if (own == null || gaveUp(app)) return
        _percent.value = 0
        fetching = background("engine-fetch") { fetchUntilHere(app, own, onReady) }
    }

    /** The viewer asked for it, or a channel needs it: the download goes at full speed from now. */
    fun want() {
        if (loaded || fetching == null) return
        synchronized(turn) { wanted = true; turn.notifyAll() }
    }

    /**
     * Loads it if it is here. False: this channel plays on another player. LibVLC's own loader ends the process when a
     * library is missing, so its mark is set by hand, and only after every library has really loaded.
     */
    fun load(context: Context): Boolean {
        if (loaded) return true
        if (broken) return false
        return synchronized(this) { loaded || (!broken && loadNow(context.applicationContext)) }
    }

    private fun loadNow(app: Context): Boolean {
        val pack = open(app)
        val files = when {
            bundled(app) -> NAMES.map { File(app.applicationInfo.nativeLibraryDir, it) }
            pack?.installed() == true && !gaveUp(app) -> NAMES.map { name -> pack.file(EngineLib(name, 0L, "")) }
            else -> return false
        }
        // Counted before, and forgotten after: a library that takes the process down is not met at every start.
        val tries = marks(app).getInt(triesKey(), 0)
        marks(app).edit().putInt(triesKey(), tries + 1).commit()
        val done = runCatching {
            val mark = LibVLC::class.java.getDeclaredField("sLoaded").apply { isAccessible = true }
            System.loadLibrary("c++_shared")
            files.forEach { System.load(it.absolutePath) }
            mark.setBoolean(null, true)
        }
        if (done.isSuccess) {
            marks(app).edit().remove(triesKey()).apply()
            loaded = true
            return true
        }
        LiveDiagnosticsLog.event("libVLC would not load: ${done.exceptionOrNull()?.message}")
        broken = true
        // Fetched anew once; after a second refusal this box keeps to the system player until the app is updated.
        if (!bundled(app)) pack?.remove()
        return false
    }

    private fun fetchUntilHere(app: Context, own: EngineStore, onReady: () -> Unit) {
        own.tidy()
        pause(FIRST_WAIT_MS)
        var tried = 0
        while (true) {
            val outcome = runCatching { own.fetch(addresses(app), { _percent.value = it }, ::pace) }
                .getOrElse { LiveDiagnosticsLog.event("libVLC download: ${it.message}"); EngineStore.Outcome.FAILED }
            if (outcome == EngineStore.Outcome.READY) break
            LiveDiagnosticsLog.event("libVLC is not here yet: $outcome ${own.trouble}")
            synchronized(turn) { wanted = false }
            pause(RETRY_MS[minOf(tried++, RETRY_MS.lastIndex)])
        }
        LiveDiagnosticsLog.event("libVLC has come")
        _percent.value = null
        fetching = null
        onReady()
        _here.value = true
    }

    /** Unasked, the download leaves most of the line to the channel being watched. */
    private fun pace(bytes: Int): Boolean {
        if (!wanted) pause(bytes * MS_PER_SEC / QUIET_BYTES_PER_SEC)
        return true
    }

    /** Waits [ms], or until the viewer wants it. */
    private fun pause(ms: Long) = synchronized(turn) {
        val until = System.nanoTime() + ms * NANOS_IN_MS
        while (!wanted) {
            val left = (until - System.nanoTime()) / NANOS_IN_MS
            if (left <= 0) return@synchronized
            turn.wait(left)
        }
    }

    private fun open(app: Context): EngineStore? {
        store?.let { return it }
        // The folder the installer put this app's own libraries in is named after what they were built for.
        val abi = ABI_OF_FOLDER[File(app.applicationInfo.nativeLibraryDir).name] ?: return null
        val pack = EnginePacks.vlc(abi) ?: return null
        // Not in the backup of the app's data: another device may need another build.
        return EngineStore(folder(app), pack, ::client).also { store = it }
    }

    /**
     * The app's own client: the viewer's proxy and DNS, and the Let's Encrypt roots Android 7.0 lacks, which both
     * addresses need. Asked for at the download, since this object starts before the app's parts are built.
     */
    private fun client(): OkHttpClient {
        val shared = org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<OkHttpClient>() ?: throw java.io.IOException("the app is not up")
        return shared.newBuilder().readTimeout(TIMEOUT_S, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
    }

    /** Where it is kept. A box with no room left to start the app gives it up: channels play on the system player. */
    fun folder(context: Context): File = File(context.noBackupFilesDir, "engine")

    /** A build that carries it inside, as every one did before. */
    private fun bundled(app: Context) = NAMES.all { File(app.applicationInfo.nativeLibraryDir, it).exists() }

    /** A maintainer build only: the address of a test server from a file put on the TV over adb. */
    private fun addresses(app: Context): List<String> {
        if (!CoreBuildInfo.devTools) return EnginePacks.ADDRESSES
        val own = runCatching { File(app.getExternalFilesDir(null), TEST_URL_FILE).readLines() }.getOrNull().orEmpty()
        return own.map { it.trim() }.filter { it.startsWith("http") }.ifEmpty { EnginePacks.ADDRESSES }
    }

    private fun marks(app: Context) = app.getSharedPreferences("vlc_engine", Context.MODE_PRIVATE)
    private fun triesKey() = "tries-${EnginePacks.VLC_VERSION}-${CoreBuildInfo.versionCode}"
    private fun gaveUp(app: Context) = marks(app).getInt(triesKey(), 0) >= MAX_TRIES

    private fun background(name: String, work: () -> Unit): Thread =
        Thread({ runCatching(work) }, name).apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }

    private val NAMES = listOf("libvlc.so", "libvlcjni.so")
    private val ABI_OF_FOLDER = mapOf("arm" to "armeabi-v7a", "arm64" to "arm64-v8a", "x86_64" to "x86_64")
    private val RETRY_MS = longArrayOf(60_000L, 300_000L, 900_000L, 3_600_000L, 21_600_000L)
    private const val TEST_URL_FILE = "engine-test-url.txt"
    private const val MAX_TRIES = 2
    private const val FIRST_WAIT_MS = 15_000L
    private const val QUIET_BYTES_PER_SEC = 512 * 1024L
    private const val MS_PER_SEC = 1_000L
    private const val NANOS_IN_MS = 1_000_000L
    private const val TIMEOUT_S = 30L
}
