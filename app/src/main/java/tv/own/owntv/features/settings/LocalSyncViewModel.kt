package tv.own.owntv.features.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.companion.CompanionServerState
import tv.own.owntv.core.sync.local.DiscoveredDevice
import tv.own.owntv.core.sync.local.LocalSyncManager
import tv.own.owntv.core.sync.local.PairedDevice
import tv.own.owntv.core.sync.local.SyncDirection
import tv.own.owntv.core.sync.local.SyncFailure

/**
 * Local sync from the television's side — the same feature the phone has, driven with a D-pad.
 *
 * The television is usually the one being connected TO: it shows a PIN and a QR code and the phone's
 * camera reads it. But it can also go the other way, because a sync only one device can start is not
 * much of a sync — so the phone can be found on the network here too, and the PIN typed with the
 * remote.
 *
 * Everything below is core's ([LocalSyncManager]); this only sequences the screen.
 */
class LocalSyncViewModel(
    private val sync: LocalSyncManager,
) : ViewModel() {

    val paired: StateFlow<List<PairedDevice>> = sync.pairedDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val hosting: StateFlow<CompanionServerState> = sync.hostState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CompanionServerState.Idle)

    val deviceName: String get() = sync.deviceName

    var found by mutableStateOf<List<DiscoveredDevice>>(emptyList())
        private set

    var step by mutableStateOf<Step?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var error by mutableStateOf<SyncFailure?>(null)
        private set

    sealed interface Step {
        data object FindDevice : Step
        data class EnterPin(val address: String, val port: Int) : Step
        data class ChooseDirection(val device: PairedDevice) : Step
        data class ChooseSections(val device: PairedDevice, val direction: SyncDirection) : Step
        data class Confirm(
            val device: PairedDevice?,
            val direction: SyncDirection,
            val file: File,
            val preview: BackupManager.Preview,
            val sections: Set<BackupManager.Section>,
            /** The key that opens [file]. Worked out by core, never typed by anyone. */
            val password: String?,
        ) : Step
        data class Result(
            val received: BackupManager.ImportSummary?,
            val sent: Boolean,
            /** A merge got the other device's data but could not send this one's back. */
            val sendBack: SyncFailure? = null,
        ) : Step
    }

    private var discovery: Job? = null
    private var incomingWatcher: Job? = null
    private var hostJob: Job? = null

    /** The step being worked on: one at a time, and gone when the user cancels it. */
    private var working: Job? = null

    /** Opens the listener the moment the screen appears: on a television, waiting is the usual role. */
    fun startHosting() {
        val previous = hostJob
        previous?.cancel()
        error = null
        hostJob = viewModelScope.launch {
            // The one before has to let go of the port and the file first.
            previous?.join()
            busy = true
            try {
                sync.startHosting().onFailure { error = SyncFailure.Unknown }
            } finally {
                busy = false
            }
        }
        // Guarded: hosting can be switched off and on again, and a second collector would preview the
        // same arriving container twice.
        if (incomingWatcher?.isActive != true) incomingWatcher = viewModelScope.launch {
            sync.incoming.collect { file ->
                val payload = sync.previewIncoming(file).getOrNull() ?: return@collect
                step = Step.Confirm(
                    device = null,
                    direction = SyncDirection.RECEIVE,
                    file = payload.file,
                    preview = payload.preview,
                    sections = BackupManager.Section.entries.toSet(),
                    password = payload.password,
                )
            }
        }
    }

    fun stopHosting() {
        hostJob?.cancel()
        sync.stopHosting()
    }

    /** Runs one step's work. A second press while it runs does nothing. */
    private fun work(block: suspend () -> Unit) {
        if (working?.isActive == true) return
        error = null
        busy = true
        working = viewModelScope.launch {
            try {
                block()
            } finally {
                busy = false
            }
        }
    }

    fun beginPairing() {
        step = Step.FindDevice
        found = emptyList()
        discovery?.cancel()
        discovery = viewModelScope.launch {
            sync.discover().collect { device ->
                if (found.none { it.address == device.address }) found = found + device
            }
        }
    }

    fun chooseAddress(address: String, port: Int) {
        discovery?.cancel()
        step = Step.EnterPin(address, port)
    }

    /**
     * The pairing this discovered device already has here, or null.
     *
     * Its announced id first, because that is the thing that does not change; the address only as a
     * fallback for a device too old to announce one, where a router handing out a new lease would
     * make a known device look new.
     */
    fun pairedMatch(device: DiscoveredDevice): PairedDevice? {
        val known = paired.value
        return device.deviceId.takeIf { it.isNotBlank() }?.let { id -> known.firstOrNull { it.id == id } }
            ?: known.firstOrNull { it.address == device.address }
    }

    /**
     * Picking a device out of the found list. One that is already paired goes straight to its actions:
     * asking for a PIN again would be asking the user to prove something this device already knows.
     */
    fun choose(device: DiscoveredDevice) {
        val existing = pairedMatch(device)
        if (existing == null) {
            chooseAddress(device.address, device.port)
        } else {
            discovery?.cancel()
            step = Step.ChooseDirection(existing)
        }
    }

    fun submitPin(pin: String) {
        val current = step as? Step.EnterPin ?: return
        work {
            sync.pair(current.address, current.port, pin)
                .onSuccess { step = Step.ChooseDirection(it) }
                .onFailure { error = sync.failureFor(it) }
        }
    }

    fun unpair(device: PairedDevice) {
        viewModelScope.launch { sync.unpair(device.id) }
    }

    fun chooseDevice(device: PairedDevice) {
        step = Step.ChooseDirection(device)
    }

    fun chooseDirection(direction: SyncDirection) {
        val device = (step as? Step.ChooseDirection)?.device ?: return
        step = Step.ChooseSections(device, direction)
    }

    fun start(sections: Set<BackupManager.Section>) {
        val current = step as? Step.ChooseSections ?: return
        work {
            when (current.direction) {
                SyncDirection.SEND -> sync.send(current.device, sections)
                    .onSuccess { step = Step.Result(received = null, sent = true) }
                    .onFailure { error = reason() }
                SyncDirection.RECEIVE, SyncDirection.MERGE -> sync.fetch(current.device, sections)
                    .onSuccess { payload ->
                        step = Step.Confirm(
                            current.device, current.direction, payload.file, payload.preview, sections, payload.password,
                        )
                    }
                    .onFailure { error = reason() }
            }
        }
    }

    /** [deviceSettings]: the other device's hardware settings were ticked on the confirm step. */
    fun confirm(deviceSettings: Boolean = false) {
        val current = step as? Step.Confirm ?: return
        work {
            // Not cut off when the app is closed, as a restored backup is not.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                sync.apply(current.file, current.sections, current.password, deviceSettings)
            }
                .onSuccess { summary ->
                    val back = current.device?.takeIf { current.direction == SyncDirection.MERGE }
                        ?.let { sync.send(it, current.sections) }
                    step = Step.Result(
                        received = summary,
                        sent = back?.isSuccess == true,
                        sendBack = back?.exceptionOrNull()?.let(sync::failureFor),
                    )
                }
                .onFailure { error = reason() }
        }
    }

    fun cancel() {
        // Data already going in is not cut off half way; everything before that is dropped with its answer.
        if (step is Step.Confirm && working?.isActive == true) return
        working?.cancel()
        error = null
        (step as? Step.Confirm)?.file?.delete()
        discovery?.cancel()
        step = null
        sync.clearProgress()
    }

    fun dismissError() {
        error = null
    }

    override fun onCleared() {
        discovery?.cancel()
        stopHosting()
        super.onCleared()
    }

    private fun reason(): SyncFailure =
        (sync.progress.value as? tv.own.owntv.core.sync.local.SyncProgress.Failed)?.reason ?: SyncFailure.Unknown

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
