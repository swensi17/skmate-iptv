package tv.own.owntv.core.companion

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.BindException
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import tv.own.owntv.core.R
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.model.SourceType

/**
 * Owns the page a phone opens on this device ([LanServer], the windows with a QR) and the listener of the sync between two
 * devices ([CompanionHttpServer]); one of them at a time. Registered as a Koin `single`, so every screen shares it.
 *
 * What a phone sends only fills a form or asks a question on the TV; nothing starts by itself. A playlist is exposed two ways:
 *  - [payloads] — a live event stream, used by the Remote screen to know when to hand off; and
 *  - [lastPayload] — the retained latest value, so the Manual form (which subscribes *after* the
 *    hand-off navigation) still sees it. A replay-0 SharedFlow alone would drop it in that window.
 *
 * A window's port is open only while the window is on the screen: it closes with [stop], when the app leaves the screen
 * (and opens anew, with a new QR, when it is back) and after ten minutes.
 */
class CompanionController(
    context: Context,
    private val localeStore: LocaleStore,
    private val sourceDao: tv.own.owntv.core.database.dao.SourceDao,
) {

    private val housekeeping = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val appContext = context.applicationContext
    private val server = CompanionHttpServer(appContext, localeStore)
    private val lan = LanServer()

    /** The window now on the screen, whether its port is open or not. */
    private class Window(val mode: CompanionMode, val port: Int, val file: File?)

    // All under this object's lock.
    private var window: Window? = null
    private var ending: Job? = null

    init {
        (appContext as? Application)?.registerActivityLifecycleCallbacks(OnScreen())
    }

    private val _state = MutableStateFlow<CompanionServerState>(CompanionServerState.Idle)
    val state: StateFlow<CompanionServerState> = _state.asStateFlow()

    private val _payloads = MutableSharedFlow<CompanionPayload>(extraBufferCapacity = 8)
    val payloads: SharedFlow<CompanionPayload> = _payloads.asSharedFlow()

    private val _lastPayload = MutableStateFlow<CompanionPayload?>(null)
    val lastPayload: StateFlow<CompanionPayload?> = _lastPayload.asStateFlow()

    /** Backup files uploaded from the remote device in [startForBackupRestore] mode, saved to cache and emitted here. */
    private val _backups = MutableSharedFlow<File>(extraBufferCapacity = 4)
    val backups: SharedFlow<File> = _backups.asSharedFlow()

    /** Cache folder the remote-export flow writes the backup into before serving it for download. */
    val backupExportDir: File get() = File(appContext.cacheDir, "remote-backup-export").apply { mkdirs() }

    /** Image files uploaded from the remote device in [startForImageUpload] mode, saved to cache and emitted here. */
    private val _images = MutableSharedFlow<File>(extraBufferCapacity = 4)
    val images: SharedFlow<File> = _images.asSharedFlow()

    private val _tmdbConfigs = MutableSharedFlow<CompanionServiceConfig>(extraBufferCapacity = 4)
    val tmdbConfigs: SharedFlow<CompanionServiceConfig> = _tmdbConfigs.asSharedFlow()
    private val _openSubtitlesConfigs = MutableSharedFlow<CompanionServiceConfig>(extraBufferCapacity = 4)
    val openSubtitlesConfigs: SharedFlow<CompanionServiceConfig> = _openSubtitlesConfigs.asSharedFlow()

    /** Starts the add-source companion server (the original Remote add-source flow). */
    fun start(port: Int) = openWindow(Window(CompanionMode.ADD_SOURCE, port, null))

    /** Starts the companion server in backup-restore mode: the remote device uploads a backup JSON, emitted on [backups]. */
    fun startForBackupRestore(port: Int) = openWindow(Window(CompanionMode.BACKUP_RESTORE, port, null))

    /** Starts the companion server in backup-download mode, serving [file] for the remote device to download. */
    fun startForBackupDownload(port: Int, file: File) = openWindow(Window(CompanionMode.BACKUP_DOWNLOAD, port, file))

    /**
     * Starts the companion server for local sync between two OwnTV devices.
     *
     * The only mode that both receives and serves in one session, because a merge does both: an
     * uploaded container arrives on [backups] exactly as it does in backup-restore mode, and [file]
     * — this device's own export, prepared by the caller — is what the other device downloads.
     *
     * [info] answers "who are you", [onPair] mints a lasting secret for a device that presented the
     * right PIN, and [secrets] are the ones already issued, each accepted in place of the PIN so only
     * the first sync between two devices asks the user for anything.
     */
    fun startForLocalSync(
        port: Int,
        file: File?,
        info: () -> String,
        onPair: (name: String, address: String, deviceId: String) -> String?,
        secrets: () -> Set<String>,
    ) {
        stop()
        _state.value = CompanionServerState.Starting
        val pin = SecureRandom().nextInt(PINS).toString().padStart(PIN_LENGTH, '0')
        try {
            val urls = server.start(
                port = port,
                pin = pin,
                downloadFile = file,
                syncInfo = info,
                onPair = onPair,
                pairedSecrets = secrets,
                onBackup = ::onBackupUploaded,
                onLocked = {
                    // The server has already stopped itself; just reflect it on the TV so the user
                    // knows why the link went away and that restarting gives them a new PIN.
                    Log.w(TAG, "Local sync locked out after repeated wrong PINs")
                    _state.value = CompanionServerState.Locked
                },
            )
            _state.value = CompanionServerState.Listening(port, urls, pin, CompanionLink.renderQr(CompanionLink.lanUrl(port)))
        } catch (e: IOException) {
            Log.w(TAG, "Failed to start the local sync listener", e)
            _state.value = CompanionServerState.Failed(if (e is BindException) CompanionFailure.PortInUse(port) else CompanionFailure.Unavailable)
        }
    }

    /** Starts the companion server in image-upload mode: the remote device sends a background image, emitted on [images]. */
    fun startForImageUpload(port: Int) = openWindow(Window(CompanionMode.IMAGE_UPLOAD, port, null))

    fun startForTmdbConfig(port: Int) = openWindow(Window(CompanionMode.TMDB_CONFIG, port, null))
    fun startForOpenSubtitlesConfig(port: Int) = openWindow(Window(CompanionMode.OPEN_SUBTITLES_CONFIG, port, null))

    /** The window on the screen once more, with a new QR and new digits. */
    @Synchronized
    fun renew() {
        window?.let(::openWindow)
    }

    /** Opens the window anew when the TV's address is no longer the one in its QR (Wi-Fi came up, another network). */
    @Synchronized
    fun follow() {
        val shown = window ?: return
        val state = _state.value
        val moved = when (state) {
            is CompanionServerState.Listening -> state.urls.firstOrNull()?.let { "//${LanAddress.home(appContext)}:" !in it } == true
            is CompanionServerState.Failed -> state.failure == CompanionFailure.NoHomeNetwork && LanAddress.home(appContext) != null
            else -> false
        }
        if (moved) openWindow(shown)
    }

    @Synchronized
    private fun openWindow(asked: Window) {
        closeAll()
        // One of its own each time: what is still on its way to the window before finds another one here.
        val next = Window(asked.mode, asked.port, asked.file)
        window = next
        _lastPayload.value = null
        _state.value = CompanionServerState.Starting
        val host = LanAddress.home(appContext)
        if (host == null) {
            _state.value = CompanionServerState.Failed(CompanionFailure.NoHomeNetwork)
            return
        }
        try {
            val open = lan.open(host, next.port, contents(next))
            _state.value = CompanionServerState.Listening(
                port = open.port,
                urls = listOf(open.address),
                pin = open.pin,
                // The key goes after the `#`: a browser sends that part to nobody.
                qr = CompanionLink.renderQr("${open.address}#${open.key}"),
            )
            ending = housekeeping.launch {
                delay(LanServer.LIFE_MS)
                expire(next)
            }
        } catch (e: IOException) {
            Log.w(TAG, "The phone's page did not open", e)
            _state.value = CompanionServerState.Failed(CompanionFailure.Unavailable)
        }
    }

    @Synchronized
    private fun expire(shown: Window) {
        if (window !== shown || _state.value !is CompanionServerState.Listening) return
        lan.close()
        _state.value = CompanionServerState.Expired
    }

    private fun contents(shown: Window): LanWindow {
        val page = { LanPage.window(localized(), shown.mode) }
        val locked = { hidePin(shown) }
        return when (shown.mode) {
            CompanionMode.BACKUP_DOWNLOAD -> LanWindow(page, give = { shown.file?.takeIf(File::exists)?.let { it.name to it.readBytes() } }, onPinLocked = locked)
            CompanionMode.TMDB_CONFIG, CompanionMode.OPEN_SUBTITLES_CONFIG -> LanWindow(page, receive = { serviceConfig(shown.mode, it.fields) }, onPinLocked = locked)
            CompanionMode.IMAGE_UPLOAD -> LanWindow(page, receive = ::image, takesFiles = true, onPinLocked = locked)
            CompanionMode.BACKUP_RESTORE -> LanWindow(page, receive = ::backup, takesFiles = true, onPinLocked = locked)
            CompanionMode.ADD_SOURCE, CompanionMode.LOCAL_SYNC -> LanWindow(page, receive = ::playlist, takesFiles = true, onPinLocked = locked)
        }
    }

    /** The digits were guessed at: the QR goes on working, they do not. */
    @Synchronized
    private fun hidePin(shown: Window) {
        val state = _state.value
        if (window === shown && state is CompanionServerState.Listening) _state.value = state.copy(pin = "")
    }

    private fun localized(): Context = AppLocale.wrap(appContext, localeStore.readBlocking())

    /** Null when the playlist is taken; else what the page says. */
    private fun playlist(mail: LanMail): String? {
        val type = when (mail.fields.optString("kind")) {
            "m3u" -> SourceType.M3U
            "xtream" -> SourceType.XTREAM
            "stalker" -> SourceType.STALKER
            else -> null
        }
        val file = mail.file?.takeIf { type == SourceType.M3U && it.size > 0 }
        val payload = type?.let { CompanionHttpProtocol.parsePayload("application/json", mail.fields.toString(), it, withFile = file != null) }
            ?: return localized().getString(
                if (PlaylistInput.isForeign(mail.fields.optString("url"))) R.string.setup_error_foreign_link else R.string.companion_error_missing_fields,
            )
        val saved = if (file == null) payload else saveUpload(payload.copy(server = "")) { file.writeTo(it) }
        if (file != null && saved.server.isEmpty()) return localized().getString(R.string.companion_could_not_read)
        Log.d(TAG, "Received a ${saved.type} playlist from a phone")
        deliver(saved)
        return null
    }

    private fun backup(mail: LanMail): String? {
        val file = mail.file?.takeIf { it.size > 0 && mail.fields.optString("kind") == "backup" } ?: return localized().getString(R.string.companion_error_empty_backup)
        return keep("owntv-remote-restore", ".own", file, _backups)
    }

    private fun image(mail: LanMail): String? {
        // The same kinds as the TV's own file picker takes.
        val extension = IMAGES[mail.fields.optString("fileType").lowercase()]
        val file = mail.file?.takeIf { it.size > 0 && extension != null && mail.fields.optString("kind") == "image" }
            ?: return localized().getString(R.string.companion_error_invalid_image)
        return keep("owntv-remote-bg", extension.orEmpty(), file, _images)
    }

    private fun keep(name: String, extension: String, from: LanFile, to: MutableSharedFlow<File>): String? = try {
        val file = File.createTempFile(name, extension, appContext.cacheDir)
        from.writeTo(file)
        to.tryEmit(file)
        null
    } catch (e: IOException) {
        Log.w(TAG, "What the phone sent was not kept", e)
        localized().getString(R.string.companion_could_not_read)
    }

    private fun serviceConfig(mode: CompanionMode, fields: JSONObject): String? {
        // The account belongs to the OpenSubtitles page only.
        val account = mode == CompanionMode.OPEN_SUBTITLES_CONFIG
        val config = CompanionServiceConfig(
            apiKey = fields.optString("apiKey").trim(),
            serverUrl = fields.optString("serverUrl").trim(),
            username = if (account) fields.optString("username").trim() else "",
            // NOT trimmed: spaces can be part of a password, and eating them would give an "invalid credentials" nobody can explain.
            password = if (account) fields.optString("password") else "",
        )
        val wrong = when {
            config.apiKey.isBlank() && config.serverUrl.isBlank() && config.username.isBlank() && config.password.isEmpty() ->
                if (account) R.string.companion_service_config_empty_account else R.string.companion_service_config_empty
            config.apiKey.isNotBlank() && !API_KEY.matches(config.apiKey) -> R.string.companion_service_config_invalid_key
            config.serverUrl.isNotBlank() && !isHttps(config.serverUrl) -> R.string.companion_service_config_invalid_url
            // Length only: OpenSubtitles publishes no charset, and a guessed one would lock real accounts out.
            config.username.length > MAX_LOGIN || config.password.length > MAX_LOGIN -> R.string.companion_service_config_invalid_credentials
            else -> null
        }
        if (wrong != null) return localized().getString(wrong)
        (if (account) _openSubtitlesConfigs else _tmdbConfigs).tryEmit(config)
        return null
    }

    private fun isHttps(url: String): Boolean = runCatching { java.net.URI(url).let { it.scheme == "https" && !it.host.isNullOrBlank() } }.getOrDefault(false)

    /**
     * Persists an uploaded backup to a cache file and emits it for the restore UI to inspect.
     *
     * Two wire shapes, because a `.own` container is binary while the old `.json` was not:
     * a **data-URL** (`data:...;base64,…`) is decoded back to bytes — the same trick the background
     * image upload uses, so the socket layer stays text-only — and anything else is a legacy JSON
     * backup pasted through verbatim. The extension follows suit so the restore path's format sniff
     * and the temp file agree.
     */
    private fun onBackupUploaded(text: String) {
        runCatching {
            val base64 = text.substringAfter("base64,", missingDelimiterValue = "")
                .takeIf { text.startsWith("data:") && it.isNotBlank() }
            val bytes = base64?.let { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }
            val file = File.createTempFile(
                "owntv-remote-restore",
                if (bytes != null) ".own" else ".json",
                appContext.cacheDir,
            )
            if (bytes != null) file.writeBytes(bytes) else file.writeText(text)
            Log.d(TAG, "Received remote backup (${file.length()} bytes) → ${file.name}")
            file
        }.onSuccess { _backups.tryEmit(it) }
            .onFailure { Log.w(TAG, "Failed to persist uploaded backup", it) }
    }

    /**
     * Writes a playlist uploaded through the companion page into the app's own storage and returns
     * the payload with `server` pointing at it. Anything else passes through untouched.
     *
     * `filesDir`, not `cacheDir`: the remote browser only *fills* the form — the TV user presses Start Import
     * later, possibly much later, and the system may evict a cache file in between. The saved path is
     * absolute, which is exactly what `M3uSyncer` already recognises as a local playlist.
     *
     * On a write failure the payload is returned unchanged, so the TV shows an empty URL box rather
     * than a path to a file that is not there.
     */
    private fun savePlaylistUpload(payload: CompanionPayload): CompanionPayload {
        if (payload.playlistContent.isBlank()) return payload
        return saveUpload(payload) { it.writeText(payload.playlistContent) }
    }

    private fun saveUpload(payload: CompanionPayload, write: (File) -> Unit): CompanionPayload =
        runCatching {
            val dir = File(appContext.filesDir, PLAYLIST_UPLOAD_DIR).apply { mkdirs() }
            val name = safePlaylistName(payload.playlistFileName)
            // Never over a file already there: two uploads named alike were one playlist from then on.
            val file = File(dir, name).takeIf { !it.exists() } ?: File(dir, "${System.currentTimeMillis()}-$name")
            write(file)
            pruneUploads(dir)
            Log.d(TAG, "Saved uploaded playlist (${file.length()} bytes) → ${file.name}")
            payload.copy(server = file.absolutePath, playlistContent = "")
        }.getOrElse {
            Log.w(TAG, "Failed to save uploaded playlist", it)
            payload.copy(playlistContent = "")
        }

    /**
     * Keeps the newest few uploads: a playlist can be megabytes, and one that was never imported would sit here
     * forever. The file of an added playlist stays whatever its age, or that playlist could not be read again.
     */
    private fun pruneUploads(dir: File) {
        housekeeping.launch {
            runCatching {
                val inUse = sourceDao.getAllOnce().mapTo(HashSet()) { it.url }
                dir.listFiles().orEmpty().filter { it.absolutePath !in inUse }.sortedByDescending { it.lastModified() }
                    .drop(MAX_KEPT_UPLOADS).forEach { it.delete() }
            }.onFailure { Log.w(TAG, "Upload cleanup skipped", it) }
        }
    }

    /**
     * A filename safe to write: the upload names the file, and the name arrives from a browser. Only
     * the last path segment is kept and only safe characters survive it, so `../../databases/owntv`
     * cannot escape the upload directory.
     */
    private fun safePlaylistName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .filter { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
            .trimStart('.')
            .takeLast(64)
        return if (base.length > 4 && base.contains('.')) base else "playlist-${System.currentTimeMillis()}.m3u"
    }

    /** The window left the screen, or the sync is switched off: nothing listens any more. */
    @Synchronized
    fun stop() {
        window = null
        closeAll()
        _state.value = CompanionServerState.Idle
    }

    private fun closeAll() {
        ending?.cancel()
        ending = null
        lan.close()
        server.stop()
    }

    /** The app left the screen: the port closes, but the window is remembered. The sync between devices is not touched. */
    @Synchronized
    private fun leave() {
        if (window == null || _state.value !is CompanionServerState.Listening) return
        closeAll()
        _state.value = CompanionServerState.Starting
    }

    @Synchronized
    private fun comeBack() {
        val shown = window ?: return
        if (_state.value == CompanionServerState.Starting) openWindow(shown)
    }

    /** Counts the app's screens. Made after the first one has started: its end is still seen as the last. */
    private inner class OnScreen : Application.ActivityLifecycleCallbacks {
        private var started = 0

        override fun onActivityStarted(activity: Activity) {
            if (started++ == 0) comeBack()
        }

        override fun onActivityStopped(activity: Activity) {
            started = (started - 1).coerceAtLeast(0)
            if (started == 0) leave()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /** A playlist's text copied on the TV, kept as the phone page's uploads are; the file's path, or null. */
    fun savePlaylistText(content: String): String? =
        savePlaylistUpload(CompanionPayload(type = tv.own.owntv.core.model.SourceType.M3U, playlistContent = content)).server.ifBlank { null }

    /** A playlist file picked on this device: the address to load, or null when it is no playlist or could not be kept. */
    suspend fun savePlaylistFile(open: () -> InputStream?): String? {
        val dir = File(appContext.filesDir, PLAYLIST_UPLOAD_DIR)
        val file = File(dir, "${System.currentTimeMillis()}-$PICKED_NAME")
        return file.takeIf { keepPlaylist(it, open) }?.also { pruneUploads(dir) }?.absolutePath
    }

    /** A playlist file from the phone through the service, kept as the page's uploads are and handed on; false when it could not be kept. */
    suspend fun deliver(file: PhoneFile.Playlist): Boolean {
        val asked = CompanionPayload(type = tv.own.owntv.core.model.SourceType.M3U, name = file.name, playlistFileName = file.file)
        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { saveUpload(asked) { it.writeBytes(file.bytes) } }
        if (saved.server.isEmpty()) return false
        deliver(saved)
        return true
    }

    /** A playlist that came another way (the SkMate service, [PhoneRelay]): handed on exactly as the page's own. */
    fun deliver(payload: CompanionPayload) {
        _lastPayload.value = payload
        _payloads.tryEmit(payload)
    }

    /** A playlist copied on this TV, handed on like the page's own; false when its text could not be kept. */
    fun deliver(found: ClipboardPlaylist): Boolean {
        val address = when (found) {
            is ClipboardPlaylist.Link -> found.url
            is ClipboardPlaylist.Text -> savePlaylistText(found.content) ?: return false
        }
        deliver(CompanionPayload(type = tv.own.owntv.core.model.SourceType.M3U, server = address))
        return true
    }

    /** Clears [lastPayload] after the Manual Add Source form consumed it for pre-fill. */
    fun consumePayload() {
        _lastPayload.value = null
    }

    /** Permanent teardown for the app-wide singleton. */
    fun dispose() {
        stop()
        server.close()
    }

    private companion object {
        const val TAG = "CompanionController"
        const val PICKED_NAME = "playlist.m3u"

        /** Under `filesDir`, so an upload survives until the TV user actually imports it. */
        const val PLAYLIST_UPLOAD_DIR = "companion-playlists"
        const val MAX_KEPT_UPLOADS = 5
        const val MAX_LOGIN = 256
        const val PINS = 1_000_000
        const val PIN_LENGTH = 6
        val API_KEY = Regex("^[A-Za-z0-9._-]{8,256}$")
        val IMAGES = mapOf("image/jpeg" to ".jpg", "image/jpg" to ".jpg", "image/png" to ".png", "image/webp" to ".webp", "image/bmp" to ".bmp")
    }
}
