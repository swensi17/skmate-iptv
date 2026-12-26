package tv.own.owntv.player

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class OpenCallsTest {
    @Test fun `a stream still being read is closed at once, and the next request works`() {
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
            val closed = CountDownLatch(1)
            thread(isDaemon = true) {
                server.accept().use { s ->
                    s.getInputStream().read(ByteArray(4096))
                    s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\n\r\nlive".toByteArray()); flush() }
                    // A live server that says nothing more: only the other side closing ends this read.
                    runCatching { s.getInputStream().read() }
                    closed.countDown()
                }
                server.accept().use { s ->
                    s.getInputStream().read(ByteArray(4096))
                    s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".toByteArray()); flush() }
                }
            }
            val calls = OpenCalls(OkHttpClient())
            val request = Request.Builder().url("http://127.0.0.1:${server.localPort}/").build()
            val stream = calls.client.newCall(request).execute().body.byteStream()
            stream.read(ByteArray(4))
            var failure: Throwable? = null
            val reader = thread { failure = runCatching { stream.read() }.exceptionOrNull() }
            calls.cancel()
            assertTrue(closed.await(1, TimeUnit.SECONDS))
            reader.join(1_000)
            assertNotNull(failure)
            assertTrue(calls.client.newCall(request).execute().use { it.isSuccessful })
        }
    }
}
