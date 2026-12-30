package tv.own.owntv.core.kino

/** The clips on both sides of one: the same series or show first, then the order of its category; [link] is of [next]. */
class ClipSides(val prev: KinoItem?, val next: KinoItem?, val link: ClipLink?) {
    companion object {
        val None = ClipSides(null, null, null)
    }
}

/** Finds what plays before and after a clip of the channels, reading them by [pages]. */
class ClipQueue(private val pages: KinoTubePages) {
    private class Read(val clips: List<KinoItem>, val series: ClipSeries)

    /** The list looked through last: the next clip is most likely of the same one. */
    @Volatile
    private var last: Read? = null

    @Synchronized
    private fun sides(clips: List<KinoItem>, key: String): ClipSides? {
        val at = clips.indexOfFirst { it.key == key }
        if (at < 0) return null
        val read = last?.takeIf { it.clips === clips }
            ?: Read(clips, ClipSeries(clips.map { ClipName(it.title, isSong(it)) })).also { last = it }
        val next = read.series.beside(at, 1)
        val prev = read.series.beside(at, -1)
        return ClipSides(prev?.let { clips[it.at] }, next?.let { clips[it.at] }, next?.link)
    }

    /**
     * The next episode may stand anywhere, so the whole list of [tubes] with [item] in it is read; songs go in order and
     * need it only at the end of what is here. [channel] names the channel of a clip begun long ago, deep in its list.
     */
    suspend fun around(item: KinoItem, tubes: List<KinoTube>, read: suspend (KinoTube) -> Unit, channel: suspend () -> String?): ClipSides {
        val own = tubes.filter { item.isClip && it.count > 0 }
        fun of(tube: KinoTube) = sides(pages.had.value.clipsOf(tube), item.key)
        fun isWhole(tube: KinoTube) = pages.had.value.isWhole(tube)
        own.forEach { tube ->
            val here = of(tube) ?: return@forEach
            if (isWhole(tube) || (here.next != null && isSong(item))) return here
            read(tube)
            return of(tube) ?: here
        }
        if (own.isEmpty()) return ClipSides.None
        val its = channel()
        for (tube in own.filterNot(::isWhole).sortedByDescending { it.id == its }.take(TRIES)) {
            read(tube)
            of(tube)?.let { return it }
        }
        return ClipSides.None
    }

    private companion object {
        /** How many channels are read to find a clip. */
        const val TRIES = 4
        val Song = Regex("lyric|official (?:music )?(?:video|audio)|visuali[sz]er", RegexOption.IGNORE_CASE)

        fun isSong(item: KinoItem) = Song.containsMatchIn(item.title)
    }
}
