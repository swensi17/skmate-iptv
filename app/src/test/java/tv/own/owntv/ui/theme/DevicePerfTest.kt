package tv.own.owntv.ui.theme

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which device is weak, and what the viewer's own choice changes: the look, never the hardware. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DevicePerfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun back() = DevicePerf.pick(DevicePerf.Look.AUTO)

    @Test
    fun `one sign of a weak device is enough`() {
        assertFalse(isWeak())
        assertTrue(isWeak(isLowRam = true))
        assertTrue(isWeak(gigabytes = 2))
        assertTrue(isWeak(cores = 2))
        assertTrue("4 GB on small cores", isWeak(hasSmallCores = true))
    }

    @Test
    fun `the choice changes the look and leaves the hardware`() {
        DevicePerf.init(context)
        val weak = DevicePerf.weak
        assertEquals(weak, DevicePerf.lite)
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        assertTrue(DevicePerf.lite)
        DevicePerf.pick(DevicePerf.Look.FULL)
        assertFalse(DevicePerf.lite)
        assertEquals(weak, DevicePerf.weak)
    }

    @Test
    fun `the choice is there after a restart`() {
        DevicePerf.init(context)
        DevicePerf.step(1)
        DevicePerf.init(context)
        assertEquals(DevicePerf.Look.LIGHT, DevicePerf.look)
    }

    @Test
    fun `the choices go round both ways`() {
        DevicePerf.init(context)
        DevicePerf.step(-1)
        assertEquals(DevicePerf.Look.FULL, DevicePerf.look)
        DevicePerf.step(1)
        assertEquals(DevicePerf.Look.AUTO, DevicePerf.look)
    }

    private fun isWeak(isLowRam: Boolean = false, gigabytes: Long = 4, cores: Int = 4, hasSmallCores: Boolean = false) =
        DevicePerf.isWeak(isLowRam, gigabytes * 1024 * 1024 * 1024, cores, hasSmallCores)
}
