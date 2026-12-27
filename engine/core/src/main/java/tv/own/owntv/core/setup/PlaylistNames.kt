package tv.own.owntv.core.setup

/** What a new playlist is called until the viewer says otherwise. */
object PlaylistNames {
    /** [wanted], or "[wanted] 2", "[wanted] 3" and so on while a playlist of that name is there already. */
    fun free(wanted: String, taken: Collection<String>): String {
        val used = taken.mapTo(HashSet()) { it.trim().lowercase() }
        return generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted $it" }.first { it.lowercase() !in used }
    }

    /** The name a playlist's file gives it: without the folders before it and the .m3u after it. */
    fun ofFile(file: String): String = file.substringAfterLast('/').substringAfterLast('\\').trim().replace(ENDING, "").trim()

    private val ENDING = Regex("""(\.(m3u8?|txt|gz))+$""", RegexOption.IGNORE_CASE)
}
