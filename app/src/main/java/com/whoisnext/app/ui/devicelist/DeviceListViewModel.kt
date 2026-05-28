package com.whoisnext.ui.devicelist

import android.bluetooth.BluetoothDevice
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.bluetooth.ConnectionState
import com.whoisnext.app.data.DeviceNameRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────
//  UI model for a single paired device row
// ─────────────────────────────────────────────────────────────

/**
 * Wraps a [BluetoothDevice] with display-ready data so the
 * composable never touches BluetoothDevice directly.
 *
 * @param device         The underlying BluetoothDevice
 * @param displayName    Friendly name if saved, otherwise the raw BT name
 * @param macAddress     MAC address — always shown as a subtitle
 * @param isKnown        True = has been set up before (show connect directly)
 *                       False = brand new box (tap leads to setup wizard)
 */
data class DeviceUiModel(
    val device      : BluetoothDevice,
    val displayName : String,
    val macAddress  : String,
    val isKnown     : Boolean
)

// ─────────────────────────────────────────────────────────────
//  ViewModel
// ─────────────────────────────────────────────────────────────

class DeviceListViewModel(
    val bluetoothService : BluetoothService,
    private val repository: DeviceNameRepository
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = bluetoothService.connectionState

    // List of paired devices enriched with friendly names
    private val _devices = MutableStateFlow<List<DeviceUiModel>>(emptyList())
    val devices: StateFlow<List<DeviceUiModel>> = _devices.asStateFlow()

    // ─────────────────────────────────────────────────────────
    //  Load paired devices
    // ─────────────────────────────────────────────────────────

    /**
     * Fetches paired Bluetooth devices from the adapter and merges
     * them with saved friendly names from the repository.
     *
     * Called on screen launch and on pull-to-refresh.
     */
    @Suppress("MissingPermission")
    fun loadDevices() {
        viewModelScope.launch {
            val paired = bluetoothService.getPairedDevices()
            _devices.value = paired.map { device ->
                val mac          = device.address
                val friendlyName = repository.getFriendlyName(mac)
                val isKnown      = friendlyName != null
                DeviceUiModel(
                    device      = device,
                    displayName = friendlyName ?: (device.name ?: mac),
                    macAddress  = mac,
                    isKnown     = isKnown
                )
            }.sortedWith(
                // Known (named) devices appear first, then unknown ones
                compareByDescending<DeviceUiModel> { it.isKnown }
                    .thenBy { it.displayName }
            )
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Connect
    // ─────────────────────────────────────────────────────────

    /** Initiates Bluetooth connection to [device]. */
    fun connect(device: BluetoothDevice) {
        bluetoothService.connect(device)
    }

    // ─────────────────────────────────────────────────────────
    //  Quick local rename (from rename dialog on DeviceListScreen)
    // ─────────────────────────────────────────────────────────

    /**
     * Saves a new friendly name for [macAddress] without going
     * through the full setup wizard. Used when the user just wants
     * to update the display name on this phone (no AT command sent).
     *
     * Automatically reloads the device list after saving.
     */
    fun quickRename(macAddress: String, newName: String) {
        if (newName.isBlank()) return
        repository.saveFriendlyName(macAddress, newName.trim())
        loadDevices()   // refresh so the new name appears immediately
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
                    DeviceListViewModel(bluetoothService, repository) as T
            }
    }
}