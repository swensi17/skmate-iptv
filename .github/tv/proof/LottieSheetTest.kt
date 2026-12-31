package tv.own.owntv.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LottieSheetTest {
    @Test
    fun sheet() {
        val files = listOf(R.raw.avatar_1, R.raw.avatar_2, R.raw.avatar_3, R.raw.avatar_4, R.raw.avatar_5, R.raw.avatar_6, R.raw.avatar_7, R.raw.welcome_tv)
        val all = Bitmap.createBitmap(11 * 200, files.size * 150, Bitmap.Config.ARGB_8888)
        val on = Canvas(all).apply { drawColor(Color.LTGRAY) }
        files.forEachIndexed { row, f ->
            val c = LottieCompositionFactory.fromRawResSync(RuntimeEnvironment.getApplication(), f).value!!
            for (step in 0..10) {
                val d = LottieDrawable().apply { composition = c; progress = step / 10f }
                val s = minOf(200f / c.bounds.width(), 150f / c.bounds.height())
                on.save(); on.translate(step * 200f, row * 150f); on.scale(s, s)
                d.setBounds(0, 0, c.bounds.width(), c.bounds.height()); d.draw(on); on.restore()
            }
        }
        File("build/sheet.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
