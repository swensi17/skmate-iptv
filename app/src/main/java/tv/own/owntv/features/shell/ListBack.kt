package tv.own.owntv.features.shell

internal enum class ListBack { CLOSE_APP, TO_CHANNEL, ASK_AGAIN }

/**
 * What Back does in the channel list. [sinceLastMs]: since the Back that asked for another one, [windowMs] is how long
 * it counts. [toChannel]: the viewer's setting. [channelWaits]: there is a channel to return to.
 */
internal fun listBack(
    sinceLastMs: Long,
    windowMs: Long,
    toChannel: Boolean,
    channelWaits: () -> Boolean,
): ListBack = when {
    sinceLastMs < windowMs -> ListBack.CLOSE_APP
    toChannel && channelWaits() -> ListBack.TO_CHANNEL
    else -> ListBack.ASK_AGAIN
}
