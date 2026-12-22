package tv.own.owntv.features.sdui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.mcp.McpBridge
import tv.own.owntv.ui.components.PopupWindows

/**
 * The device side of the assistant's remote: key presses through the Activity (exactly what a remote sends), a small
 * picture of the window, and a reading of what the screen shows from its accessibility tree.
 */
class McpDevice(private val activity: Activity) : McpBridge.Device {
    override suspend fun key(name: String, count: Int): String? {
        val code = KEY_CODES[name] ?: return "unknown key"
        repeat(count) {
            withContext(Dispatchers.Main) {
                val now = SystemClock.uptimeMillis()
                PopupWindows.dispatchKey(activity, KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
                val up = KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0)
                PopupWindows.dispatchKey(activity, up)
            }
            delay(PRESS_GAP_MS)
        }
        return null
    }

    override fun volume(action: String): String? {
        val audio = activity.getSystemService(AudioManager::class.java) ?: return "no audio"
        val direction = when (action) {
            "volume_up" -> AudioManager.ADJUST_RAISE
            "volume_down" -> AudioManager.ADJUST_LOWER
            else -> AudioManager.ADJUST_TOGGLE_MUTE
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        return null
    }

    @OptIn(InternalComposeUiApi::class)
    override suspend fun screen(): JSONObject = withContext(Dispatchers.Main) {
        val out = JSONObject()
        val root = findRoot((PopupWindows.top ?: activity.window).decorView)?.semanticsOwner?.unmergedRootSemanticsNode
        if (root == null) return@withContext out.put("note", "the screen cannot be read now")
        val texts = JSONArray()
        val elements = JSONArray()
        val focused = JSONArray()
        walk(root, texts, elements, focused)
        out.put("focused", focused).put("texts", texts)
        if (elements.length() > 0) out.put("elements", elements)
        out
    }

    private fun walk(n: SemanticsNode, texts: JSONArray, elements: JSONArray, focused: JSONArray) {
        val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.trim().orEmpty()
        val tag = n.config.getOrNull(SemanticsProperties.TestTag)
        val isFocused = n.config.getOrNull(SemanticsProperties.Focused) == true
        val b = n.boundsInRoot
        val visible = b.width > 0f && b.height > 0f
        if (text.length > 1 && visible && texts.length() < MAX_TEXTS) texts.put(text)
        if (tag != null && visible && elements.length() < MAX_ELEMENTS) {
            elements.put(
                JSONObject().put("id", tag).put("x", b.left.toInt()).put("y", b.top.toInt()).put("w", b.width.toInt())
                    .put("h", b.height.toInt()).put("focused", isFocused),
            )
        }
        if (isFocused && focused.length() < MAX_FOCUSED) {
            focused.put(
                JSONObject().put("text", subtreeText(n)).put("id", tag ?: JSONObject.NULL)
                    .put("x", b.left.toInt()).put("y", b.top.toInt()).put("w", b.width.toInt()).put("h", b.height.toInt()),
            )
        }
        n.children.forEach { walk(it, texts, elements, focused) }
    }

    private fun subtreeText(n: SemanticsNode): String {
        val parts = ArrayList<String>()
        fun go(x: SemanticsNode) {
            x.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.trim()?.takeIf { it.isNotEmpty() }?.let(parts::add)
            x.children.forEach(::go)
        }
        go(n)
        return parts.joinToString(" | ").take(MAX_FOCUS_TEXT)
    }

    @OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
    private fun findRoot(v: View): ViewRootForTest? {
        if (v is ViewRootForTest) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findRoot(v.getChildAt(i))?.let { return it }
        return null
    }

    override suspend fun screenshot(): JSONObject? {
        val view = activity.window.decorView
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0 || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return null
        val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val copied = suspendCancellableCoroutine { cont ->
            runCatching {
                PixelCopy.request(activity.window, Rect(0, 0, w, h), full, { code -> cont.resume(code == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
            }.onFailure { cont.resume(false) }
        }
        if (!copied) {
            full.recycle()
            return null
        }
        return withContext(Dispatchers.Default) {
            val width = SHOT_WIDTH
            val height = (h * (width.toFloat() / w)).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(full, width, height, true)
            full.recycle()
            var quality = START_QUALITY
            var bytes: ByteArray
            do {
                val buf = ByteArrayOutputStream()
                small.compress(Bitmap.CompressFormat.JPEG, quality, buf)
                bytes = buf.toByteArray()
                quality -= QUALITY_STEP
            } while (bytes.size > MAX_SHOT_BYTES && quality >= MIN_QUALITY)
            small.recycle()
            JSONObject().put("mime", "image/jpeg").put("width", width).put("height", height)
                .put("data", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
        }
    }

    private companion object {
        const val PRESS_GAP_MS = 120L
        const val MAX_TEXTS = 80
        const val MAX_ELEMENTS = 60
        const val MAX_FOCUSED = 3
        const val MAX_FOCUS_TEXT = 200
        const val SHOT_WIDTH = 640
        const val START_QUALITY = 60
        const val QUALITY_STEP = 8
        const val MIN_QUALITY = 20
        const val MAX_SHOT_BYTES = 30_000

        val KEY_CODES = mapOf(
            "up" to KeyEvent.KEYCODE_DPAD_UP, "down" to KeyEvent.KEYCODE_DPAD_DOWN, "left" to KeyEvent.KEYCODE_DPAD_LEFT,
            "right" to KeyEvent.KEYCODE_DPAD_RIGHT, "ok" to KeyEvent.KEYCODE_DPAD_CENTER, "back" to KeyEvent.KEYCODE_BACK,
            "menu" to KeyEvent.KEYCODE_MENU, "play_pause" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "play" to KeyEvent.KEYCODE_MEDIA_PLAY,
            "pause" to KeyEvent.KEYCODE_MEDIA_PAUSE, "stop" to KeyEvent.KEYCODE_MEDIA_STOP,
            "fast_forward" to KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, "rewind" to KeyEvent.KEYCODE_MEDIA_REWIND,
            "next" to KeyEvent.KEYCODE_MEDIA_NEXT, "previous" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            "channel_up" to KeyEvent.KEYCODE_CHANNEL_UP, "channel_down" to KeyEvent.KEYCODE_CHANNEL_DOWN,
            "info" to KeyEvent.KEYCODE_INFO, "red" to KeyEvent.KEYCODE_PROG_RED, "green" to KeyEvent.KEYCODE_PROG_GREEN,
            "yellow" to KeyEvent.KEYCODE_PROG_YELLOW, "blue" to KeyEvent.KEYCODE_PROG_BLUE,
        )
    }
}
