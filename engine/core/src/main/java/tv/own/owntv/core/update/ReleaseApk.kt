package tv.own.owntv.core.update

/** Which of a release's APKs this install can take. */
enum class ReleaseAbi {
    /** 32-bit arm: the default build, it installs on every arm TV. */
    ARM,

    /** The 64-bit arm build, for a TV already running it. */
    ARM64,
    X86_64,

    /** Android 6: a build of its own, the others install from Android 7 on. */
    ANDROID6,
    ;

    /** How the file's name ends, after the version. */
    val ending: String get() = if (this == ANDROID6) ANDROID6_ENDING else name.lowercase(java.util.Locale.ROOT)

    companion object {
        internal const val ANDROID6_ENDING = "tv-android6"

        fun current(sdk: Int = android.os.Build.VERSION.SDK_INT): ReleaseAbi = when {
            sdk < android.os.Build.VERSION_CODES.N -> ANDROID6
            android.os.Build.SUPPORTED_ABIS.firstOrNull() == "x86_64" -> X86_64
            // The ABI this app runs under, not what the chip could run: a 64-bit TV with a 32-bit system
            // runs the 32-bit build, and the 64-bit file would not install there.
            android.os.Process.is64Bit() -> ARM64
            else -> ARM
        }
    }
}

/**
 * The download URL of the release APK for [abi], from (asset name, url) pairs. Releases carry
 * `-arm.apk` (32-bit arm), `-arm64.apk` and `-x86_64.apk`, plus `SkMate-IPTV.apk`, a copy of the arm one, and
 * `SkMate-Phone-arm64.apk`, a copy of the arm64 one.
 * A 64-bit install falls back to the 32-bit arm file on a release without a 64-bit one. Never an APK for
 * another processor family.
 *
 * `-tv-android6.apk` and its copy `SkMate-TV-Android6.apk` are for Android 6 alone, which takes nothing else. Versions
 * up to 2.9.24 know nothing of them and take the first file by name that says neither x86_64 nor arm64: both names come
 * after `-arm.apk`, and must.
 */
fun pickReleaseApk(assets: List<Pair<String, String>>, abi: ReleaseAbi): String? {
    // The copy for phones goes last: the same release has a file of its own for a TV.
    val (six, apks) = assets.filter { it.first.endsWith(".apk", ignoreCase = true) }
        .sortedBy { it.first.contains("phone", ignoreCase = true) }
        .partition { it.first.contains("android6", ignoreCase = true) }
    fun named(part: String) = apks.firstOrNull { it.first.contains(part, ignoreCase = true) }?.second
    val arm = apks.firstOrNull {
        !it.first.contains("x86_64", ignoreCase = true) && !it.first.contains("arm64", ignoreCase = true)
    }?.second
    return when (abi) {
        ReleaseAbi.X86_64 -> named("x86_64")
        ReleaseAbi.ARM64 -> named("arm64") ?: arm
        ReleaseAbi.ARM -> arm
        ReleaseAbi.ANDROID6 -> six.firstOrNull()?.second
    }
}
