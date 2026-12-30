package tv.own.owntv.core.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class BackgroundErrorsTest {
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private val closed = CopyOnWriteArrayList<String?>()
    private val survived = CopyOnWriteArrayList<String?>()

    @Before
    fun setUp() {
        Thread.setDefaultUncaughtExceptionHandler { _, error -> closed += error.message }
        BackgroundErrors.install { _, error -> survived += error.message }
    }

    @After
    fun tearDown() = Thread.setDefaultUncaughtExceptionHandler(before)

    @Test
    fun `failed background work leaves the app open and the rest working`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        runBlocking {
            (1..FAILURES).map { scope.launch { error("gone") } }.joinAll()
            assertEquals("fine", scope.async { "fine" }.await())
        }
        scope.cancel()
        assertEquals(emptyList<String>(), closed)
        assertEquals(List(FAILURES) { "gone" }, survived)
    }

    @Test
    fun `any other thread still closes the app`() {
        thread(name = "main") { error("broken") }.join()
        assertEquals(listOf("broken"), closed)
        assertEquals(emptyList<String>(), survived)
    }

    private companion object {
        const val FAILURES = 200
    }
}
