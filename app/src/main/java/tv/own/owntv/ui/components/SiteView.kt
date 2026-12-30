package tv.own.owntv.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

/**
 * The player of a site at [address] in a frame. What it tells goes to [onHeard]; a player nobody knows ([talk] is null)
 * is only shown. No link leads out of it.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
@Suppress("TooManyFunctions")
internal class SiteView(
    context: Context,
    private val address: String,
    private val onHeard: (SiteHeard) -> Unit,
    private val onShown: () -> Unit,
) : WebView(context), ReelPlayer {
    private val talk = SiteTalk.of(address)
    private var state: SiteHeard.State? = null
    private var isLoud = false
    private var isGone = false

    init {
        val whole = ViewGroup.LayoutParams.MATCH_PARENT
        layoutParams = ViewGroup.LayoutParams(whole, whole)
        keepScreenOn = true
        // The keys are the app's own; a finger and a mouse reach the page all the same.
        isFocusable = false
        isFocusableInTouchMode = false
        setBackgroundColor(Color.BLACK)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }
        webViewClient = Inside()
        addJavascriptInterface(Ear(), EAR)
        loadDataWithBaseURL(HOME, page(), "text/html", "utf-8", null)
    }

    override fun load(key: String) = Unit
    override fun play() = say(talk?.play)
    override fun pause() = if (talk == null) onPause() else say(talk.pause)
    override fun seek(to: Float) = say(talk?.seek(to))
    override fun sound(share: Float) = say(talk?.volume(share))

    /** OK on a player that takes no words is a touch in its middle, where every site has its play button. */
    fun tap() {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val touch = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, width / 2f, height / 2f, 0)
            dispatchTouchEvent(touch)
            touch.recycle()
        }
    }

    fun shut() {
        isGone = true
        removeJavascriptInterface(EAR)
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }

    private fun say(word: String?) {
        if (word != null && !isGone) evaluateJavascript("say($word)", null)
    }

    private fun shown() {
        if (isGone) return
        talk?.hello?.forEach(::say)
        onShown()
    }

    private fun heard(text: String) {
        val talk = talk ?: return
        val said = if (isGone) null else runCatching { JSONObject(text) }.getOrNull()
        if (said == null) return
        if (said.optString("type") == "player:ready" || said.optString("event") == "ready") {
            talk.hello.forEach(::say)
            say(talk.play)
        }
        val heard = talk.hear(said)
        if (heard.isMuted == true && !isLoud) {
            isLoud = true
            say(talk.loud)
        }
        val now = heard.state
        if (now != null && now != state) {
            state = now
            if (now == SiteHeard.State.PLAY || now == SiteHeard.State.PAUSE) talk.begun.forEach(::say)
        }
        onHeard(heard)
    }

    private fun page() = """
        <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{border:0;width:100%;height:100%;display:block}</style>
        <script>
        function say(o){document.getElementById('p').contentWindow.postMessage(JSON.stringify(o),'*')}
        addEventListener('message',function(e){
          if(e.source===document.getElementById('p').contentWindow)
            $EAR.heard(typeof e.data==='string'?e.data:JSON.stringify(e.data))})
        </script>
        <iframe id="p" src="${plain(SiteTalk.opened(address))}" allow="autoplay; encrypted-media"
          referrerpolicy="strict-origin-when-cross-origin" onload="$EAR.shown()"></iframe>
    """.trimIndent()

    /** The page calls these on a thread of its own. */
    private inner class Ear {
        @JavascriptInterface
        fun heard(text: String?) {
            if (text != null) post { this@SiteView.heard(text) }
        }

        @JavascriptInterface
        fun shown() {
            post { this@SiteView.shown() }
        }
    }

    /** Only the frame goes from page to page, and only on the web: a link for the whole window leads nowhere. */
    private inner class Inside : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame || request.url.scheme !in Web

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            isGone = true
            onHeard(SiteHeard(state = SiteHeard.State.ERROR))
            return true
        }
    }

    private companion object {
        const val EAR = "SkMate"
        const val HOME = "https://nutrokstore.xyz/skmate/tv/"
        val Web = setOf("http", "https", "about", "blob", "data")

        fun plain(text: String) = text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    }
}
