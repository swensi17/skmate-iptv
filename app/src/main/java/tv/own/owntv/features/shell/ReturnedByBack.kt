package tv.own.owntv.features.shell

/**
 * Back in the channel list leads to the picture that was on, so the way out of the app is a second Back within
 * [windowMs] of it: as many presses as when the list itself asked for the second one.
 */
internal class ReturnedByBack(private val windowMs: Long) {
    private var at: Long? = null
    private var closing = false

    fun returned(nowMs: Long) { at = nowMs }

    /** Every key comes here first. True: it is that second Back, nobody else gets it; [close] runs on its release. */
    fun takes(back: Boolean, down: Boolean, nowMs: Long, close: () -> Unit): Boolean {
        if (down && !closing) {
            closing = back && at?.let { nowMs - it < windowMs } == true
            at = null
        }
        val mine = closing && back
        if (mine && !down) {
            closing = false
            close()
        }
        return mine
    }
}
