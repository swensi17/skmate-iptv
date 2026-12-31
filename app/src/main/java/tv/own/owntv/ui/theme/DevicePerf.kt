package tv.own.owntv.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.core.player.PlayerBudget

/**
 * How much picture the device can afford, and how much of it the viewer wants.
 *
 * [weak] is the hardware: a gigabyte or two of memory, two cores or small ones only. It is worked out once, at start,
 * and decides what costs memory. [lite] is the look of the screens: by the hardware, or as chosen in
 * Settings › Appearance ([look]). Everything drawn asks [lite], so a change is seen at once.
 */
object DevicePerf {
    /** The names are stored: add, never rename. */
    enum class Look { AUTO, LIGHT, FULL }

    /** Below this much memory the device is treated as weak. */
    private const val WEAK_MEMORY_BYTES = 3L * 1024 * 1024 * 1024
    private const val WEAK_CORES = 2
    private const val FILE = "look"
    private const val KEY_LOOK = "interface_look"

    @Volatile
    var weak: Boolean = false
        private set

    var look by mutableStateOf(Look.AUTO)
        private set

    val lite: Boolean
        get() = when (look) {
            Look.AUTO -> weak
            Look.LIGHT -> true
            Look.FULL -> false
        }

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        val stored = p.getString(KEY_LOOK, null)
        look = Look.entries.firstOrNull { it.name == stored } ?: Look.AUTO
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        weak = isWeak(
            isLowRam = am.isLowRamDevice,
            memoryBytes = info.totalMem,
            cores = Runtime.getRuntime().availableProcessors(),
            hasSmallCores = PlayerBudget.of(context).weakCpu,
        )
    }

    fun pick(value: Look) {
        look = value
        prefs?.edit()?.putString(KEY_LOOK, value.name)?.apply()
    }

    /** The look [by] places further, round and round. */
    fun step(by: Int) = pick(Look.entries[(look.ordinal + by).mod(Look.entries.size)])

    /** One of these is enough: little memory, few cores, or small cores only, as in most TV boxes. */
    internal fun isWeak(isLowRam: Boolean, memoryBytes: Long, cores: Int, hasSmallCores: Boolean): Boolean =
        isLowRam || memoryBytes < WEAK_MEMORY_BYTES || cores <= WEAK_CORES || hasSmallCores
}
