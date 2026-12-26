package tv.own.owntv.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class MoveGapTest {
    @Test
    fun aReplacedFileIsAwayForAMoment() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        fun away(atomic: Boolean): Int {
            val file = File(dir, "gap").apply { writeText("a") }
            val next = File(dir, "gap.tmp")
            val done = AtomicBoolean()
            var away = 0
            val watch = Thread { while (!done.get()) if (!file.exists()) away++ }.apply { start() }
            val how = if (atomic) StandardCopyOption.ATOMIC_MOVE else StandardCopyOption.REPLACE_EXISTING
            repeat(5000) { next.writeText("b"); Files.move(next.toPath(), file.toPath(), how) }
            done.set(true)
            watch.join()
            return away
        }
        val library = away(atomic = false)
        val atomic = away(atomic = true)
        android.util.Log.i("MoveGap", "away replace=$library atomic=$atomic")
        assertTrue("replace=$library atomic=$atomic", library > 0 && atomic == 0)
    }
}
