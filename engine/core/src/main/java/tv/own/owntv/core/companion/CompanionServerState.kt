package tv.own.owntv.core.companion

import android.graphics.Bitmap

sealed interface CompanionFailure {
    data object InvalidPort : CompanionFailure
    data class PortInUse(val port: Int) : CompanionFailure
    data object Unavailable : CompanionFailure

    /** No Wi-Fi and no cable a phone could reach this device through. */
    data object NoHomeNetwork : CompanionFailure
}

/**
 * What the page a phone opens on this device is doing, as the screens show it. The QR of a window carries its address and,
 * after the `#`, its one-time key; [Listening.pin] is for the address typed by hand, and empty once it has been guessed at.
 */
sealed interface CompanionServerState {
    data object Idle : CompanionServerState
    data object Starting : CompanionServerState
    data class Listening(
        val port: Int,
        val urls: List<String>,
        val pin: String,
        val qr: Bitmap?,
    ) : CompanionServerState
    data class Failed(val failure: CompanionFailure) : CompanionServerState

    /** The window stood for ten minutes and its port is closed; a new QR opens it again. */
    data object Expired : CompanionServerState

    /**
     * The sync between two devices, closed by the server itself after [CompanionHttpServer.MAX_PIN_ATTEMPTS] wrong PINs.
     * Distinct from [Failed] because nothing went wrong with the app — the user just needs to start
     * the link again, which mints a fresh PIN.
     */
    data object Locked : CompanionServerState
}
