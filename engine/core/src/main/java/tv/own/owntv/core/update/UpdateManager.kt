package tv.own.owntv.core.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import tv.own.owntv.core.CoreBuildInfo
import java.io.File
import java.io.IOException

/**
 * In-app updates straight from GitHub Releases: checks the repo's latest release, compares its tag
 * with the installed version, downloads the release APK, and hands it to the system installer.
 * No server of our own — each app's releases CI already publishes one APK per ABI flavour per tag
 * (`OwnTV-vX.Y.Z.apk` / `OwnTV-x86_64-vX.Y.Z.apk` on the television, `OwnTV-Mobile-…` on the phone),
 * and the asset matching this device's ABI is chosen, so updates also work on an x86_64 emulator.
 * **Which repository is asked is the host app's to say** — see [CoreBuildInfo.releaseRepo].
 */
class UpdateManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: tv.own.owntv.core.settings.SettingsRepository,
) {
    /**
     * [sha256]: the published sum of the file at [apkUrl], null where the release gives none.
     * [fromPage]: see [AppRelease.fromPage]; the file and its sum are asked before the download.
     */
    data class UpdateInfo(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val sha256: String? = null,
        val fromPage: Boolean = false,
    )

    sealed interface Failure {
        data class CheckHttp(val code: Int) : Failure
        data object NoCompatibleApk : Failure
        data object InvalidReleaseResponse : Failure
        data object CheckNetwork : Failure
        data class DownloadHttp(val code: Int) : Failure
        data object EmptyDownload : Failure
        data object DownloadNetwork : Failure
        data object Install : Failure

        /** Internal storage cannot hold the APK twice (download + install session). */
        data class NotEnoughSpace(val requiredBytes: Long) : Failure

        /** The file that arrived is truncated or not a readable OwnTV package — never install it. */
        data object DamagedDownload : Failure

        /** The system installer refused the package; [message] is its own wording when it gave one. */
        data class InstallRejected(val message: String?) : Failure

        /** The system does not let this app install anything: its "unknown apps" switch is off, or said to be. */
        data object NotAllowed : Failure

        /**
         * The downloaded package is signed with another key than the installed app, or is not newer. The
         * system would refuse it as a conflict; this says so before the installer is ever opened.
         */
        data object Conflict : Failure
    }

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val info: UpdateInfo) : State
        /** Downloading in the background: the app keeps working, and the card may be put away meanwhile. */
        data class Downloading(val percent: Int, val info: UpdateInfo? = null) : State

        /** Downloaded and checked; the system installer opens when the viewer presses Install. */
        data class Ready(val info: UpdateInfo) : State

        /** Update pressed: the file is being handed to the system installer, whose prompt comes next. */
        data class Installing(val info: UpdateInfo, val percent: Int) : State
        data class Failed(val failure: Failure, val retryInfo: UpdateInfo? = null) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private class DownloadHttpException(val code: Int) : IOException()
    private class EmptyDownloadException : IOException()
    private class NotEnoughSpaceException(val requiredBytes: Long) : IOException()
    private class DamagedDownloadException(reason: String) : IOException(reason)
    private class ConflictException(reason: String) : IOException(reason)

    private fun failureFor(error: Throwable, checking: Boolean): Failure = when (error) {
        is CheckHttpException -> Failure.CheckHttp(error.code)
        is DownloadHttpException -> Failure.DownloadHttp(error.code)
        is NoCompatibleApkException -> Failure.NoCompatibleApk
        is InvalidReleaseResponseException -> Failure.InvalidReleaseResponse
        is EmptyDownloadException -> Failure.EmptyDownload
        is NotEnoughSpaceException -> Failure.NotEnoughSpace(error.requiredBytes)
        is DamagedDownloadException -> Failure.DamagedDownload
        is ConflictException -> Failure.Conflict
        else -> if (checking) Failure.CheckNetwork else Failure.DownloadNetwork
    }

    val currentVersion: String = CoreBuildInfo.versionName

    private val answer = UpdateAnswer(File(context.filesDir, ANSWER_FILE))

    /** Asks GitHub for the newest release; moves to Available / UpToDate / a semantic failure. For the viewer's own press. */
    fun check() = look(byItself = false)

    /** The look the app makes on its own, at a start and every few hours: answered from the last one while that is fresh. */
    fun checkByItself() = look(byItself = true)

    private fun look(byItself: Boolean) {
        // A download in progress or one waiting to be installed is not thrown away by a new look.
        val now = _state.value
        if (now is State.Checking || now is State.Downloading || now is State.Ready || now is State.Installing) return
        _state.value = State.Checking
        scope.launch {
            val kept = if (byItself) answer.fresh() else null
            if (kept != null) {
                kept.info?.let { found(it) } ?: run { _state.value = State.Idle }
                return@launch
            }
            runCatching {
                val releases = LatestRelease(client, CoreBuildInfo.releaseRepo)
                val info = testReleaseUrl()?.let(releases::at) ?: releases.find(currentVersion)
                settings.recordUpdateCheck(System.currentTimeMillis())
                info?.let(answer::keep)
                // Nothing has been published yet, so there is nothing newer.
                if (info == null) _state.value = State.UpToDate else found(info)
            }.onFailure { error ->
                Log.w(TAG, "update check failed: ${error.message}", error)
                // A refusal is an answer too; without a network the next start asks again.
                if (error is CheckHttpException) answer.keep(null)
                _state.value = State.Failed(failureFor(error, checking = true))
            }
        }
    }

    private fun found(info: UpdateInfo) {
        if (!isNewer(info.version, currentVersion)) {
            dropOtherDownloads(keepStem = null) // the update went in: its file is not needed any more
            attempts.forget()
            _state.value = State.UpToDate
            return
        }
        // Already downloaded on an earlier run (the viewer pressed Later): no second download.
        val kept = apkFor(info.version)
        val whole = kept.isFile && runCatching { verifyApk(kept, info.sha256) }.isSuccess
        _state.value = if (whole) State.Ready(info) else State.Available(info)
        dropOtherDownloads(keepStem = stemFor(info.version))
        // The viewer pressed Update before the TV was switched off or the app was closed: carry on
        // from the bytes already on disk instead of asking again.
        if (!whole && acceptedFor(info.version).isFile && partFor(info.version).isFile) download()
    }

    /** A newer version picked by hand from the list of releases: offered like one a check has found. */
    fun offer(release: AppRelease) {
        val now = _state.value
        if (now is State.Checking || now is State.Downloading || now is State.Installing) return
        val info = UpdateInfo(release.version, notes = "", apkUrl = release.apkUrl, sha256 = release.sha256, fromPage = release.fromPage)
        if ((now as? State.Ready)?.info?.version != info.version) _state.value = State.Available(info)
    }

    /** Downloads the release APK, then opens the system installer at once (automatic updates). */
    fun downloadAndInstall() = download(installWhenDone = true)

    /**
     * Downloads the release APK in the background with progress. The app goes on working meanwhile; when the
     * file is in and checked the state becomes [State.Ready] and the system installer opens on [installReady]
     * (or right away with [installWhenDone]). The file is kept under the version's name, so pressing Later and
     * coming back does not download it again.
     */
    fun download(installWhenDone: Boolean = false) {
        val offered = (_state.value as? State.Available)?.info ?: return
        _state.value = State.Downloading(savedPercent(offered.version), offered)
        scope.launch {
            runCatching {
                val info = withFile(offered)
                val dir = updatesDir()
                val out = apkFor(info.version)
                val part = partFor(info.version)
                val meta = metaFor(info.version)
                // The viewer asked for this update: if the TV is switched off or the app closed halfway, the next
                // start picks it up again from the bytes already on disk.
                acceptedFor(info.version).createNewFile()
                var restarted = false
                while (true) {
                    val saved = readMeta(meta)
                    val canResume = saved != null && saved.url == info.apkUrl && saved.validator.isNotEmpty() &&
                        !saved.validator.startsWith("W/") && part.isFile && part.length() > 0
                    val offset = if (canResume) part.length() else 0L
                    if (!canResume) { part.delete(); meta.delete() }
                    val request = Request.Builder().url(info.apkUrl)
                        .header("User-Agent", tv.own.owntv.core.brand.BrandName.SHORT)
                        .apply { if (canResume) { header("Range", "bytes=$offset-"); header("If-Range", saved!!.validator) } }
                        .build()
                    val finished = client.newCall(request).execute().use { resp ->
                        // The file on the server changed, or the part already holds all of it: start from nothing.
                        if (resp.code == 416 && canResume) { part.delete(); meta.delete(); return@use false }
                        if (!resp.isSuccessful) throw DownloadHttpException(resp.code)
                        val body = resp.body
                        val resumed = canResume && resp.code == 206
                        val total = if (resumed) {
                            resp.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1L
                        } else {
                            body.contentLength()
                        }
                        val have = if (resumed) offset else 0L
                        // The APK is written once here and copied again into the install session, so
                        // the download needs room for what is still to come plus a second whole copy. Checking
                        // up front turns a silent short write — which reaches the installer as "App not
                        // installed" — into a real message.
                        if (total > 0 && dir.usableSpace < (total - have) + total) throw NotEnoughSpaceException(total * 2 - have)
                        val validator = resp.header("ETag") ?: resp.header("Last-Modified").orEmpty()
                        writeMeta(meta, DownloadMeta(info.apkUrl, validator, total))
                        var written = have
                        var shown = -1
                        body.byteStream().use { input ->
                            java.io.FileOutputStream(part, resumed).use { output ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    output.write(buf, 0, n)
                                    written += n
                                    val percent = if (total > 0) (written * 100 / total).toInt() else 0
                                    if (percent != shown) { shown = percent; _state.value = State.Downloading(percent, info) }
                                }
                            }
                        }
                        if (written == 0L) throw EmptyDownloadException()
                        // A cut connection is not a damaged file: the part stays and the next try goes on from it.
                        if (total > 0 && written != total) throw IOException("short read: $written of $total bytes")
                        true
                    }
                    if (finished) break
                    if (restarted) throw DownloadHttpException(416)
                    restarted = true
                }
                try {
                    verifyApk(part, info.sha256)
                } catch (e: Throwable) {
                    // Only a file that arrived whole and is wrong is thrown away.
                    part.delete(); meta.delete(); acceptedFor(info.version).delete()
                    throw e
                }
                out.delete()
                if (!part.renameTo(out)) throw DamagedDownloadException("could not keep the download")
                meta.delete()
                _state.value = State.Ready(info)
                if (installWhenDone) installReady()
            }.onFailure { error ->
                Log.w(TAG, "update download failed: ${error.message}", error)
                _state.value = State.Failed(failureFor(error, checking = false), retryInfo = offered)
            }
        }
    }

    /** A version read off GitHub's pages gets its file and sum here: without a published sum it is not downloaded. */
    private fun withFile(info: UpdateInfo): UpdateInfo {
        if (!info.fromPage) return info
        val file = ReleasePages(client, CoreBuildInfo.releaseRepo).file(info.version, ReleaseAbi.current())
            ?: throw IOException("no published sum for ${info.version}")
        return info.copy(apkUrl = file.apkUrl, sha256 = file.sha256, fromPage = false)
    }

    /** The version whose installer already came up by itself in this run of the app. */
    private val _offeredByItself = MutableStateFlow<String?>(null)
    val offeredByItself: StateFlow<String?> = _offeredByItself.asStateFlow()

    /** Automatic updates: [installReady] without a press. Turned down, it is not opened again and again. */
    fun installByItself(info: UpdateInfo) {
        _offeredByItself.value = info.version
        installReady()
    }

    /** Opens the system installer for the downloaded update. The app is replaced in place: data and settings stay. */
    fun installReady() {
        // One press is enough: further presses while the file is handed over are ignored, where each one
        // used to start another install of its own and the system prompt came only after the third.
        val info = (_state.value as? State.Ready)?.info ?: return
        // Android 8+: without "Install unknown apps" for this app the system installer only says it is blocked. The
        // viewer is taken to that switch, but once in an attempt: after it the install goes on whatever the system
        // says of the switch, for there are TVs that go on saying no, and each press led to the settings again.
        val attempt = attempts.of(info.version)
        val way = attempt.next(canInstallPackages())
        attempts.keep(attempt.after(way, System.currentTimeMillis()), info)
        Log.i(TAG, "install ${info.version}: $way, allowed=${canInstallPackages()}")
        if (way == InstallWay.SETTINGS) {
            // A TV without that page: straight on to the installer, which asks in its own way.
            if (!openInstallPermissionSettings()) installReady()
            return
        }
        _state.value = State.Installing(info, 0)
        scope.launch {
            runCatching {
                val apk = apkFor(info.version)
                if (!apk.isFile) throw DamagedDownloadException("the downloaded update is gone")
                // Checked in full when it was downloaded; reading the whole file again cost a weak TV seconds.
                // The system installer first: once the update is in it offers Open, which brings the new version
                // up (Android does not let the app reopen itself from the background). The session install is
                // kept for a TV whose installer cannot be opened that way or did not get through.
                if (way == InstallWay.INSTALLER && openSystemInstaller(apk)) {
                    _state.value = State.Ready(info)
                } else {
                    install(apk) { percent -> _state.value = State.Installing(info, percent) }
                }
            }.onFailure { error ->
                Log.w(TAG, "update install failed: ${error.message}", error)
                val failure = if (error is InstallException) Failure.Install else failureFor(error, checking = false)
                _state.value = State.Failed(failure, retryInfo = info)
            }
        }
    }

    /**
     * A maintainer build only: the address of a test release, from a file put on the TV over adb
     * (Android/data/<package>/files/update-test-url.txt), so the whole update can be tried from a computer.
     * Published builds have no dev tools and always ask GitHub.
     */
    private fun testReleaseUrl(): String? {
        if (!CoreBuildInfo.devTools) return null
        val file = File(context.getExternalFilesDir(null), TEST_URL_FILE)
        return runCatching { file.readText().trim() }.getOrNull()?.takeIf { it.startsWith("http") }
    }

    private fun updatesDir(): File = File(context.filesDir, "updates").apply { mkdirs() }

    private fun stemFor(version: String): String {
        val safe = version.filter { it.isLetterOrDigit() || it == '.' || it == '-' }
        return "update-$safe"
    }

    private fun apkFor(version: String): File = File(updatesDir(), stemFor(version) + ".apk")

    /** The half-downloaded file; it survives a lost connection, a restart of the app and a switched-off TV. */
    private fun partFor(version: String): File = File(updatesDir(), stemFor(version) + ".apk.part")

    /** What the part belongs to: the address, the server's validator for the file, its full size. */
    private fun metaFor(version: String): File = File(updatesDir(), stemFor(version) + ".meta")

    /** Present once the viewer pressed Update for this version: the next start carries on by itself. */
    private fun acceptedFor(version: String): File = File(updatesDir(), stemFor(version) + ".accepted")

    private class DownloadMeta(val url: String, val validator: String, val total: Long)

    private fun readMeta(file: File): DownloadMeta? = runCatching {
        val o = JSONObject(file.readText())
        DownloadMeta(o.getString("url"), o.getString("validator"), o.getLong("total"))
    }.getOrNull()

    private fun writeMeta(file: File, meta: DownloadMeta) {
        runCatching {
            file.writeText(JSONObject().put("url", meta.url).put("validator", meta.validator).put("total", meta.total).toString())
        }
    }

    /** How much of [version]'s file is already on disk, so a carried-on download does not start at 0 %. */
    private fun savedPercent(version: String): Int {
        val part = partFor(version)
        val total = readMeta(metaFor(version))?.total ?: return 0
        return if (part.isFile && total > 0) (part.length() * 100 / total).toInt().coerceIn(0, 99) else 0
    }

    /**
     * Old downloads go: an update already installed, or one a newer release replaced. Everything that
     * belongs to [keepStem] stays — the finished file, the half-done part and its notes — so a check at
     * start never throws away a download that is still being carried on.
     */
    private fun dropOtherDownloads(keepStem: String?) {
        updatesDir().listFiles()?.forEach { file ->
            if (keepStem == null || !(file.name == "$keepStem.apk" || file.name.startsWith("$keepStem."))) file.delete()
        }
    }

    /**
     * Refuses anything the system cannot read back as this app's package. A truncated or corrupted
     * APK is otherwise only rejected by the installer itself, which reports nothing to us and shows
     * the user a bare "App not installed" — the failure this whole guard exists to explain.
     */
    private fun verifyApk(apk: File, sha256: String?) {
        if (!isPublishedFile(apk, sha256)) throw DamagedDownloadException("not the published file (${apk.length()} bytes)")
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
            ?: throw DamagedDownloadException("unparseable APK (${apk.length()} bytes)")
        if (info.packageName != context.packageName) {
            throw DamagedDownloadException("wrong package ${info.packageName}")
        }
        // The two refusals Android calls a conflict, caught here with a clear message instead.
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        if (androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info) <= androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(installed)) {
            throw ConflictException("not newer than the installed build")
        }
        if (!sameSigner(apk)) throw ConflictException("signed with another key")
    }

    @Suppress("DEPRECATION")
    private fun legacyCerts(info: android.content.pm.PackageInfo?): Set<String> =
        info?.signatures?.map { it.toCharsString() }?.toSet().orEmpty()

    /** Whether [apk] is signed by the same key as the installed app (an update from another build would be refused). */
    @Suppress("DEPRECATION")
    private fun sameSigner(apk: File): Boolean {
        val pm = context.packageManager
        val flags = if (android.os.Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else android.content.pm.PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
        val mine = pm.getPackageInfo(context.packageName, flags)
        fun certs(i: android.content.pm.PackageInfo): Set<String> =
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                i.signingInfo?.let { si -> (if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory) }
                    ?.map { it.toCharsString() }?.toSet().orEmpty()
            } else {
                i.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
            }
        // Android 9 reads no signing certificates from a package file (signingInfo comes back null for
        // getPackageArchiveInfo there, fixed in 10): a good update was refused as "another key" on every
        // Android 9 TV (issue #10). The older field is still filled there; and when neither says anything the
        // file is not refused here — the system installer compares the keys itself and says so if they differ.
        val theirs = certs(archive).ifEmpty { legacyCerts(pm.getPackageArchiveInfo(apk.absolutePath, android.content.pm.PackageManager.GET_SIGNATURES)) }
        val ours = certs(mine).ifEmpty { legacyCerts(pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES)) }
        if (theirs.isEmpty() || ours.isEmpty()) {
            Log.w(TAG, "signing certificates unreadable here (sdk ${android.os.Build.VERSION.SDK_INT}); the installer will check")
            return true
        }
        // A key rotation keeps the old certificate in the history: any shared certificate is the same signer.
        return theirs.any { it in ours }
    }

    /**
     * Installs through [PackageInstaller] rather than an `ACTION_VIEW` intent on a FileProvider URI.
     * Two reasons: the session reads the APK from our own storage (no cross-app URI grant to go wrong
     * on older TV installers), and its status broadcast carries the real reason a package was refused
     * — insufficient storage, a signature conflict, a bad file — instead of the system's silent
     * "App not installed".
     */
    /** Hands [apk] to the system installer screen; false when this TV has none that takes it. */
    private fun openSystemInstaller(apk: File): Boolean {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + PROVIDER_SUFFIX, apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return false
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private fun install(apk: File, onProgress: (Int) -> Unit = {}) {
        registerInstallReceiver()
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        // Android 12+: once this app installed itself, the next update goes in without the system prompt.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = try {
            installer.createSession(params)
        } catch (e: IOException) {
            throw InstallException(e)
        }
        try {
            write(installer, sessionId, apk, onProgress)
        } catch (e: IOException) {
            // A half-written session keeps its copy of the file on a TV that has no room as it is.
            runCatching { installer.abandonSession(sessionId) }
            throw InstallException(e)
        }
        // The file stays until the new version has started (the next check removes it), so a declined
        // system prompt can be answered again with Install, without a second download.
    }

    private fun write(installer: PackageInstaller, sessionId: Int, apk: File, onProgress: (Int) -> Unit) {
        installer.openSession(sessionId).use { session ->
            session.openWrite(SESSION_ENTRY, 0, apk.length()).use { output ->
                val total = apk.length().coerceAtLeast(1L)
                var copied = 0L
                var shown = -1
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                apk.inputStream().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        copied += n
                        val percent = (copied * PERCENT / total).toInt()
                        if (percent != shown) { shown = percent; onProgress(percent) }
                    }
                }
                session.fsync(output)
            }
            val intent = Intent(INSTALL_STATUS_ACTION).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            // The app opens again by itself once the new version is in (RelaunchAfterUpdateReceiver).
            relaunchMark(context).writeText("1")
            session.commit(PendingIntent.getBroadcast(context, 0, intent, flags).intentSender)
        }
    }

    /** Registered once, for the app's lifetime: the confirmation round trip outlives any one call. */
    private fun registerInstallReceiver() {
        if (installReceiverRegistered) return
        installReceiverRegistered = true
        ContextCompat.registerReceiver(
            context,
            installStatusReceiver,
            IntentFilter(INSTALL_STATUS_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private var installReceiverRegistered = false

    private val installStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            when (status) {
                // The user still has to approve the install — this is the system prompt, not a failure.
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { confirm?.let { context.startActivity(it) } }
                        .onFailure { _state.value = State.Failed(Failure.Install, installing()) }
                }
                PackageInstaller.STATUS_SUCCESS -> Log.i(TAG, "update installed")
                // Declining the system prompt is a choice, not an error — leave the dialog as it was.
                // While the switch is off by the system's word, though, it is the system that turned it down.
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    Log.i(TAG, "install aborted, allowed=${canInstallPackages()}: $message")
                    relaunchMark(context).delete()
                    installing()?.let { info ->
                        _state.value =
                            if (canInstallPackages()) State.Ready(info) else State.Failed(Failure.NotAllowed, info)
                    }
                }
                else -> {
                    Log.w(TAG, "install refused status=$status message=$message")
                    val reason = Failure.InstallRejected(message?.takeIf { it.isNotBlank() })
                    _state.value = State.Failed(reason, installing())
                }
            }
        }
    }

    private fun installing(): UpdateInfo? = (_state.value as? State.Installing)?.info

    /** How far the install of a version has come, over restarts of the app too. */
    private val attempts = InstallAttempts(File(context.filesDir, ATTEMPT_FILE))

    /** Whether this app may hand a package to the system installer (always true before Android 8). */
    fun canInstallPackages(): Boolean =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Settings → "Install unknown apps", opened on this app's own switch. False where the TV has no such screen. */
    private fun openInstallPermissionSettings(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return false
        val own = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Some TV builds only have the list of all apps, not one app's page.
        val list = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return listOf(own, list).any { intent -> runCatching { context.startActivity(intent) }.isSuccess }
    }

    /**
     * The app is on screen again, or started anew: turning the switch on closes it on Android 11 and newer. An update
     * that sent the viewer to the settings is installed now, whatever the system says of the switch.
     */
    fun onAppResumed() {
        scope.launch {
            val info = attempts.waiting(System.currentTimeMillis()) ?: return@launch
            val now = _state.value
            val same = (now as? State.Ready)?.info?.version == info.version
            val fresh = now is State.Idle || now is State.Checking || now is State.Available
            val apk = apkFor(info.version)
            val whole = isNewer(info.version, currentVersion) && apk.isFile
            if (!whole || !same && !fresh) return@launch
            _state.value = State.Ready(info)
            installReady()
        }
    }

    /** Retries the failed phase without losing a successfully resolved release asset. */
    fun retry() {
        val failed = _state.value as? State.Failed ?: return
        val info = failed.retryInfo
        if (info != null && failed.failure.isOfInstaller() && apkFor(info.version).isFile) {
            // The file is here and whole: a new attempt, not a new download.
            attempts.forget()
            _state.value = State.Ready(info)
            installReady()
        } else if (info != null && failed.failure !is Failure.CheckHttp && failed.failure !is Failure.NoCompatibleApk &&
            failed.failure !is Failure.InvalidReleaseResponse && failed.failure !is Failure.CheckNetwork &&
            failed.failure !is Failure.Conflict
        ) {
            _state.value = State.Available(info)
            downloadAndInstall()
        } else {
            check()
        }
    }

    private fun Failure.isOfInstaller(): Boolean =
        this is Failure.Install || this is Failure.InstallRejected || this is Failure.NotAllowed

    /** Back to quiet; a download in progress or a file waiting to be installed is kept. */
    fun reset() {
        if (_state.value !is State.Downloading && _state.value !is State.Ready) _state.value = State.Idle
    }

    /** Numeric segment-wise compare: "1.10.0" > "1.9.3"; non-numeric junk compares as 0. */
    private fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private class InstallException(cause: Throwable) : IOException(cause)

    companion object {
        private const val ANSWER_FILE = "update-answer.json"
        private const val ATTEMPT_FILE = "install-attempt.json"
        private const val RELAUNCH_FILE = "relaunch-after-update"

        private fun relaunchMark(context: Context) = File(context.filesDir, RELAUNCH_FILE)

        /** True once, right after an update this app started went in. */
        fun consumeRelaunchMark(context: Context): Boolean = relaunchMark(context).delete()

        private const val COPY_BUFFER_BYTES = 256 * 1024
        private const val PROVIDER_SUFFIX = ".fileprovider"
        private const val APK_MIME = "application/vnd.android.package-archive"
        private const val PERCENT = 100L
        private const val TEST_URL_FILE = "update-test-url.txt"
        private const val TAG = "UpdateManager"
        private const val SESSION_ENTRY = "owntv-update"
        private const val INSTALL_STATUS_ACTION = "tv.own.owntv.UPDATE_INSTALL_STATUS"
    }
}
