package tv.own.owntv.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.ui.theme.asAndroidTypeface

private const val SURFACE_LAYOUT_NUDGES = 30
private const val SURFACE_LAYOUT_NUDGE_MS = 100L

/** A picture that has not moved for this long has come to rest. */
private const val SURFACE_REST_MS = 120L

private class MpvSurfaceView(context: Context, private val player: OwnTVPlayer) :
    SurfaceView(context), SurfaceHolder.Callback {

    private var pendingFps = 0f

    init {
        holder.addCallback(this)
    }

    /** Ask the display to switch to a refresh rate matching the video (TVs that support it drop the
     *  3:2-pulldown judder of 24fps content on a fixed 60Hz panel). Re-applied on each fps change and
     *  on surface (re)create. No-op below Android 11, or where the panel can't switch (harmless). */
    fun applyVideoFrameRate(fps: Float) {
        pendingFps = fps
        val surface = holder.surface ?: return
        SurfaceFrameRate.apply(surface, fps, seamlessOnly = false) // a TV may do a real mode switch
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        liveSurfaces.getOrPut(player) { mutableListOf() } += holder.surface
        player.attachSurface(holder.surface)
        if (pendingFps > 0f) applyVideoFrameRate(pendingFps) // re-assert after a surface recreate
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        player.setSurfaceSize(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        val rest = liveSurfaces[player]?.apply { remove(holder.surface) }.orEmpty()
        // The preview stays composed under the full-screen player, so two views can hold the same
        // player. Only the one the picture is going to may let go of it: the preview closing a beat
        // after the full-screen view took over left the archive with sound and a black screen.
        if (player.attachedSurfaceIs(holder.surface)) {
            player.detachSurface()
            rest.lastOrNull { it.isValid }?.let(player::attachSurface)
        }
        if (rest.isEmpty()) liveSurfaces.remove(player)
    }
}

/**
 * The system moves a surface only with a frame of the window it belongs to. Compose may put the view in its new place
 * while the last such frame is being drawn: back from picture in picture the view stood in the strip, the picture
 * stayed at the size or the place it had in the small window. So a view that moved asks for one frame more, and for
 * another once it has come to rest: the first may be drawn before the surface has its new size.
 */
@Composable
private fun Modifier.surfaceFollows(): Modifier {
    val view = LocalView.current
    val last = remember { arrayOf(Rect.Zero) }
    val rest = remember(view) { Runnable { view.rootView.invalidate() } }
    DisposableEffect(view) { onDispose { view.removeCallbacks(rest) } }
    return onGloballyPositioned {
        val now = Rect(it.positionInWindow(), it.size.toSize())
        if (now != last[0]) {
            last[0] = now
            view.rootView.postInvalidateOnAnimation()
            view.removeCallbacks(rest)
            view.postDelayed(rest, SURFACE_REST_MS)
        }
    }
}

/** The [MpvVideoSurface]s composed for each player, oldest first; only the last one has a video view. */
private val mpvSurfaceOwners = androidx.compose.runtime.mutableStateMapOf<OwnTVPlayer, List<Any>>()

/** The surfaces alive for each player, oldest first: the picture falls back to the one still shown. */
private val liveSurfaces = mutableMapOf<OwnTVPlayer, MutableList<android.view.Surface>>()

/**
 * Hosts the mpv video output (a [SurfaceView]) in Compose.
 *
 * The decoder always fills the surface edge-to-edge (mpv is told, via [OwnTVPlayer.setZoomMode], to
 * never letterbox/crop/override internally), so zoom/aspect is done entirely by **sizing the view
 * itself** — see [Modifier.videoZoom] for the shared sizing math (also used by the ExoPlayer live path,
 * so Live TV and VOD zoom behave identically).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MpvVideoSurface(
    player: OwnTVPlayer,
    modifier: Modifier = Modifier,
    autoFrameRate: Boolean = true,
    // Auto frame rate's two film extras (Settings › Picture › Frame rate). Ignored on live.
    afrMatchResolution: Boolean = false,
    afrHoldSecs: Int = 0,
) {
    val aspect by player.videoAspect.collectAsStateWithLifecycle()
    val videoSize by player.videoSize.collectAsStateWithLifecycle()
    val zoom by player.zoomMode.collectAsStateWithLifecycle()
    val fps by player.videoFps.collectAsStateWithLifecycle()

    // Auto frame rate, mechanism 2: window-level display-mode switch. Complements the per-surface
    // setFrameRate() hint below, which is a no-op before Android 11 (e.g. Fire OS 7 boxes). Read per
    // composition, and a new item always recomposes (its size arrives), so live vs film is current.
    val engine = androidx.compose.runtime.remember(player) { MpvPlaybackEngine(player) }
    val film = engine.takeIf { !player.isLiveContent }
    AutoFrameRateEffect(fps, autoFrameRate, film = film, videoSize = videoSize, matchResolution = afrMatchResolution, holdSecs = afrHoldSecs)

    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val viewModifier = Modifier.videoZoom(zoom, aspect, videoSize, maxWidth, maxHeight)
        // key(surfaceResetToken): when the player bumps the token, this whole AndroidView is disposed and
        // recreated — destroying the old Surface and making a FRESH one. The Realtek decoder needs a clean
        // Surface for a back-to-back 4K-class session (reusing the dirty one throws 0x80001000).
        val surfaceResetToken by player.surfaceResetToken.collectAsStateWithLifecycle()
        // The new SurfaceView gets its surface only once the window lays it out, and nothing else may ask
        // for a frame: zapped by deep link or autoplay with no key pressed, the screen sat idle and the
        // waiting load never started until the next remote press. Ask for layout until the surface comes.
        val hostView = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(surfaceResetToken) {
            if (surfaceResetToken == 0) return@LaunchedEffect
            repeat(SURFACE_LAYOUT_NUDGES) {
                hostView.requestLayout()
                hostView.invalidate()
                kotlinx.coroutines.delay(SURFACE_LAYOUT_NUDGE_MS)
                if (player.hasAttachedSurface) return@LaunchedEffect
            }
        }
        // One video view per player, the newest: the channel list's preview stays composed under the full-screen
        // player, and a TV box has one hardware video plane — the second SurfaceView got the sound and no picture
        // (an archive opened from the list played black on full screen). The covered view is dropped and built
        // again when it is on top, as the live engine's surfaces already are.
        val owner = androidx.compose.runtime.remember { Any() }
        androidx.compose.runtime.DisposableEffect(player) {
            mpvSurfaceOwners[player] = mpvSurfaceOwners[player].orEmpty() + owner
            onDispose {
                val rest = mpvSurfaceOwners[player].orEmpty() - owner
                if (rest.isEmpty()) mpvSurfaceOwners.remove(player) else mpvSurfaceOwners[player] = rest
            }
        }
        if (mpvSurfaceOwners[player]?.lastOrNull() === owner) androidx.compose.runtime.key(surfaceResetToken) {
            AndroidView(
                modifier = viewModifier.surfaceFollows(),
                factory = { ctx -> MpvSurfaceView(ctx, player) },
                // The surface-level hint is part of AFR too. Previously this stayed active when the
                // setting was Off, so Android 11+ TVs could still perform the exact HDMI handshake the
                // user had disabled AFR to avoid.
                update = { it.applyVideoFrameRate(if (autoFrameRate) fps ?: 0f else 0f) },
            )
        }
        // Image-subtitle (PGS/VOBSUB/DVB) overlay for the ExoPlayer handoff. Mounted ONLY while ExoPlayer
        // owns playback — putting ANY view over the SurfaceView (even an empty one) knocks it off the
        // hardware-overlay / direct scan-out path, which stutters 4K to a ~2 fps slideshow under GPU
        // composition. During normal mpv playback this isn't composed, so the surface scans out directly.
        // And only while a subtitle track is actually on, as the live path already does with
        // `subOn`: a film on ExoPlayer with subtitles off would otherwise keep an empty view over it.
        val exoActive by player.exoActiveState.collectAsStateWithLifecycle()
        val exoSubOn by player.exoSubtitleOn.collectAsStateWithLifecycle()
        if (exoActive && exoSubOn) {
            val cues by player.exoCues.collectAsStateWithLifecycle()
            StyledSubtitleView(cues = cues, modifier = viewModifier)
        }
        // Freeze-frame: the last mpv frame, shown over the surface during the mpv→ExoPlayer swap so the
        // decoder switch doesn't flash black. Same geometry as the surface; cleared on Exo's first frame.
        val freeze by player.freezeFrame.collectAsStateWithLifecycle()
        freeze?.let { bmp ->
            androidx.compose.foundation.Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = viewModifier,
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
            )
        }
    }
}

/**
 * The [ExoPreviewSurface]s composed for each engine, oldest first; only the last one has a video view.
 * The full-screen player is drawn over the channels screen, whose preview stays composed beneath it (so
 * do the screens behind Settings and the menu). An engine has one output: with two views the newest took
 * it, and when that one closed the engine was left with none — a black preview, or the last frame of
 * another channel showing through. Now the covered view is removed and built again when it is on top.
 */
private val surfaceOwners = mutableStateMapOf<LivePreviewEngine, List<Any>>()

/**
 * Hosts the [LivePreviewEngine]'s ExoPlayer video (a [SurfaceView]) for the Live preview pane AND the
 * promoted full-screen live player. Zoom/aspect is done by sizing the view itself via [Modifier.videoZoom]
 * — the same math as the mpv path, so a Live channel zooms identically whether it plays on ExoPlayer
 * (the default live engine) or mpv (a "compatibility mode" pin). The surface is handed to the engine on
 * create and released on destroy. [keepAwake] holds the screen on (TV screensaver off) while actively
 * watching full-screen/PiP.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun ExoPreviewSurface(
    engine: LivePreviewEngine,
    modifier: Modifier = Modifier,
    /** A change here covers the picture until it is redrawn (the channel panel docking it, or letting it go). */
    revealKey: Any? = null,
    /** Cover the picture while the surface changes size (the full-screen player growing out of the preview). Off for
     *  the preview pane, whose size moves with the menus beside it and must not blink black every time. */
    coverOnResize: Boolean = false,
    keepAwake: Boolean = false,
    autoFrameRate: Boolean = false,
    /**
     * Draw through a [TextureView] instead of a [SurfaceView].
     *
     * A SurfaceView is a hole punched in the app's window that the display hardware fills directly.
     * It is the right thing for one full-screen picture — it is what keeps 4K and HDR on their
     * hardware path — but a television has only so many of those hardware video planes, and several
     * have exactly one. A second SurfaceView asking for a plane that does not exist gets no picture,
     * while its audio, which needs no plane at all, carries on. That is precisely the Multiview
     * symptom: one tile with sound and no image.
     *
     * A TextureView is an ordinary view composited by the GPU, so any number of them can draw at
     * once. It costs some GPU and gives up the hardware-overlay path, which is a fair trade for a
     * quarter-screen tile and a bad one for full screen — hence a parameter rather than a change.
     */
    useTextureView: Boolean = false,
    /** How much of the picture shows over what lies under it, 0 to 1: the preview fades in over the channel's logo. */
    fade: () -> Float = { 1f },
) {
    // Only the full-screen live player passes autoFrameRate = true — the in-pane preview must never
    // reconfigure the display while the user is just scrolling the channel list.
    val fps by engine.videoFps.collectAsStateWithLifecycle()
    // Media3 has its own Surface.setFrameRate path, independent of FrameRateController. Keep it off in
    // previews/mini-player and make the full-screen path obey the same AFR setting.
    LaunchedEffect(engine, autoFrameRate) { engine.setAutoFrameRateEnabled(autoFrameRate) }
    AutoFrameRateEffect(fps, autoFrameRate)
    val black = Modifier.drawBehind { drawRect(Color.Black, alpha = fade()) }
    BoxWithConstraints(modifier.then(black).clipToBounds(), contentAlignment = Alignment.Center) {
        val aspect by engine.videoAspect.collectAsStateWithLifecycle()
        val videoSize by engine.videoSize.collectAsStateWithLifecycle()
        val zoom by engine.zoomMode.collectAsStateWithLifecycle()
        val viewModifier = Modifier.videoZoom(zoom, aspect, videoSize, maxWidth, maxHeight)
        val owner = remember { Any() }
        DisposableEffect(engine) {
            surfaceOwners[engine] = surfaceOwners[engine].orEmpty() + owner
            onDispose {
                val rest = surfaceOwners[engine].orEmpty() - owner
                if (rest.isEmpty()) surfaceOwners.remove(engine) else surfaceOwners[engine] = rest
            }
        }
        val stage = if (useTextureView) null else liveVideoStages[engine]
        if (stage != null) {
            LiveVideoWindow(stage, viewModifier, keepAwake, fade)
        } else if (surfaceOwners[engine]?.lastOrNull() === owner) {
            val padding by engine.framePadding.collectAsStateWithLifecycle()
            Box(viewModifier.surfaceFollows().clipToBounds()) {
                OwnVideoView(engine, Modifier.fillMaxSize().paddedFrame(padding), keepAwake, useTextureView)
            }
        }
        // Subtitle overlay — mounted ONLY while subs are on, so 4K live keeps its direct hardware-overlay path.
        // Sized like the video, not like the screen: at any zoom other than Fit the two differ, and
        // mounting this full-screen put the same subtitle in a different place depending on which engine
        // happened to be running. The picture is the reference, so a line stays inside the frame the user
        // is actually looking at.
        val subOn by engine.subtitleOn.collectAsStateWithLifecycle()
        val cues by engine.cues.collectAsStateWithLifecycle()
        if (subOn) {
            StyledSubtitleView(cues = cues, modifier = viewModifier)
        }
        PictureCover(engine, if (coverOnResize) maxWidth to maxHeight else null, revealKey, stage != null, black)
    }
}

/**
 * Between channels the screen is plain black: the old picture, or a new one not yet sized to the window, never shows.
 * The picture comes in a beat after the new channel's first frame, already in place.
 *
 * Keyed on the window's [size] too: when the picture moves (the channel panel docking it, or letting it go) the frame
 * already on screen is drawn at the old size for a moment, so it is covered until redrawn. A picture already playing
 * when the window opens [onStage] (full screen from the preview, and back) is not covered at all: it goes on under the
 * new window, and while that window grows to its place.
 */
@Suppress("FunctionNaming")
@Composable
private fun PictureCover(engine: LivePreviewEngine, size: Pair<Dp, Dp>?, key: Any?, onStage: Boolean, black: Modifier) {
    val state by engine.state.collectAsStateWithLifecycle()
    val shown by engine.pictureShown.collectAsStateWithLifecycle()
    val going = remember { onStage && shown && state == LivePreviewEngine.State.PLAYING }
    val look = PictureLook(state, shown, size, key)
    val seen = remember { mutableStateOf<PictureLook?>(null) }
    val revealed by produceState(going, look) {
        val was = seen.value
        seen.value = look
        if (value && (was == null || was.goesOnAs(look))) return@produceState
        // Covered again at once on every change (produceState keeps its last value across keys otherwise).
        value = false
        // Shown once libVLC has displayed the new channel's first picture (a beat to be drawn at the window's size).
        // The video output opening and the buffer filling both come earlier: until that first picture the surface
        // still holds the last channel's final frame, which then flashed on the new channel. A stream whose count
        // never arrives is shown after a longer wait.
        val wait = if (shown) REVEAL_READY_MS else REVEAL_UNREADY_MS
        if (state == LivePreviewEngine.State.PLAYING) { kotlinx.coroutines.delay(wait); value = true }
    }
    if (!revealed) Box(Modifier.fillMaxSize().then(black))
}

/** What the picture is covered on a change of: the channel's state and the place ([size] null: it is on the move). */
internal data class PictureLook(
    val state: LivePreviewEngine.State,
    val shown: Boolean,
    val size: Pair<Dp, Dp>?,
    val key: Any?,
) {
    /** The same picture, its window only starting to move or come to rest: no reason to cover it. */
    fun goesOnAs(next: PictureLook): Boolean =
        (size == null || next.size == null) && copy(size = null) == next.copy(size = null)
}

/** A view of the engine's own, for one with no [LiveVideoStage]: a Multiview tile, or a picture outside the shell. */
@Suppress("FunctionNaming")
@Composable
private fun OwnVideoView(engine: LivePreviewEngine, viewModifier: Modifier, keepAwake: Boolean, useTextureView: Boolean) {
    if (useTextureView) {
        AndroidView(
            modifier = viewModifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    // The Surface is ours to make and ours to release: a TextureView hands out
                    // a SurfaceTexture, not a Surface, and leaking one keeps a decoder alive.
                    var surface: Surface? = null
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                            val made = Surface(texture)
                            surface = made
                            engine.setSurface(made)
                            engine.setSurfaceSize(made, width, height)
                        }

                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                            surface?.let { engine.setSurfaceSize(it, width, height) }
                        }

                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            // Freed only once libVLC has let go of it; the texture goes with it, not before.
                            val s = surface ?: return true
                            surface = null
                            engine.detachSurface(s) { s.release(); texture.release() }
                            return false
                        }

                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    }
                }
            },
            update = { it.keepScreenOn = keepAwake },
        )
    } else {
        PaddedSurfaceView(engine, viewModifier, keepAwake)
    }
}

/** A channel whose buffer never reports full: its picture is shown this long after its video output opens. */
private const val REVEAL_UNREADY_MS = 2_500L

/** After the first picture is displayed: only long enough for it to be drawn at the window's size. */
private const val REVEAL_READY_MS = 80L

/**
 * Media3's [androidx.media3.ui.SubtitleView] with the user's subtitle appearance applied —
 * shared by Live TV (the default live engine) and the VOD image-subtitle handoff, so a subtitle
 * looks the same on both.
 *
 * Every option is independent, and each one that's left on "Default" (or the whole thing while the
 * master toggle is off) leaves this the plain, unstyled view it has always been. In particular
 * `applyEmbeddedStyles` is only switched off once a color or a background transparency is actually
 * chosen: that discards broadcaster CEA-608/teletext styling, which is the only way an override can
 * take effect — and exactly what is wanted, since the opaque black box comes from the broadcaster.
 * Whichever of the two is still on "Default" falls back to [androidx.media3.ui.CaptionStyleCompat]'s
 * own value rather than to the (now discarded) embedded one.
 *
 * **Position** re-anchors each cue. `bottomPaddingFraction` can't do it: it only moves cues without
 * an explicit `line`, which is precisely what embedded live captions *do* carry. Bitmap cues
 * (PGS/VOBSUB/DVB) are passed through untouched — they're pre-rendered images whose placement is
 * part of the picture.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun StyledSubtitleView(cues: List<androidx.media3.common.text.Cue>, modifier: Modifier = Modifier) {
    val settings = org.koin.compose.koinInject<SettingsRepository>()
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    // Media3 cues, so this is the ExoPlayer size — both the live ExoPlayer path and the VOD
    // image-subtitle handoff render through here.
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val font by settings.subtitleFont.collectAsStateWithLifecycle(initialValue = null)
    val colorHex by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val position by settings.subtitlePosition.collectAsStateWithLifecycle(initialValue = SubtitleStyle.Position.DEFAULT)
    val bgOpacity by settings.subtitleBgOpacity.collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)

    val customColor = styleOn && SubtitleStyle.hasColor(colorHex)
    val customBackground = styleOn && SubtitleStyle.hasOpacity(bgOpacity)
    val customFont = styleOn && font != null
    val customPosition = if (styleOn) position else SubtitleStyle.Position.DEFAULT
    val textScale = if (styleOn) scale else SubtitleStyle.SCALE_DEFAULT

    AndroidView(
        modifier = modifier,
        factory = { ctx -> androidx.media3.ui.SubtitleView(ctx) },
        update = { view ->
            val stock = androidx.media3.ui.CaptionStyleCompat.DEFAULT
            if (customColor || customBackground || customFont) {
                view.setApplyEmbeddedStyles(false)
                view.setStyle(
                    androidx.media3.ui.CaptionStyleCompat(
                        if (customColor) SubtitleStyle.colorArgb(colorHex) else stock.foregroundColor,
                        if (customBackground) SubtitleStyle.backgroundArgb(bgOpacity) else stock.backgroundColor,
                        android.graphics.Color.TRANSPARENT,
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        if (customFont) font?.asAndroidTypeface(view.context) else null,
                    ),
                )
            } else {
                view.setApplyEmbeddedStyles(true)
                view.setStyle(stock)
            }
            view.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * textScale)
            view.setCues(
                if (customPosition == SubtitleStyle.Position.DEFAULT) cues else cues.map { anchor(it, customPosition) },
            )
        },
    )
}

/** Re-anchor a text cue to one of the six fixed screen positions; bitmap cues pass through as-is. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun anchor(cue: androidx.media3.common.text.Cue, position: SubtitleStyle.Position): androidx.media3.common.text.Cue {
    if (cue.bitmap != null) return cue
    return cue.buildUpon()
        .setLine(SubtitleStyle.lineFraction(position), androidx.media3.common.text.Cue.LINE_TYPE_FRACTION)
        .setLineAnchor(
            if (position.isTop) androidx.media3.common.text.Cue.ANCHOR_TYPE_START
            else androidx.media3.common.text.Cue.ANCHOR_TYPE_END,
        )
        .setPosition(SubtitleStyle.positionFraction(position))
        .setPositionAnchor(
            when {
                position.isLeft -> androidx.media3.common.text.Cue.ANCHOR_TYPE_START
                position.isRight -> androidx.media3.common.text.Cue.ANCHOR_TYPE_END
                else -> androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE
            },
        )
        // Let the box wrap its text: a cue carrying an explicit width would otherwise still span the
        // screen, and left/right would look identical to center.
        .setSize(androidx.media3.common.text.Cue.DIMEN_UNSET)
        .setTextAlignment(
            when {
                position.isLeft -> android.text.Layout.Alignment.ALIGN_NORMAL
                position.isRight -> android.text.Layout.Alignment.ALIGN_OPPOSITE
                else -> android.text.Layout.Alignment.ALIGN_CENTER
            },
        )
        .build()
}

/** Larger than its place by the decoder's [padding], which hangs out at the end and the bottom. */
private fun Modifier.paddedFrame(padding: FramePadding): Modifier = layout { measurable, constraints ->
    val view = measurable.measure(
        Constraints.fixed(padding.widthOf(constraints.maxWidth), padding.heightOf(constraints.maxHeight)),
    )
    layout(constraints.maxWidth, constraints.maxHeight) { view.place(0, 0) }
}

/** The full-screen live picture: a plain SurfaceView. libVLC draws on it directly; see [paddedFrame] for its size. */
@Suppress("FunctionNaming")
@Composable
private fun PaddedSurfaceView(engine: LivePreviewEngine, modifier: Modifier, keepAwake: Boolean) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) =
                        engine.setSurface(holder.surface, overlay = true)
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                        engine.setSurfaceSize(holder.surface, width, height)
                    override fun surfaceDestroyed(holder: SurfaceHolder) = engine.detachSurface(holder.surface)
                })
            }
        },
        update = { it.keepScreenOn = keepAwake },
    )
}
