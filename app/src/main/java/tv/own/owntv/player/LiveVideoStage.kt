package tv.own.owntv.player

import android.content.Context
import android.graphics.Rect
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * One video surface for the whole shell. It lies under every screen and stays where it is; the channel list's
 * preview, the guide's, the mini player and full screen are windows cut in what is drawn above it
 * ([LiveVideoWindow]), and the surface moves under the window on top.
 *
 * Each of them used to have a surface of its own. libVLC cannot carry a playing channel from one surface to
 * another: it drops the decoder and makes a new one, which waits for the next key picture. So every step between the
 * preview and full screen had sound and a black screen for a second or more, and on a TV slow to close its decoder
 * the picture did not come back at all.
 */
internal class LiveVideoStageState {
    /** The windows on screen, oldest first; the newest has the picture. */
    val windows = mutableStateListOf<LiveVideoWindowState>()
    val top: LiveVideoWindowState? get() = windows.lastOrNull()

    /** Where the stage itself is: the windows are placed relative to it. */
    var here: LayoutCoordinates? = null

    /** The surface's own ear for a window laid out anew: it may be too late in the frame for it to see by itself. */
    var onMoved: () -> Unit = {}

    /** Puts the top window's place into [into]; false when there is none, or it is not laid out yet. */
    fun placeOfTop(into: Rect): Boolean {
        val window = top?.at?.takeIf { it.isAttached }
        val stage = here?.takeIf { it.isAttached }
        if (window == null || stage == null) return false
        val r = stage.localBoundingBoxOf(window, clipBounds = false)
        into.set(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
        return !into.isEmpty
    }
}

internal class LiveVideoWindowState {
    var at: LayoutCoordinates? = null
    var keepAwake by mutableStateOf(false)
}

/** The stage of each engine that has one; an engine without it (a Multiview tile) draws on a view of its own. */
internal val liveVideoStages = mutableStateMapOf<LivePreviewEngine, LiveVideoStageState>()

/** The surface itself: the first thing in the shell, so all the rest is drawn over it. */
@Suppress("FunctionNaming")
@Composable
fun LiveVideoStage(engine: LivePreviewEngine) {
    val stage = remember(engine) { LiveVideoStageState() }
    DisposableEffect(engine) {
        liveVideoStages[engine] = stage
        onDispose { liveVideoStages.remove(engine) }
    }
    val state by engine.state.collectAsStateWithLifecycle()
    // One window closes and the next one opens a frame or two later: the surface waits for it. Not for a channel
    // that was stopped: another player may need the TV's only video plane right now.
    val wanted = stage.windows.isNotEmpty()
    var kept by remember(engine) { mutableStateOf(false) }
    LaunchedEffect(wanted) {
        if (!wanted) delay(BETWEEN_WINDOWS_MS)
        kept = wanted
    }
    if (!wanted && !(kept && state != LivePreviewEngine.State.IDLE)) return
    val awake = stage.top?.keepAwake == true
    val padding by engine.framePadding.collectAsStateWithLifecycle()
    AndroidView(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { stage.here = it; stage.onMoved() },
        factory = { StageSurface(it, engine, stage) },
        update = { it.keepScreenOn = awake; it.padding = padding },
    )
}

/**
 * A window on the stage: whatever lies under it is cut away, so the picture shows through, and what is drawn after it
 * (badges, menus, sheets) stays over the picture. [fade]: how much of the picture shows, 0 to 1.
 */
@Suppress("FunctionNaming")
@Composable
internal fun LiveVideoWindow(stage: LiveVideoStageState, modifier: Modifier, keepAwake: Boolean, fade: () -> Float) {
    val window = remember { LiveVideoWindowState() }
    SideEffect { window.keepAwake = keepAwake }
    DisposableEffect(stage) {
        stage.windows += window
        onDispose { stage.windows -= window }
    }
    Box(
        modifier
            .onGloballyPositioned { window.at = it; stage.onMoved() }
            .drawBehind {
                if (stage.top === window) drawRect(Color.Black, alpha = fade(), blendMode = BlendMode.DstOut)
            },
    )
}

/**
 * Lays the surface under the top window. The window is looked up before every frame drawn, as SurfaceView does for
 * itself: a menu pushing the screen aside or a sheet shrinking the picture moves it with no new layout. Compose may lay
 * the window out while that very frame is being drawn, after the look: with nothing else to draw the picture stayed in
 * its old place and size, so a window that moved asks for one frame more. Asked of the whole window: Compose drops what
 * a view inside it asks for, and without a frame drawn the system keeps the surface scaled as it was.
 */
private class StageSurface(
    context: Context,
    private val engine: LivePreviewEngine,
    private val stage: LiveVideoStageState,
) : ViewGroup(context), ViewTreeObserver.OnPreDrawListener, SurfaceHolder.Callback {
    private val video = SurfaceView(context)
    private val place = Rect()
    private val now = Rect()

    /** The rows a decoder adds under the picture hang out of the window, under what is drawn above the stage. */
    var padding = FramePadding.NONE
        set(value) {
            if (field == value) return
            field = value
            if (!place.isEmpty) putVideo()
        }

    init {
        isFocusable = false
        video.holder.addCallback(this)
        addView(video)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(this)
        stage.onMoved = ::askFrame
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(this)
        stage.onMoved = {}
        super.onDetachedFromWindow()
    }

    private fun askFrame() {
        if (stage.placeOfTop(now) && now != place) rootView.postInvalidateOnAnimation()
    }

    override fun onPreDraw(): Boolean {
        if (stage.placeOfTop(now) && now != place) {
            place.set(now)
            putVideo()
            rootView.invalidate()
        }
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!place.isEmpty) putVideo()
    }

    private fun putVideo() {
        val width = padding.widthOf(place.width())
        val height = padding.heightOf(place.height())
        video.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
        video.layout(place.left, place.top, place.left + width, place.top + height)
    }

    override fun surfaceCreated(holder: SurfaceHolder) = engine.setSurface(holder.surface, overlay = true)

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
        engine.setSurfaceSize(holder.surface, width, height)

    override fun surfaceDestroyed(holder: SurfaceHolder) = engine.detachSurface(holder.surface)
}

/** How long the surface waits for the next window after the last one closed. */
private const val BETWEEN_WINDOWS_MS = 1_000L
