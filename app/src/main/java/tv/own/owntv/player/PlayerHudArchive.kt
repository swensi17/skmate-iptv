package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState

// Kept out of PlayerHud's own body on purpose: that function is so large that R8's output for it, with these
// branches inside, failed the bytecode verifier of Android 7 to 9 (VerifyError, the app closed on start).

/** Left and right move through the picture: the archive (when the setting or watching it says so) or a film. */
internal fun leftRightSeeks(
    hasArchive: Boolean,
    liveLeftRightRewinds: Boolean,
    timeshiftOffset: () -> Int?,
    isLive: Boolean,
    duration: Long,
): Boolean = if (hasArchive) liveLeftRightRewinds || inArchive(timeshiftOffset) else !isLive && duration > 0L

/** Already watching the archive: the remote's ◀ ▶ move through it at once. */
internal fun inArchive(timeshiftOffset: () -> Int?): Boolean = (timeshiftOffset() ?: 0) > 0

/** A pointer click on the info's line: the archive goes to that wall-clock moment. Null with no archive. */
internal fun archiveSeekTo(
    onScrubLive: ((Int) -> Unit)?,
    timeshiftOffset: () -> Int?,
    rewindReachSec: (() -> Int)?,
    onMoved: () -> Unit,
): ((Long) -> Unit)? {
    val scrub = onScrubLive ?: return null
    return { target -> archiveSeekToMoment(target, scrub, timeshiftOffset, rewindReachSec); onMoved() }
}

private fun archiveSeekToMoment(
    target: Long,
    scrub: (Int) -> Unit,
    timeshiftOffset: () -> Int?,
    rewindReachSec: (() -> Int)?,
) {
    val offset = timeshiftOffset() ?: 0
    val back = ((System.currentTimeMillis() - offset * ARCHIVE_MS_PER_SECOND - target) / ARCHIVE_MS_PER_SECOND).toInt()
    // Not past the archive's oldest moment.
    val room = (rewindReachSec?.invoke() ?: Int.MAX_VALUE) - offset
    val step = back.coerceAtMost(room)
    if (step != 0) scrub(step)
}

/** Settings › Live rewind step, read live. */
@Composable
internal fun rememberTapStepSec(): androidx.compose.runtime.State<Int> =
    org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
        .liveRewindStepSec.collectAsState(tv.own.owntv.core.settings.SeekSteps.DEFAULT_LIVE_REWIND_STEP_SEC)

private const val ARCHIVE_MS_PER_SECOND = 1_000L
