package tv.own.owntv.player

import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * [client] is the given one, and every request made through it can be cut off at once. ExoPlayer's loader lets go of a
 * live stream only when its next read ends, over a second after the player was released: the next player's connection
 * was a second viewing for a provider that allows one.
 */
internal class OpenCalls(base: OkHttpClient) {
    private val open = ConcurrentHashMap.newKeySet<Call>()

    val client: OkHttpClient = base.newBuilder().eventListener(object : EventListener() {
        override fun callStart(call: Call) { open += call }
        override fun callEnd(call: Call) { open -= call }
        override fun callFailed(call: Call, ioe: IOException) { open -= call }
    }).build()

    /** Closes the sockets of what is still being read. Safe on the interface thread; idle connections stay for the next request. */
    fun cancel() = open.toList().forEach { it.cancel() }
}
