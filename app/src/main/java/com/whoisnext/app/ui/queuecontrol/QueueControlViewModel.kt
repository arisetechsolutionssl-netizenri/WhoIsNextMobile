package com.whoisnext.app.ui.queuecontrol

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.bluetooth.ConnectionState
import com.whoisnext.app.bluetooth.SendResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class QueueUiState(
    val queueNumber      : Int     = 0,
    val manualInputText  : String  = "",
    val manualInputError : String? = null,
    val isSending        : Boolean = false,
    val lastSendResult   : String? = null   // Snackbar message
)

class QueueControlViewModel(
    val bluetoothService: BluetoothService
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = bluetoothService.connectionState
    val incomingMessage: StateFlow<String?>         = bluetoothService.incomingMessage

    private val _uiState = MutableStateFlow(QueueUiState())
    val uiState: StateFlow<QueueUiState> = _uiState.asStateFlow()

    // ─────────────────────────────────────────────────────────
    //  "Next" button — increment and send
    // ─────────────────────────────────────────────────────────

    fun onNextClicked() {
        val next = _uiState.value.queueNumber + 1
        sendNumber(next)
    }

    // ─────────────────────────────────────────────────────────
    //  Manual input
    // ─────────────────────────────────────────────────────────

    fun onManualInputChanged(value: String) {
        _uiState.value = _uiState.value.copy(
            manualInputText  = value,
            manualInputError = null   // Clear error on new input
        )
    }

    fun onManualSendClicked() {
        val input = _uiState.value.manualInputText.trim()

        // Validation
        val parsed = input.toIntOrNull()
        when {
            input.isEmpty() -> {
                _uiState.value = _uiState.value.copy(
                    manualInputError = "Please enter a number."
                )
                return
            }
            parsed == null || parsed < 0 -> {
                _uiState.value = _uiState.value.copy(
                    manualInputError = "Enter a valid positive number."
                )
                return
            }
            parsed > 9999 -> {
                _uiState.value = _uiState.value.copy(
                    manualInputError = "Maximum queue number is 9999."
                )
                return
            }
        }

        sendNumber(parsed!!)
    }

    // ─────────────────────────────────────────────────────────
    //  Core send
    // ─────────────────────────────────────────────────────────

    private fun sendNumber(number: Int) {
        _uiState.value = _uiState.value.copy(isSending = true, lastSendResult = null)

        viewModelScope.launch {
            val result = bluetoothService.sendQueueNumber(number)
            when (result) {
                is SendResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        queueNumber     = number,
                        isSending       = false,
                        manualInputText = "",
                        lastSendResult  = "Sent: $number"
                    )
                }
                is SendResult.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        isSending      = false,
                        lastSendResult = "Error: ${result.reason}"
                    )
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Snackbar consumed
    // ─────────────────────────────────────────────────────────

    fun onSnackbarShown() {
        _uiState.value = _uiState.value.copy(lastSendResult = null)
    }

    // ─────────────────────────────────────────────────────────
    //  Disconnect
    // ─────────────────────────────────────────────────────────

    fun disconnect() {
        _uiState.value = QueueUiState()  // Reset all state
        bluetoothService.disconnect()
    }

    // ─────────────────────────────────────────────────────────
    //  Factory
    // ─────────────────────────────────────────────────────────

    companion object {
        fun factory(bluetoothService: BluetoothService): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    QueueControlViewModel(bluetoothService) as T
            }
    }
}
