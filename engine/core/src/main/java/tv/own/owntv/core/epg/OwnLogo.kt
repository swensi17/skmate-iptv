package tv.own.owntv.core.epg

/**
 * How a logo the viewer chose is written down with the channel's other edits: a link as it is, a picture from this
 * device by the name of the small copy the app keeps ([LogoFiles]), or the word that says "whatever the guide has".
 * A backup carries these words only, never a picture or a path, and a copy this device lacks is simply no logo.
 */
object OwnLogo {

    /** The logo of the guide channel this channel is matched to, followed when the match changes. */
    const val GUIDE = "guide"

    private const val SAVED = "saved:"
    private val COPY = Regex("saved:([0-9a-f]{16,64}\\.png)")

    fun isLink(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)

    fun saved(file: String): String = SAVED + file

    /** The file a saved picture is kept in; null for anything else, a name that leaves the folder included. */
    fun fileOf(value: String): String? = COPY.matchEntire(value)?.groupValues?.get(1)

    fun isKnown(value: String): Boolean = value == GUIDE || isLink(value) || fileOf(value) != null

    /**
     * [logos] as addresses to show, with the pictures in [files] only. [GUIDE] stays: the channel's match may change
     * under it.
     */
    fun shown(logos: Map<String, String>, files: Set<String>, address: (String) -> String): Map<String, String> {
        val out = HashMap<String, String>(logos.size)
        for ((key, value) in logos) {
            val file = fileOf(value)
            if (file == null) out[key] = value else if (file in files) out[key] = address(file)
        }
        return out
    }
}
