package tv.own.owntv.player.engine

/** One native library: how large it is and what it must add up to before it is ever loaded. */
internal data class EngineLib(val name: String, val bytes: Long, val sha256: String)

/**
 * A player engine kept out of the APK and fetched by the app. [version] is part of every name, so a new build of the
 * engine never mixes with the old one. [libs] are in the order they are loaded in.
 */
internal data class EnginePack(val name: String, val version: String, val abi: String, val libs: List<EngineLib>) {
    val id: String get() = "$name-$version-$abi"
    val fileName: String get() = "$id.zip"
    val bytes: Long get() = libs.sumOf { it.bytes }
}

/** What the engines of this build are, checked by tools/engine/pack.py --check against the libraries themselves. */
internal object EnginePacks {
    const val VLC_VERSION = "3.7.7-1"

    /** Where the files lie, asked in turn. */
    val ADDRESSES = listOf(
        "https://github.com/swensi17/skmate-iptv/releases/download/engine-vlc-$VLC_VERSION/",
        "https://skmate.uz/engine/",
    )

    private val VLC = mapOf(
        "armeabi-v7a" to listOf(
            EngineLib("libvlc.so", 29_049_700L, "520bbfb9180fb69e1d26da547e3981f4b1f2458ec7f49eed45722ceeb6895f50"),
            EngineLib("libvlcjni.so", 67_112L, "45dc18c2b67fb6462e3e69202bef72b6f8395058e77a7cddb6a088be5aa61d89"),
        ),
        "arm64-v8a" to listOf(
            EngineLib("libvlc.so", 34_056_352L, "07e229f3f9135a32d1c37c8b6c08382dba866d9f0a0c48eb4cea47734638daee"),
            EngineLib("libvlcjni.so", 89_200L, "a8c53db84085eebb39a2e2898c74731357d459543282a1306d608b299ff7fafa"),
        ),
        "x86_64" to listOf(
            EngineLib("libvlc.so", 40_435_120L, "297561796d082657b0a4a3f233cc54ad5010e2209e35fca1e42bd959ba213e0d"),
            EngineLib("libvlcjni.so", 86_768L, "9aa5f0ba96f5f29b12a6970548c8bc6d6571fec483396534848a407dcd53d892"),
        ),
    )

    /** libVLC for [abi], or null where none is built. */
    fun vlc(abi: String): EnginePack? = VLC[abi]?.let { EnginePack("vlc", VLC_VERSION, abi, it) }
}
