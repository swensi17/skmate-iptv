package tv.own.owntv.ui.theme

import android.content.Context
import android.content.SharedPreferences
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
     * The screen was seen dropping frames as things moved, on several days: nothing moves, but for a careful trial
     * every few days, or until the viewer turns [auto] off and on again. Changes only as the app comes on screen. Only
     * while [auto] is on. See [MotionWatch].
     */
    var throttled by mutableStateOf(false)
        private set

    /** Settings › Animations › Adapt to the device: short on a weak television, off where frames are dropped. */
    var auto by mutableStateOf(true)
        private set

    private val motion: Motion get() = motionOf(animationsOn, auto, throttled, DevicePerf.lite)

    /** Everything moves: the viewer's switch is on, the look is the full one and the box keeps up. */
    val active: Boolean get() = motion == Motion.FULL

    /** One switch for everything that moves: the side menu, a channel opening, the panels over the picture. */
    val smooth: Boolean get() = active

    val smoothPlayer: Boolean get() = smooth
    var speed by mutableStateOf(Speed.NORMAL)
        private set

    /** The phone's parts that stand still; none by default. */
    private var still by mutableStateOf(emptySet<Part>())

    private var prefs: SharedPreferences? = null

    /** The viewer's choices stored here and their usual values; what the box was seen to do is not among them. */
    val usual: Map<String, Any>
        get() = mapOf(KEY_SPEED to Speed.NORMAL.ordinal, KEY_AUTO to true) +
            Part.entries.map { KEY_PART + it.name to true }

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        still = Part.entries.filterTo(mutableSetOf()) { !p.getBoolean(KEY_PART + it.name, true) }
        speed = Speed.entries.getOrElse(p.getInt(KEY_SPEED, Speed.NORMAL.ordinal)) { Speed.NORMAL }
        auto = p.getBoolean(KEY_AUTO, true)
        updatedAt = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }
            .getOrDefault(0L)
        watch = MotionWatch(stored(p), load, updatedAt)
        throttled = watch.memory.isOff
        display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    }

    fun toggleAuto() {
        auto = !auto
        // Asked for again by the viewer: what the box was seen to do before is forgotten.
        if (auto) {
            watch = MotionWatch(MotionMemory(), load, updatedAt)
            throttled = false
            store(watch.memory)
        }
        prefs?.edit()?.putBoolean(KEY_AUTO, auto)?.apply()
    }

    private fun stored(from: SharedPreferences) = MotionMemory(
        slow = from.getInt(KEY_SLOW, 0),
        judgedAt = from.getLong(KEY_JUDGED_AT, 0L),
        offSince = from.getLong(KEY_OFF_SINCE, 0L),
        tries = from.getInt(KEY_TRIES, 0),
    )

    private fun store(memory: MotionMemory) {
        prefs?.edit()
            ?.putInt(KEY_SLOW, memory.slow)
            ?.putLong(KEY_JUDGED_AT, memory.judgedAt)
            ?.putLong(KEY_OFF_SINCE, memory.offSince)
            ?.putInt(KEY_TRIES, memory.tries)
            ?.apply()
    }

    /** What keeps the box busy besides the screen: told by those who do it. */
    internal val load = MotionLoad()
    private var updatedAt = 0L
    private var watch = MotionWatch(load = load)
    private var display: Display? = null
    private var limitMs = JankJudge.JANKY_MS
    private var untilRate = 0
    private var lastFrameNs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!monitoring) return
            if (lastFrameNs != 0L) onFrame((frameTimeNanos - lastFrameNs) / NANOS_IN_MS)
            lastFrameNs = frameTimeNanos
            // Nothing moves: the main thread is not woken for a screen that stands still.
            monitoring = uptimeMs() < movingUntil && watch.isFair(clock())
            if (monitoring) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun onFrame(gapMs: Long) {
        // The rate changes with the mode of the screen; asked seldom, for the system answers it under a lock.
        if (untilRate-- <= 0) {
            untilRate = JankJudge.WINDOW / 2
            limitMs = JankJudge.limitFor(display?.refreshRate ?: 0f)
        }
        if (watch.onFrameGap(gapMs, limitMs, clock())) store(watch.memory)
    }

    @Volatile private var monitoring = false
    private var watchFrom = 0L
    private var movingUntil = 0L
    private var isOnScreen = false

    /** The screens with a video over the whole of them: one may come before the other is gone. */
    private var videos = 0

    /** The app is on screen (call from onStart); the first seconds, which compile and load, do not count. */
    fun startMonitoring() {
        isOnScreen = true
        val before = watch.memory
        watch.open(clock())
        if (watch.memory != before) store(watch.memory)
        throttled = watch.memory.isOff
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

    /** A key or a touch. [isHeld]: the key repeats, and nothing moves meanwhile. */
    fun onInput(isHeld: Boolean = false) {
        isKeyHeld = isHeld
    }

    private fun resume() {
        watch.rest()
        untilRate = 0
        watchFrom = uptimeMs() + STARTUP_GRACE_MS
    }

    /**
     * Something is about to move for [forMs]: only the frames of a motion are judged. A list that scrolls slowly by
     * itself says nothing of the motions, and the watch costs nothing while the screen stands still.
     */
    private fun moving(forMs: Int): Int {
        val now = uptimeMs()
        val isWatched = forMs > 0 && auto && isOnScreen && videos == 0 && now >= watchFrom && watch.isFair(clock())
        if (!isWatched) return forMs
        movingUntil = maxOf(movingUntil, now + forMs)
        if (!monitoring) {
            monitoring = true
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
        return forMs
    }

    private fun clock() = MotionWatch.Clock(up = uptimeMs(), wall = System.currentTimeMillis())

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

    /**
     * [baseMs] at the chosen speed, or 0 (an instant snap) in the light look, under a held key and with
     * Animations off. Never for `infiniteRepeatable`.
     */
    fun dur(baseMs: Int): Int = if (active && !isKeyHeld) moving(ms(baseMs)) else 0

    /** A sliding panel's time: the same rule as [dur], so the menu, panels and notices always agree. */
    fun slideMs(baseMs: Int): Int = dur(baseMs)

    /**
     * Time of a motion that only shifts or fades a small layer: in full with the full look, short with the light
     * one, none while a key is held. What fills the screen or changes its size asks [dur]: it is still in the light.
     */
    fun layerMs(baseMs: Int): Int = moving(layerMsOf(motion, ms(baseMs), isKeyHeld))

    internal enum class Motion { FULL, SHORT, NONE }

    /** Off only by the viewer, or by the frames the box was seen to drop; the light look keeps the short ones. */
    internal fun motionOf(isOn: Boolean, isAuto: Boolean, isThrottled: Boolean, isWeak: Boolean): Motion = when {
        !isOn -> Motion.NONE
        !isAuto -> Motion.FULL
        isThrottled -> Motion.NONE
        isWeak -> Motion.SHORT
        else -> Motion.FULL
    }

    internal fun layerMsOf(motion: Motion, fullMs: Int, isHeld: Boolean): Int = when {
        motion == Motion.NONE || isHeld -> 0
        motion == Motion.FULL -> fullMs
        else -> minOf(fullMs, SHORT_MS)
    }

    private var isKeyHeld = false
    private const val SHORT_MS = 140
    const val FILE = "motion"
    private const val KEY_SPEED = "speed"
    private const val KEY_AUTO = "auto"
    private const val KEY_PART = "phone_"
    private const val KEY_SLOW = "slow_openings"
    private const val KEY_JUDGED_AT = "judged_at"
    private const val KEY_OFF_SINCE = "off_since"
    private const val KEY_TRIES = "tries"
    private const val NANOS_IN_MS = 1_000_000L
    private const val STARTUP_GRACE_MS = 10_000L
}
