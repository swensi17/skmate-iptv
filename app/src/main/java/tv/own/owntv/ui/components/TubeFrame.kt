package tv.own.owntv.ui.components

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.children
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * YouTube draws a pause sign in the middle of the picture and keeps it for some four seconds after every start; no
 * option of its player takes it away. A style inside its frame does. To be asked for before the player is made ready:
 * the script runs in pages opened after that. An old browser engine cannot, and the sign stays.
 */
internal fun YouTubePlayerView.hideMiddle() {
    val page = pageIn(this) ?: return
    runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(page, HIDE_MIDDLE, YouTubeFrames)
        }
    }
}

private fun pageIn(view: View): WebView? = when (view) {
    is WebView -> view
    is ViewGroup -> view.children.firstNotNullOfOrNull(::pageIn)
    else -> null
}

internal val YouTubeFrames = setOf("https://*.youtube.com", "https://*.youtube-nocookie.com")

/** Not every engine takes a sheet of styles, and the page may have no element yet to put a tag into. */
private const val HIDE_MIDDLE = """
(function () {
  if (window === window.top) return;
  var css = '.ytwPlayerMiddleControlsHost, .player-controls-middle { visibility: hidden !important; }';
  try {
    var sheet = new CSSStyleSheet();
    sheet.replaceSync(css);
    document.adoptedStyleSheets = Array.from(document.adoptedStyleSheets).concat(sheet);
    return;
  } catch (e) {}
  function put() {
    var tag = document.createElement('style');
    tag.textContent = css;
    (document.head || document.documentElement).appendChild(tag);
  }
  if (document.documentElement) put(); else document.addEventListener('DOMContentLoaded', put);
})();
"""
