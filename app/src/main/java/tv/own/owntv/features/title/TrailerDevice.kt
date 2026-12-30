package tv.own.owntv.features.title

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.webkit.WebView

/** Whether this device can run a clip behind a page: a browser engine beside the app and a video decoder to itself. */
internal data class TrailerDevice(val lowRam: Boolean, val memory: Long, val sdk: Int, val webView: Boolean) {
    val able: Boolean get() = !lowRam && memory >= LEAST_MEMORY && sdk >= Build.VERSION_CODES.O && webView

    /**
     * [choice] is the viewer's own word in the settings. Without one a phone or a tablet shows trailers and a TV does
     * not: many boxes copy every frame of a browser's video by hand. [metered]: the network costs money.
     */
    fun runs(choice: Boolean?, touch: Boolean, metered: Boolean): Boolean = able && !metered && (choice ?: touch)

    companion object {
        /** 2.5 GB: what a device sold with 3 GB still reports. */
        private const val LEAST_MEMORY = 2_560L * 1024 * 1024

        @Volatile private var known: TrailerDevice? = null

        /** What [of] found; false until it was asked. */
        val isAble: Boolean get() = known?.able == true

        /** Asks the system once; not on the main thread. */
        fun of(context: Context): TrailerDevice = known ?: read(context).also { known = it }

        private fun read(context: Context): TrailerDevice {
            val manager = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }.totalMem
            val engine = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                runCatching { WebView.getCurrentWebViewPackage() }.getOrNull() != null
            return TrailerDevice(manager.isLowRamDevice, memory, Build.VERSION.SDK_INT, engine)
        }
    }
}
