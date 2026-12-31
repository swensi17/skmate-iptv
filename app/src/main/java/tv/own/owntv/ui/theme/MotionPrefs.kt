package tv.own.owntv.ui.theme

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Choreographer
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * How the TV moves: the side menu sliding out, the channel opening to full screen, and how fast. Smooth by
 * default; each can be made instant in Settings › Appearance. Kept here, on the device, because it is about this
 * television's taste and speed, not about the playlist.
 */
@Suppress("TooManyFunctions")
object MotionPrefs {
    enum class Speed(val factor: Float) { FAST(0.6f), NORMAL(1f), SLOW(1.5f) }

    /** What moves on a phone, each with a switch of its own. The names are stored: add, never rename. */
    enum class Part { PLAYER, PAGES, PRESS, FAVOURITE }

    /** The Settings › Animations switch: when Off nothing moves. Set from the app root, never stored here. */
    var animationsOn by mutableStateOf(true)

    /**
     * The device cannot keep up (a weak box, or the screen was seen dropping frames): animations stand still
     * until it can, whatever the switch says. Only while [auto] is on.
     */
    var throttled by mutableStateOf(false)
        private set

    /** Settings › Animations › Adapt to the device: on a weak television animations switch themselves off. */
    var auto by mutableStateOf(true)
        private set

    /** What actually moves: the user's switch, unless the device is struggling. */
    val active: Boolean get() = animationsOn && !(auto && throttled)

    /** One switch for everything that moves: the side menu, a channel opening, the panels over the picture. */
    val smooth: Boolean get() = active

    /** One rule for the menu and every panel: they slide where the device keeps up, appear at once where not. */
    val smoothMenu: Boolean get() = smooth
    val smoothPlayer: Boolean get() = smooth
    var speed by mutableStateOf(Speed.NORMAL)
        private set

    /** The phone's parts that stand still; none by default. */
    private var still by mutableStateOf(emptySet<Part>())

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        still = Part.entries.filterTo(mutableSetOf()) { !p.getBoolean(KEY_PART + it.name, true) }
        speed = Speed.entries.getOrElse(p.getInt(KEY_SPEED, Speed.NORMAL.ordinal)) { Speed.NORMAL }
        auto = p.getBoolean(KEY_AUTO, true)
        // A weak box starts without animations; so does one that struggled last time. Both are tried again later.
        val weakHardware = isWeakDevice(context)
        pinnedWeak = weakHardware
        val weak = weakHardware || p.getBoolean(KEY_LEARNED_SLOW, false)
        // On weak hardware animations never come back on their own: each probe made the lists stutter again.
        val governor = MotionGovernor(System::currentTimeMillis, startThrottled = weak, pinned = weakHardware)
        watch = MotionWatch(System::currentTimeMillis, governor)
        throttled = watch.throttled
        display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    }

    fun toggleAuto() {
        auto = !auto
        prefs?.edit()?.putBoolean(KEY_AUTO, auto)?.apply()
    }

    private var watch = MotionWatch(System::currentTimeMillis, MotionGovernor(System::currentTimeMillis))
    private var display: Display? = null
    private var limitMs = JankJudge.JANKY_MS
    private var untilRate = 0
    private var lastFrameNs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!monitoring) return
            if (lastFrameNs != 0L && auto) onFrame((frameTimeNanos - lastFrameNs) / NANOS_IN_MS)
            lastFrameNs = frameTimeNanos
            if (watch.isDone) monitoring = false else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun onFrame(gapMs: Long) {
        // The rate changes with the mode of the screen; asked seldom, for the system answers it under a lock.
        if (untilRate-- <= 0) {
            untilRate = JankJudge.WINDOW / 2
            limitMs = JankJudge.limitFor(display?.refreshRate ?: 0f)
        }
        // Remembered, so the next launch does not begin with the stutter this one ended with.
        watch.onFrameGap(gapMs, limitMs)?.let { slow -> prefs?.edit()?.putBoolean(KEY_LEARNED_SLOW, slow)?.apply() }
        if (throttled != watch.throttled) throttled = watch.throttled
    }

    @Volatile private var monitoring = false
    private var pinnedWeak = false
    private var isOnScreen = false

    /** The screens with a video over the whole of them: one may come before the other is gone. */
    private var videos = 0

    /** Watch the frames while the app is on screen (call from onStart); the first seconds, which compile and load, do not count. */
    fun startMonitoring() {
        isOnScreen = true
        resume()
    }

    fun stopMonitoring() {
        isOnScreen = false
        pause()
    }

    /** A video takes the whole screen, or leaves it. */
    internal fun videoOnWhole(isOn: Boolean) {
        videos += if (isOn) 1 else -1
        if (isOn) pause() else resume()
    }

    /** A key or a touch: see [MotionWatch]. */
    fun onInput() = watch.onInput()

    private fun resume() {
        // Nothing to judge on weak hardware (animations are off for good) or with Auto off: the watch woke the
        // main thread on every display refresh for the whole session, which a weak TV paid for all the time.
        val isNeeded = auto && !pinnedWeak && !watch.isDone
        val isSeen = isOnScreen && videos == 0
        if (monitoring || !isNeeded || !isSeen) return
        monitoring = true
        lastFrameNs = 0L
        untilRate = 0
        watch.rest()
        Choreographer.getInstance().postFrameCallbackDelayed(frameCallback, STARTUP_GRACE_MS)
    }

    private fun pause() {
        monitoring = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    /** Little memory or few cores: animations cost more than they give here. */
    private fun isWeakDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return false
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return am.isLowRamDevice || mem.totalMem < WEAK_RAM_BYTES || Runtime.getRuntime().availableProcessors() <= 2
    }

    fun nextSpeed() = pickSpeed(Speed.entries[(speed.ordinal + 1) % Speed.entries.size])

    fun pickSpeed(value: Speed) {
        speed = value
        prefs?.edit()?.putInt(KEY_SPEED, value.ordinal)?.apply()
    }

    fun isOn(part: Part): Boolean = part !in still

    fun turn(part: Part, on: Boolean) {
        still = if (on) still - part else still + part
        prefs?.edit()?.putBoolean(KEY_PART + part.name, on)?.apply()
    }

    /** Time of a phone's motion: it only moves or fades layers, see [layerMs]. 0 where the viewer wants none. */
    fun partMs(part: Part, baseMs: Int): Int = if (isOn(part)) layerMs(baseMs) else 0

    fun moves(part: Part): Boolean = partMs(part, baseMs = 1000) > 0

    /** [baseMs] at the chosen speed. */
    fun ms(baseMs: Int): Int = (baseMs * speed.factor).toInt()

    /** [baseMs] at the chosen speed, or 0 (an instant snap) when Animations is Off. Never for `infiniteRepeatable`. */
    fun dur(baseMs: Int): Int = if (active) ms(baseMs) else 0

    /** A sliding panel's time: the same rule as [dur], so the menu, panels and notices always agree. */
    fun slideMs(baseMs: Int): Int = dur(baseMs)

    /**
     * Full motion is held back because the box is weak, not because the viewer switched animations off: a panel
     * then still arrives with a short move that only redraws a layer, instead of cutting in. An instant cut of a
     * whole sheet read as a jerk; a tenth of a second of a moving layer costs a weak box nothing.
     */
    val gentle: Boolean get() = animationsOn && !active

    /** Time of a motion that only moves or fades a layer: full where the box keeps up, short where it is weak. */
    fun layerMs(baseMs: Int): Int = when {
        active -> ms(baseMs)
        gentle -> minOf(baseMs, GENTLE_MS)
        else -> 0
    }

    private const val GENTLE_MS = 140
    private const val FILE = "motion"
    private const val KEY_SPEED = "speed"
    private const val KEY_AUTO = "auto"
    private const val KEY_PART = "phone_"
    private const val KEY_LEARNED_SLOW = "learned_slow"
    private const val NANOS_IN_MS = 1_000_000L
    private const val STARTUP_GRACE_MS = 6_000L

    // The same line as DevicePerf.lite: a TV under 3 GB gets the light interface everywhere.
    private const val WEAK_RAM_BYTES = 3L * 1024 * 1024 * 1024
}
