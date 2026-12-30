package tv.own.owntv.core.kino

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * The catalogue kept in [file] together with its mark, the first line. [ask] reads a page of the server by name. The
 * kept one is shown at once; what changed since comes by [news], which asks for a few bytes. [server] is who answered last.
 */
internal class KinoKeep(private val file: File, private val server: () -> Int = { 0 }, private val ask: suspend (String) -> String) {
    private class Kept(val mark: String, val hall: KinoHall)

    private val lock = Mutex()
    private var kept: Kept? = null

    /** The kept catalogue, the server's when there is none. */
    suspend fun hall(): KinoHall = lock.withLock { (had() ?: first()).hall }

    /** The catalogue when the server has another one than the kept; null: nothing new. */
    suspend fun news(): KinoHall? = lock.withLock {
        val had = had() ?: return@withLock first().hall
        val mark = mark()
        if (mark.isEmpty() || mark == had.mark) null else load(mark).hall
    }

    private fun had(): Kept? = kept ?: runCatching {
        val (mark, text) = file.readText().split('\n', limit = 2)
        Kept(mark, KinoReader.hallOf(text))
    }.getOrNull()?.also { kept = it }

    private suspend fun first(): Kept {
        val mark = try {
            mark()
        } catch (_: IOException) {
            ""
        } catch (_: JSONException) {
            ""
        }
        return load(mark)
    }

    private suspend fun mark(): String = JSONObject(ask("version")).optString("v")

    private suspend fun load(mark: String): Kept {
        val marked = server()
        val text = ask(if (mark.isEmpty()) LIST else "$LIST?v=$mark")
        // The other server may be a step behind: its list under this mark would never be asked for again.
        val its = if (server() == marked) mark else ""
        val made = Kept(its, KinoReader.hallOf(text))
        runCatching {
            val part = File(file.path + ".part")
            part.writeText("$its\n$text")
            part.renameTo(file)
        }
        kept = made
        return made
    }

    private companion object {
        const val LIST = "v1.json"
    }
}
