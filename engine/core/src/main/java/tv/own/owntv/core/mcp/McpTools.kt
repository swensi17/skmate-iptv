package tv.own.owntv.core.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * The tools an AI client calls, run on the TV. A call is `{tool, args}`; the answer is `{ok: true, result}` or
 * `{ok: false, error}`. The look of the app is always open to a connected client; everything else ([McpFull]) only while
 * the user has switched "Full access" on.
 */
class McpTools(
    private val applier: ThemeApplier,
    private val scope: CoroutineScope,
    private val full: McpFull,
    private val fullAccess: () -> Boolean,
) {
    private var previewJob: Job? = null

    suspend fun call(tool: String, args: JSONObject): JSONObject = runCatching {
        if (tool in McpFull.TOOLS) {
            if (!fullAccess()) return@runCatching fail(ACCESS_OFF)
            return@runCatching capped(full.call(tool, args))
        }
        when (tool) {
            "get_status" -> status()
            "get_theme_schema" -> ok(JSONObject().put("schema", ThemeSpecs.schema()))
            "get_current_theme" -> ok(JSONObject().put("theme", applier.current().toJson()))
            "list_presets" -> ok(JSONObject().put("presets", presets()))
            "preview_theme" -> change(args, previewSeconds = PREVIEW_SECONDS)
            "apply_theme" -> change(args, previewSeconds = 0)
            "revert_theme" -> revert()
            else -> fail("unknown tool: ${tool.take(MAX_NAME)}")
        }
    }.getOrElse { fail("failed: ${it.javaClass.simpleName}") }

    /** Ends a running preview without changing anything (the link closed: the look is put back). */
    suspend fun stop() {
        full.stop()
        if (previewJob?.isActive == true) {
            previewJob?.cancel()
            applier.revert()
        }
        previewJob = null
    }

    private fun presets() = JSONArray().also { list ->
        ThemePresets.all.forEach { list.put(JSONObject().put("id", it.id).put("title", it.title).put("theme", it.spec.toJson())) }
    }

    private suspend fun change(args: JSONObject, previewSeconds: Int): JSONObject {
        val given = when {
            args.has("preset") -> ThemePresets.find(args.optString("preset"))?.spec
                ?: return fail("unknown preset, see list_presets")
            args.has("theme") -> {
                val obj = args.optJSONObject("theme") ?: return fail("theme must be an object")
                when (val p = ThemeSpecs.parse(obj)) {
                    is ThemeParse.Refused -> return fail(p.errors.joinToString("; "))
                    is ThemeParse.Ok -> p.spec
                }
            }
            else -> return fail("pass theme or preset")
        }
        if (given.isEmpty()) return fail("the theme has nothing to change")
        applier.refusal(given)?.let { return fail(it) }
        // A new change while a preview runs: the preview's own look is the one to go back to.
        if (previewJob?.isActive == true) {
            previewJob?.cancel()
            applier.revert()
        }
        applier.apply(given)
        previewJob = null
        if (previewSeconds > 0) {
            previewJob = scope.launch {
                delay(previewSeconds * MS)
                applier.revert()
            }
        }
        val out = JSONObject().put("theme", applier.current().toJson())
        if (previewSeconds > 0) out.put("revertsInSeconds", previewSeconds) else out.put("canRevert", applier.hasPrevious())
        return ok(out)
    }

    private suspend fun revert(): JSONObject {
        previewJob?.cancel()
        previewJob = null
        return if (applier.revert()) ok(JSONObject().put("theme", applier.current().toJson())) else fail("nothing to revert")
    }

    private suspend fun status(): JSONObject {
        val info = full.status()
        info.put("fullAccess", fullAccess()).put("canRevertTheme", applier.hasPrevious())
        return ok(info)
    }

    /** An answer must fit what the service passes on; a long list is asked for in pages instead. */
    private fun capped(answer: JSONObject): JSONObject =
        if (answer.toString().length > MAX_ANSWER) fail("the answer is too long: ask for fewer items (limit, offset)") else answer

    private fun ok(result: JSONObject) = JSONObject().put("ok", true).put("result", result)

    private fun fail(error: String) = JSONObject().put("ok", false).put("error", error)

    private companion object {
        const val PREVIEW_SECONDS = 60
        const val MS = 1000L
        const val MAX_NAME = 40
        const val MAX_ANSWER = 22_000
        const val ACCESS_OFF = "full access is off: ask the user to turn on Settings › General › Network › MCP › Full access on the TV"
    }
}
