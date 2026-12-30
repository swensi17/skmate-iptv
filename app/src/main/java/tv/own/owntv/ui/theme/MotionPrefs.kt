package tv.own.owntv.ui.theme

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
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
     * The screen was seen dropping frames: nothing moves until it keeps up, whatever the switch says. Only while
     * [auto] is on.
     */
    var throttled by mutableStateOf(false)
        private set

    /** Settings › Animations › Adapt to the device: short on a weak television, off where frames are dropped. */
    var auto by mutableStateOf(true)
        private set

    /** Little memory or small cores: see [DevicePerf.weak]. */
    internal var isWeakBox by mutableStateOf(false)

    private val motion: Motion get() = motionOf(animationsOn, auto, throttled, isWeakBox)

    /** Everything moves: the viewer's switch is on, the box is a good one and keeps up. */
    val active: Boolean get() = motion == Motion.FULL

    /** One switch for everything that moves: the side menu, a channel opening, the panels over the picture. */
    val smooth: Boolean get() = active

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
        isWeakBox = DevicePerf.weak
        // One that struggled last time starts without animations. They are tried again later.
        val governor = MotionGovernor(System::currentTimeMillis, startThrottled = p.getBoolean(KEY_LEARNED_SLOW, false))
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
            val isOver = watch.isDone || isWeakBox && watch.isQuiet
            if (isOver) monitoring = false else Choreographer.getInstance().postFrameCallback(this)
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
    private var watchFrom = 0L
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

    /** A key or a touch: see [MotionWatch]. [isHeld]: the key repeats, and a weak box moves nothing meanwhile. */
    fun onInput(isHeld: Boolean = false) {
        isKeyHeld = isHeld
        watch.onInput()
        if (!monitoring && isWatched()) watchFrames()
    }

    /** Nothing to judge with Auto off: the watch woke the main thread on every refresh for the whole session. */
    private fun isWatched() = auto && !watch.isDone && isOnScreen && videos == 0

    private fun resume() {
        if (monitoring || !isWatched()) return
        untilRate = 0
        watch.rest()
        watchFrom = SystemClock.uptimeMillis() + STARTUP_GRACE_MS
        watchFrames()
    }

    /** On a weak box only while something may move: a key wakes the watch, and it goes to sleep soon after. */
    private fun watchFrames() {
        monitoring = true
        lastFrameNs = 0L
        val wait = (watchFrom - SystemClock.uptimeMillis()).coerceAtLeast(0L)
        Choreographer.getInstance().postFrameCallbackDelayed(frameCallback, wait)
    }

    private fun pause() {
        monitoring = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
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
     * Time of a motion that only shifts or fades a small layer: full where the box keeps up, short on a weak one,
     * none while a key is held there. What fills the screen or changes its size asks [dur], and does not move there.
     */
    fun layerMs(baseMs: Int): Int = layerMsOf(motion, ms(baseMs), isKeyHeld)

    internal enum class Motion { FULL, SHORT, NONE }

    /** Off only by the viewer, or by the frames the box was seen to drop; a weak box keeps the short ones. */
    internal fun motionOf(isOn: Boolean, isAuto: Boolean, isThrottled: Boolean, isWeak: Boolean): Motion = when {
        !isOn -> Motion.NONE
        !isAuto -> Motion.FULL
        isThrottled -> Motion.NONE
        isWeak -> Motion.SHORT
        else -> Motion.FULL
    }

    internal fun layerMsOf(motion: Motion, fullMs: Int, isHeld: Boolean): Int = when {
        motion == Motion.FULL -> fullMs
        motion == Motion.NONE || isHeld -> 0
        else -> minOf(fullMs, SHORT_MS)
    }

    private var isKeyHeld = false
    private const val SHORT_MS = 140
    private const val FILE = "motion"
    private const val KEY_SPEED = "speed"
    private const val KEY_AUTO = "auto"
    private const val KEY_PART = "phone_"
    private const val KEY_LEARNED_SLOW = "learned_slow"
    private const val NANOS_IN_MS = 1_000_000L
    private const val STARTUP_GRACE_MS = 6_000L
}
