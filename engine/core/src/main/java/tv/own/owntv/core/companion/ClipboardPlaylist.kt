package tv.own.owntv.core.companion

/** What the TV's clipboard holds for "From the clipboard": a playlist's address, a playlist's own text, or neither. */
sealed interface ClipboardPlaylist {
    data class Link(val url: String) : ClipboardPlaylist

    data class Text(val content: String) : ClipboardPlaylist

    companion object {
        /** One http(s) address, or an M3U's text (#EXTM3U and at least one #EXTINF); null for anything else. */
        fun read(clip: String?): ClipboardPlaylist? {
            val text = clip?.removePrefix("\uFEFF")?.trim().orEmpty()
            if (text.isEmpty()) return null
            if (text.startsWith("#EXTM3U") && text.contains("#EXTINF")) return Text(text)
            val link = text.takeIf { it.none(Char::isWhitespace) }
            return link?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }?.let { Link(it) }
        }
    }
}
