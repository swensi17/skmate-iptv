package tv.own.owntv.ui.components

import org.json.JSONObject

/** What a site's player told, in one word for all: [State.AD], its advertisement is on; [State.ON], it is over. */
internal class SiteHeard(
    val at: Float? = null,
    val length: Float? = null,
    val isMuted: Boolean? = null,
    val state: State? = null,
    /** How far the opening has come, 0 to 1; [MORE]: the site tries once more before the film. */
    val step: Float? = null,
) {
    enum class State { PLAY, PAUSE, END, ERROR, AD, ON }

    companion object {
        const val MORE = -1f
    }
}

/** How to talk to a player that stands in a frame: each is told and heard in its own words. */
internal interface SiteTalk {
    val play: String
    val pause: String
    val loud: String

    /** Said once the page has loaded, and whenever it begins to play or stops. */
    val hello: List<String> get() = emptyList()
    val begun: List<String> get() = emptyList()

    fun seek(to: Float): String

    /** Its sound, 0 to 1. */
    fun volume(share: Float): String
    fun hear(said: JSONObject): SiteHeard

    companion object {
        private const val RUTUBE = "https://rutube.ru/"
        private const val VIMEO = "https://player.vimeo.com/"

        fun isSite(clip: String): Boolean = clip.startsWith("https://") || clip.startsWith("http://")

        /** Null: a player nobody knows, it is only shown. */
        fun of(address: String): SiteTalk? = when {
            address.startsWith(RUTUBE) -> RutubeTalk
            address.startsWith(VIMEO) -> VimeoTalk
            else -> null
        }

        /** The address to open a player with: it begins by itself. */
        fun opened(address: String): String {
            if (address.startsWith(RUTUBE)) return address
            val more = if (address.startsWith(VIMEO)) "&controls=0&playsinline=1" else ""
            return address + (if ('?' in address) "&" else "?") + "autoplay=1" + more
        }
    }
}

private object RutubeTalk : SiteTalk {
    override val play = said("play")
    override val pause = said("pause")
    override val loud = said("unMute")

    /** Its own buttons would stand under ours. */
    override val begun = listOf("""{"type":"player:hideControls"}""")

    override fun seek(to: Float) = said("setCurrentTime", """{"time":$to}""")

    override fun volume(share: Float) = said("setVolume", """{"volume":$share}""")

    private fun said(word: String, data: String = "{}") = """{"type":"player:$word","data":$data}"""

    override fun hear(said: JSONObject): SiteHeard {
        val data = said.optJSONObject("data") ?: JSONObject()
        return when (said.optString("type")) {
            "player:durationChange" ->
                data.seconds("duration").let { long -> SiteHeard(length = long, step = long?.let { LENGTH }) }
            "player:currentTime" -> SiteHeard(at = data.place("time"), length = data.seconds("duration"))
            "player:volumeChange" -> SiteHeard(isMuted = data.optBoolean("muted"))
            "player:changeState" -> SiteHeard(state = stateOf(data.optString("state")))
            else -> said.optString("type").let { SiteHeard(state = momentOf(it, data), step = stepOf(it, data)) }
        }
    }

    private fun stepOf(type: String, data: JSONObject): Float? = when (type) {
        "player:init" -> INIT
        "player:ready" -> READY
        "player:playOptionsLoaded" -> OPTIONS
        "player:qualityList" -> QUALITIES
        "player:buffering" -> data.optJSONArray("range")?.let { it.optJSONObject(it.length() - 1) }?.let {
            val ahead = it.optDouble("end", 0.0) - it.optDouble("start", 0.0)
            if (ahead > 0) LENGTH + minOf(1f, ahead.toFloat() / ENOUGH_S) * IN_HAND else null
        }
        "player:adError" -> SiteHeard.MORE
        else -> null
    }

    private fun stateOf(word: String) = when (word) {
        "playing" -> SiteHeard.State.PLAY
        "paused", "pause" -> SiteHeard.State.PAUSE
        else -> null
    }

    private fun momentOf(type: String, data: JSONObject) = when (type) {
        "player:adStart" -> SiteHeard.State.AD
        "player:adEnd" -> SiteHeard.State.ON
        "player:rollState" -> if (data.optString("state") == "play") SiteHeard.State.AD else SiteHeard.State.ON
        "player:playComplete" -> SiteHeard.State.END
        "player:error" -> SiteHeard.State.ERROR
        else -> null
    }

    private const val INIT = 0.25f
    private const val READY = 0.35f
    private const val OPTIONS = 0.5f
    private const val QUALITIES = 0.6f
    private const val LENGTH = 0.7f
    private const val IN_HAND = 0.22f
    private const val ENOUGH_S = 8f
}

private object VimeoTalk : SiteTalk {
    override val play = """{"method":"play"}"""
    override val pause = """{"method":"pause"}"""
    override val loud = """{"method":"setVolume","value":1}"""
    override val hello = listOf("playProgress", "play", "pause", "finish", "error")
        .map { """{"method":"addEventListener","value":"$it"}""" }

    override fun seek(to: Float) = """{"method":"setCurrentTime","value":$to}"""
    override fun volume(share: Float) = """{"method":"setVolume","value":$share}"""

    override fun hear(said: JSONObject): SiteHeard {
        val data = said.optJSONObject("data") ?: JSONObject()
        val state = when (said.optString("event")) {
            "playProgress", "play" -> SiteHeard.State.PLAY
            "pause" -> SiteHeard.State.PAUSE
            "finish", "ended" -> SiteHeard.State.END
            "error" -> SiteHeard.State.ERROR
            else -> return SiteHeard(step = if (said.optString("event") == "ready") READY else null)
        }
        return SiteHeard(data.place("seconds"), data.seconds("duration"), state = state)
    }

    private const val READY = 0.5f
}

private fun JSONObject.place(name: String): Float? = optDouble(name).takeIf { !it.isNaN() }?.toFloat()

/** A length; a player that does not know it yet says nought. */
private fun JSONObject.seconds(name: String): Float? = place(name)?.takeIf { it > 0f }
