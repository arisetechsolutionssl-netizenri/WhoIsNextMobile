package com.whoisnext.app.ui.queuecontrol

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.bluetooth.ConnectionState
import com.whoisnext.app.bluetooth.SendResult
import com.whoisnext.app.data.SkippedNumberRepository
import com.whoisnext.app.data.SkippedNumberRepository.SkippedEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

// ─────────────────────────────────────────────────────────────
//  UI State
// ─────────────────────────────────────────────────────────────

data class QueueControlUiState(
    // ── Queue numbers ─────────────────────────────────────────
    val currentNumber    : Int                  = 0,
    val skippedEntries   : List<SkippedEntry>   = emptyList(),

    // ── Send feedback ─────────────────────────────────────────
    val isSending        : Boolean              = false,
    val sendError        : String?              = null,
    val lastSentNumber   : Int?                 = null,

    // ── Dialog visibility ─────────────────────────────────────
    val showSkipConfirm  : Boolean              = false,   // confirm before skipping
    val recallTarget     : SkippedEntry?        = null,    // drives recall bottom sheet

    // ── Connection info ───────────────────────────────────────
    val deviceName       : String               = "",
    val deviceAddress    : String               = ""
)

// ─────────────────────────────────────────────────────────────
//  ViewModel
// ─────────────────────────────────────────────────────────────

class QueueControlViewModel(
    private val bluetoothService    : BluetoothService,
    private val skippedRepository   : SkippedNumberRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(QueueControlUiState())
    val uiState: StateFlow<QueueControlUiState> = _uiState.asStateFlow()

    val connectionState: StateFlow<ConnectionState> = bluetoothService.connectionState

    // Unique ID for this connection session — links skipped entries
    private val sessionId: String = UUID.randomUUID().toString()

    // MAC address of the currently connected device
    private var connectedMac: String = ""

    // ─────────────────────────────────────────────────────────
    //  Initialise on screen entry
    // ─────────────────────────────────────────────────────────

    init {
        // Observe connection state to capture device info and
        // load any previously skipped numbers for this device
        viewModelScope.launch {
            bluetoothService.connectionState.collect { state ->
                if (state is ConnectionState.Connected) {
                    connectedMac = state.deviceAddress
                    _uiState.value = _uiState.value.copy(
                        deviceName    = state.deviceName,
                        deviceAddress = state.deviceAddress,
                        skippedEntries = skippedRepository.getSkipped(connectedMac)
                    )
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Next
    // ─────────────────────────────────────────────────────────

    /**
     * Advances the queue to the next number and sends it to the display.
     * Auto-removes any skipped numbers that are now in the past.
     */
    fun onNext() {
        val next = _uiState.value.currentNumber + 1
        sendNumber(next) {
            // After advancing, remove skipped numbers that are now passed
            skippedRepository.removePassedNumbers(connectedMac, next)
            _uiState.value = _uiState.value.copy(
                currentNumber  = next,
                skippedEntries = skippedRepository.getSkipped(connectedMac)
            )
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Previous
    // ─────────────────────────────────────────────────────────

    /**
     * Goes back one number (minimum 1).
     * Does NOT restore any skipped entries — going back is just
     * a display correction.
     */
    fun onPrevious() {
        val prev = (_uiState.value.currentNumber - 1).coerceAtLeast(1)
        sendNumber(prev) {
            _uiState.value = _uiState.value.copy(currentNumber = prev)
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Skip
    // ─────────────────────────────────────────────────────────

    /** Shows the skip confirmation dialog. */
    fun onSkipClicked() {
        _uiState.value = _uiState.value.copy(showSkipConfirm = true)
    }

    /** Dismissed the skip confirmation without skipping. */
    fun onSkipDismissed() {
        _uiState.value = _uiState.value.copy(showSkipConfirm = false)
    }

    /**
     * Confirmed skip:
     * 1. Saves current number to skipped tray
     * 2. Advances queue by 1
     * 3. Sends new number to display
     */
    fun onSkipConfirmed() {
        val skippedNumber = _uiState.value.currentNumber
        val next          = skippedNumber + 1

        // Save to skipped tray first
        skippedRepository.addSkipped(
            macAddress = connectedMac,
            number     = skippedNumber,
            sessionId  = sessionId
        )

        sendNumber(next) {
            _uiState.value = _uiState.value.copy(
                currentNumber  = next,
                skippedEntries = skippedRepository.getSkipped(connectedMac),
                showSkipConfirm = false
            )
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Recall
    // ─────────────────────────────────────────────────────────

    /**
     * User tapped a skipped number chip — show the recall bottom sheet
     * for that entry.
     */
    fun onRecallTapped(entry: SkippedEntry) {
        _uiState.value = _uiState.value.copy(recallTarget = entry)
    }

    /** Dismissed the recall bottom sheet without action. */
    fun onRecallDismissed() {
        _uiState.value = _uiState.value.copy(recallTarget = null)
    }

    /**
     * "Recall Next" — immediately display the skipped number.
     * The queue will continue from currentNumber after this.
     *
     * Example:
     *   currentNumber = 5, recalling 3
     *   Display shows 3
     *   Next tap of Next shows 6
     */
    fun onRecallNext(entry: SkippedEntry) {
        sendNumber(entry.number) {
            // Remove from skipped tray — it has been served
            skippedRepository.removeSkipped(connectedMac, entry.number)
            _uiState.value = _uiState.value.copy(
                currentNumber  = entry.number,
                skippedEntries = skippedRepository.getSkipped(connectedMac),
                recallTarget   = null
            )
        }
    }

    /**
     * "Remove from list" — patient didn't show up.
     * Removes from skipped tray without sending to display.
     */
    fun onRemoveSkipped(entry: SkippedEntry) {
        skippedRepository.removeSkipped(connectedMac, entry.number)
        _uiState.value = _uiState.value.copy(
            skippedEntries = skippedRepository.getSkipped(connectedMac),
            recallTarget   = null
        )
    }

    // ─────────────────────────────────────────────────────────
    //  Reset queue
    // ─────────────────────────────────────────────────────────

    /**
     * Resets queue back to 0 and clears the entire skipped tray.
     * Called at the start of a new day/session.
     */
    fun onResetQueue() {
        sendNumber(0) {
            skippedRepository.clearAll(connectedMac)
            _uiState.value = _uiState.value.copy(
                currentNumber  = 0,
                skippedEntries = emptyList()
            )
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Error dismissal
    // ─────────────────────────────────────────────────────────

    fun onErrorDismissed() {
        _uiState.value = _uiState.value.copy(sendError = null)
    }

    // ─────────────────────────────────────────────────────────
    //  Send helper
    // ─────────────────────────────────────────────────────────

    /**
     * Sends number to the connected device.
     * On success, runs onSuccess to update state.
     * On failure, sets sendError so the UI can show a snack bar.
     */

    private fun sendNumber(number: Int, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSending = true, sendError = null)

            when (val result = bluetoothService.sendQueueNumber(number)) {
                is SendResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isSending      = false,
                        lastSentNumber = number
                    )
                    onSuccess()
                }
                is SendResult.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        isSending  = false,
                        sendError  = result.reason
                    )
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Factory
    // ─────────────────────────────────────────────────────────

    companion object {
        fun factory(
            bluetoothService  : BluetoothService,
            skippedRepository : SkippedNumberRepository
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    QueueControlViewModel(bluetoothService, skippedRepository) as T
            }
    }
}