package tv.own.owntv.features.drm

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream

/** A page from the site and where it is kept. */
internal class DrmKept(val release: DrmRelease, val store: DrmStore)

/**
 * The page of the DRM design: the app's own files out of its assets, in a see-through WebView over the player. There
 * is no server and no network port, and no object of the app is put into the page: it gets one message port, handed
 * to our own page alone. No other page opens here, and nothing but pictures (the channels' logos) comes from outside.
 * A newer script kept on this TV ([kept]) takes the place of the one in the assets, in the same frame.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class DrmPage(
    context: Context,
    private val kept: DrmKept?,
    private val connected: (DrmPage) -> Unit,
    private val heard: (DrmAsk) -> Unit,
    private val broken: (String) -> Unit,
    /** The process that draws the page is gone. */
    private val lost: () -> Unit,
) : WebView(context) {
    private var port: WebMessagePort? = null
    private var gone = false
    private val main = Handler(Looper.getMainLooper())

    /** An address of its own for each script: the system must not hand out the one it remembers. */
    private val address = if (kept == null) PAGE else "$ORIGIN/lite/${kept.release.page}/index.html"

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            javaScriptCanOpenWindowsAutomatically = false
            textZoom = PLAIN_ZOOM
            // Half the logos of a playlist are plain http; the page's own policy lets pictures in and nothing else.
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        val assets = WebViewAssetLoader.AssetsPathHandler(context)
        val files = WebViewAssetLoader.Builder().addPathHandler("/assets/", assets)
        if (kept != null) files.addPathHandler("/lite/${kept.release.page}/") { serve(kept, assets, it) }
        webViewClient = Client(files.build())
        if (kept != null) webChromeClient = Errors()
        loadUrl(address)
    }

    fun say(text: String) {
        if (!gone) port?.postMessage(WebMessage(text))
    }

    /** Lets go of the page; nothing it says is heard any more. */
    fun close() {
        if (gone) return
        gone = true
        port?.close()
        port = null
        stopLoading()
        destroy()
    }

    /** Only the script is the kept one. It is read and checked here, off the main thread. */
    private fun serve(from: DrmKept, assets: WebViewAssetLoader.PathHandler, path: String): WebResourceResponse? {
        if (path == "index.html") return assets.handle("drm/$path")
        val bytes = if (path == "drm.js") from.store.script(from.release) else null
        if (bytes == null && path == "drm.js") main.post { fail("kept page is damaged") }
        return bytes?.let { WebResourceResponse("application/javascript", "utf-8", ByteArrayInputStream(it)) }
    }

    private fun fail(why: String) {
        if (!gone) broken(why)
    }

    private fun connect() {
        if (gone || port != null) return
        val (ours, theirs) = createWebMessageChannel()
        port = ours
        ours.setWebMessageCallback(
            object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                    if (!gone) message.data?.let(DrmAsk::of)?.let(heard)
                }
            },
            main,
        )
        postWebMessage(WebMessage(HANDSHAKE, arrayOf(theirs)), ORIGIN.toUri())
        connected(this)
    }

    /** A kept script that fell before it could say so itself is not waited for. */
    private inner class Errors : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            if (message.message().startsWith("Uncaught")) main.post { fail(message.message()) }
            return false
        }
    }

    private inner class Client(private val files: WebViewAssetLoader) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url
            return when {
                url.host == HOST -> files.shouldInterceptRequest(url) ?: refused()
                // The page's policy already keeps everything but pictures out; frames and posts are refused here too.
                request.isForMainFrame || request.method != "GET" -> refused()
                else -> null
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        @Deprecated("Asked by Android 6 and older")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = true

        override fun onPageFinished(view: WebView, url: String) {
            if (url == address) connect() else fail("page")
        }

        @RequiresApi(Build.VERSION_CODES.O)
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (!gone) lost()
            return true
        }
    }

    private companion object {
        const val HOST = WebViewAssetLoader.DEFAULT_DOMAIN
        const val ORIGIN = "https://$HOST"
        const val PAGE = "$ORIGIN/assets/drm/index.html"
        const val HANDSHAKE = "skmate-drm"
        const val FORBIDDEN = 403

        /** The system's text size does not reach the page: its rows are counted to fit. */
        const val PLAIN_ZOOM = 100

        fun refused() = WebResourceResponse("text/plain", "utf-8", FORBIDDEN, "Refused", emptyMap(), null)
    }
}
