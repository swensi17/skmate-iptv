package tv.own.owntv.ui.components

import android.app.Application
import android.graphics.Bitmap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A logo in the memory of the GPU is never measured: reading its pixels closed the app. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LogoPixelsTest {
    @Test
    fun `only a picture in the memory of the app is read`() {
        assertFalse(canBeRead(Bitmap.Config.HARDWARE))
        assertTrue(canBeRead(Bitmap.Config.ARGB_8888))
        assertTrue(canBeRead(Bitmap.Config.RGB_565))
    }
}
