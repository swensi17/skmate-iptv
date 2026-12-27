package tv.own.owntv.player

/**
 * What the decoder hands to the screen, for the problem report: the size of its buffer, the part of it that is the
 * picture, and the surface it is stretched over. Rows the decoder adds under a picture show as a black strip where
 * the display does not cut them off, and nothing else in the report tells that strip from one sent by the channel.
 */
internal object FrameFacts {
    /** [read]: a number of the decoder's output format by its MediaFormat key, null when it does not say. */
    fun ofDecoder(read: (String) -> Int?): String {
        val edges = listOf("crop-left", "crop-top", "crop-right", "crop-bottom").map(read)
        val crop = if (null in edges) "none" else edges.joinToString(",")
        return "buffer ${size(read("width"), read("height"))}, rows ${read("slice-height") ?: "?"}, crop $crop"
    }

    fun size(width: Int?, height: Int?): String = "${width ?: "?"}x${height ?: "?"}"
}
