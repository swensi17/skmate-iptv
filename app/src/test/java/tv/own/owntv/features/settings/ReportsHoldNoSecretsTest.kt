package tv.own.owntv.features.settings

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.util.CrashRecorder
import tv.own.owntv.player.LiveDiagnosticsLog
import tv.own.owntv.player.PlaybackErrorLog

/** The four ways a text leaves the app: the crash, the live journal, the exported file and the report that is sent. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ReportsHoldNoSecretsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private val stored = File(context.filesDir, "diagnostics/last_crash.txt")

    /** Every place a secret came in, with [LOGIN] and [PASSWORD] in it. */
    private val leaks = listOf(
        "Expected URL http://a.example:8080/live/$LOGIN/$PASSWORD/12.ts",
        "http://a.example/xmltv.php?username=$LOGIN&password=$PASSWORD",
        "http://$LOGIN:$PASSWORD@a.example/list.m3u",
        "http://$LOGIN:x/$PASSWORD@a.example/list.m3u",
        "\"http://a.example/live/$LOGIN/x'$PASSWORD/1.ts\" is wrong",
        "http://a.example/live/$LOGIN/x)$PASSWORD/1.ts",
        "http://a.example/live/$LOGIN/x%27$PASSWORD/1.ts",
        "GET /live/$LOGIN/$PASSWORD/12.ts failed",
        "GET /movie/$LOGIN/$PASSWORD/12.mkv failed",
        "open series/$LOGIN/$PASSWORD/12.mkv",
        "GET /$LOGIN/$PASSWORD/12.ts failed",
        "proxy $LOGIN:$PASSWORD@proxy.example:3128 refused",
        "Authorization: Basic $LOGIN$PASSWORD==",
        "Proxy-Authorization=Digest user, $PASSWORD, $LOGIN",
        "header Bearer $LOGIN.$PASSWORD",
        "Cookie: a=b; session=$LOGIN; id=$PASSWORD",
        "{\"password\":\"$PASSWORD\",\"token\":\"$LOGIN\"}",
        "play_token=$LOGIN accessToken: $PASSWORD",
    )

    @Before
    fun setUp() {
        stored.delete()
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        CrashRecorder.install(context)
    }

    @After
    fun tearDown() {
        stored.delete()
        Thread.setDefaultUncaughtExceptionHandler(before)
    }

    private fun assertClean(from: String, out: String) =
        listOf(LOGIN, PASSWORD).forEach { assertFalse("$it of <$from> in <$out>", out.contains(it)) }

    private fun crash(error: Throwable) =
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)

    @Test
    fun `a crash is written without them and can be read`() = leaks.forEach { leak ->
        crash(IllegalStateException("outer", IllegalArgumentException(leak)))
        val out = stored.readText()
        assertClean(leak, out)
        assertTrue(out, "Caused by: java.lang.IllegalArgumentException: " in out)
        assertTrue(out, Regex("at tv\\.own\\.\\S*ReportsHoldNoSecretsTest\\S*\\(ReportsHoldNoSecretsTest\\.kt:\\d+\\)") in out)
    }

    @Test
    fun `a crash whose text throws is still written`() {
        crash(object : RuntimeException() {
            override fun toString(): String = error("no text")
        })
        assertTrue(stored.readText().contains("ReportsHoldNoSecretsTest.kt:"))
    }

    @Test
    fun `a crash an older build wrote leaves clean`() = leaks.forEach { leak ->
        stored.parentFile!!.mkdirs()
        stored.writeText("java.lang.IllegalStateException: $leak\n\tat a.b.C.d(C.kt:1)")
        val out = PlaybackErrorLog.reportText(context)
        assertClean(leak, out)
        assertTrue(out, "java.lang.IllegalStateException: " in out && "\tat a.b.C.d(C.kt:1)" in out)
    }

    @Test
    fun `the live journal keeps none`() = leaks.forEach { leak ->
        LiveDiagnosticsLog.event("play $leak")
        assertClean(leak, LiveDiagnosticsLog.snapshot())
        assertClean(leak, PlaybackErrorLog.reportText(context))
    }

    @Test
    fun `the report that is sent has none`() = leaks.forEach { assertClean(it, ProblemReport.redact(it)) }

    private companion object {
        const val LOGIN = "viewerlogin"
        const val PASSWORD = "Sekret7731"
    }
}
