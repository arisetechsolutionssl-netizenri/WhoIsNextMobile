package com.whoisnext.app.ui.setup

import android.bluetooth.BluetoothDevice
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.bluetooth.ConnectionState
import com.whoisnext.app.bluetooth.SendResult
import com.whoisnext.app.data.DeviceNameRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────
//  Setup Steps
// ─────────────────────────────────────────────────────────────

/**
 * Represents which step of the setup wizard the user is on.
 */
sealed class SetupStep {

    /** Step 1 — user enters a friendly name for the device. */
    object NameEntry : SetupStep()

    /** Step 2 — app is connecting + sending AT rename command. */
    data class Working(val statusMessage: String) : SetupStep()

    /** Step 3 — everything succeeded. */
    data class Success(val friendlyName: String) : SetupStep()

    /** Something went wrong at any step. */
    data class Failure(val reason: String) : SetupStep()
}

// ─────────────────────────────────────────────────────────────
//  UI State
// ─────────────────────────────────────────────────────────────

data class SetupUiState(
    val step             : SetupStep = SetupStep.NameEntry,
    val nameInput        : String    = "",
    val nameError        : String?   = null,
    val isExistingDevice : Boolean   = false,   // true = rename flow, false = first-time setup
    val deviceAddress    : String    = "",
    val originalBtName   : String    = ""
)

// ─────────────────────────────────────────────────────────────
//  ViewModel
// ─────────────────────────────────────────────────────────────

class SetupViewModel(
    val bluetoothService   : BluetoothService,
    private val repository : DeviceNameRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    val connectionState: StateFlow<ConnectionState> = bluetoothService.connectionState

    // ─────────────────────────────────────────────────────────
    //  Initialize with the device being set up
    // ─────────────────────────────────────────────────────────

    /**
     * Called by SetupScreen on launch, passing the device the user
     * tapped. Pre-fills the name field if a friendly name already exists.
     */
    @Suppress("MissingPermission")
    fun initialise(device: BluetoothDevice) {
        val mac          = device.address
        val existingName = repository.getFriendlyName(mac)
        val isExisting   = existingName != null

        _uiState.value = SetupUiState(
            step             = SetupStep.NameEntry,
            nameInput        = existingName ?: "",
            nameError        = null,
            isExistingDevice = isExisting,
            deviceAddress    = mac,
            originalBtName   = device.name ?: mac
        )
    }

    // ─────────────────────────────────────────────────────────
    //  Name input
    // ─────────────────────────────────────────────────────────

    fun onNameChanged(value: String) {
        _uiState.value = _uiState.value.copy(
            nameInput = value,
            nameError = null
        )
    }

    // ─────────────────────────────────────────────────────────
    //  Main action — validate → connect → rename → save
    // ─────────────────────────────────────────────────────────

    fun onConfirmClicked(device: BluetoothDevice) {
        val name = _uiState.value.nameInput.trim()

        // ── Validate ──────────────────────────────────────────
        when {
            name.isEmpty() -> {
                _uiState.value = _uiState.value.copy(
                    nameError = "Please enter a name for this device."
                )
                return
            }
            name.length > 32 -> {
                _uiState.value = _uiState.value.copy(
                    nameError = "Name must be 32 characters or fewer."
                )
                return
            }
            !name.matches(Regex("[A-Za-z0-9 _\\-]+")) -> {
                _uiState.value = _uiState.value.copy(
                    nameError = "Only letters, numbers, spaces, - and _ are allowed."
                )
                return
            }
        }

        // ── Run setup sequence ────────────────────────────────
        viewModelScope.launch {
            runSetupSequence(device = device, friendlyName = name)
        }
    }

    /**
     * Full setup sequence:
     * 1. Connect to the HC-05 device
     * 2. Send AT rename command
     * 3. Save friendly name locally
     */
    private suspend fun runSetupSequence(device: BluetoothDevice, friendlyName: String) {

        // Step A — Connect
        setWorking("Connecting to device…")
        bluetoothService.connect(device)

        // Wait for connection result (max 10 seconds)
        val connected = waitForConnection(timeoutMs = 10_000)
        if (!connected) {
            setFailure("Could not connect to the device. Make sure it is powered on and paired.")
            return
        }

        // Step B — Send AT rename command
        setWorking("Renaming device…")
        delay(500) // brief pause so HC-05 is ready for commands

        // AT+NAME command — spaces replaced with underscores for HC-05 compatibility
        val atName = friendlyName.replace(' ', '_')
        val renameResult = bluetoothService.sendRawCommand("AT+NAME=$atName")

        if (renameResult is SendResult.Failure) {
            setFailure("Connected but failed to send rename command: ${renameResult.reason}")
            return
        }

        // Wait for HC-05 acknowledgement ("OK" response)
        delay(1_000)

        // Step C — Save friendly name locally
        setWorking("Saving…")
        repository.saveFriendlyName(
            macAddress   = _uiState.value.deviceAddress,
            friendlyName = friendlyName
        )
        delay(300)

        // Step D — Disconnect (device needs to reboot to apply new BT name)
        bluetoothService.disconnect()

        // Done ✅
        _uiState.value = _uiState.value.copy(
            step = SetupStep.Success(friendlyName)
        )
    }

    /**
     * Polls [connectionState] until Connected or Error, or times out.
     * Returns true if connected successfully.
     */
    private suspend fun waitForConnection(timeoutMs: Long): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            when (connectionState.value) {
                is ConnectionState.Connected -> return true
                is ConnectionState.Error     -> return false
                else                         -> delay(200)
            }
        }
        return false
    }

    // ─────────────────────────────────────────────────────────
    //  Rename only (already connected, skip connect step)
    // ─────────────────────────────────────────────────────────

    /**
     * Called from the rename dialog on DeviceListScreen when the
     * user just wants to update the local friendly name without
     * sending an AT command (e.g. the device is already renamed).
     */
    fun saveLocalNameOnly(macAddress: String, friendlyName: String) {
        val name = friendlyName.trim()
        if (name.isEmpty()) return
        repository.saveFriendlyName(macAddress, name)
        _uiState.value = _uiState.value.copy(
            step = SetupStep.Success(name)
        )
    }

    // ─────────────────────────────────────────────────────────
    //  Retry
    // ─────────────────────────────────────────────────────────

    fun onRetry() {
        _uiState.value = _uiState.value.copy(
            step      = SetupStep.NameEntry,
            nameError = null
        )
    }

    // ─────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────

    private fun setWorking(message: String) {
        _uiState.value = _uiState.value.copy(step = SetupStep.Working(message))
    }

    private fun setFailure(reason: String) {
        _uiState.value = _uiState.value.copy(step = SetupStep.Failure(reason))
    }

    // ─────────────────────────────────────────────────────────
    //  Factory
    // ─────────────────────────────────────────────────────────

    companion object {
        fun factory(
            bluetoothService: BluetoothService,
            repository      : DeviceNameRepository
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SetupViewModel(bluetoothService, repository) as T
            }
    }
}
