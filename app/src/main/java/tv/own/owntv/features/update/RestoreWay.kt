package tv.own.owntv.features.update

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.core.update.ReleaseAbi
import tv.own.owntv.core.update.ReleaseList

/** Where an older version, just installed on a phone, takes a backup from. */
internal enum class RestoreWay {
    /** "Restore a backup" on the phone's first screen. */
    FIRST_SCREEN,

    /** The phone's own screens had no restore yet: the settings lead to the TV's. */
    TV_LOOK,

    /** One phone screen, then the TV's first steps with the import among them. */
    ADD_PLAYLIST,

    /** The TV's first steps alone. */
    TV_STEPS,
    ;

    /** A version without screens for a phone looks there as it does on a TV. */
    val hasPhoneScreens: Boolean get() = this == FIRST_SCREEN || this == TV_LOOK
}

internal fun restoreWay(version: String): RestoreWay {
    fun since(first: String) = ReleaseList.compare(version, first) >= 0
    return when {
        since("2.9.35") -> RestoreWay.FIRST_SCREEN
        since("2.9.20") -> RestoreWay.TV_LOOK
        since("2.7.8") -> RestoreWay.ADD_PLAYLIST
        else -> RestoreWay.TV_STEPS
    }
}

/** Until 2.9.34 a restore in the settings brought the playlists back and left the channels to be fetched by hand. */
internal fun fetchesRestored(version: String): Boolean = ReleaseList.compare(version, "2.9.34") >= 0

/**
 * The button of that version's own list of files that lets it see a backup saved before the reinstall: to the
 * system the file is no longer its own. Before 2.5.3 there was none.
 */
@StringRes
internal fun accessButton(version: String): Int? = when {
    ReleaseList.compare(version, "2.8.1") >= 0 -> R.string.files_grant
    ReleaseList.compare(version, "2.5.3") >= 0 -> R.string.storage_allow_files
    else -> null
}

/** Before 2.4.3 there was only the 32-bit arm file, and a phone without 32-bit support cannot take it. */
internal fun runsOnPhone(version: String, abi: ReleaseAbi, takes32Bit: Boolean): Boolean =
    abi != ReleaseAbi.ARM64 || takes32Bit || ReleaseList.compare(version, "2.4.3") >= 0
