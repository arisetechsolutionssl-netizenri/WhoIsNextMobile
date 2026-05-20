package com.whoisnext.ui.devicelist

import android.bluetooth.BluetoothDevice
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.bluetooth.ConnectionState
import kotlinx.coroutines.flow.StateFlow

/**
 * ViewModel for the Device List screen.
 * Holds no extra state beyond what BluetoothService exposes —
 * the device list comes directly from paired devices on demand.
 */
class DeviceListViewModel(
    val bluetoothService: BluetoothService
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = bluetoothService.connectionState

    /** Returns paired Bluetooth devices. Called from the UI on each composition or refresh. */
    fun getPairedDevices(): List<BluetoothDevice> {
        return bluetoothService.getPairedDevices().toList()
    }

    /** Initiates connection to the selected device. */
    fun connect(device: BluetoothDevice) {
        bluetoothService.connect(device)
    }

    override fun onCleared() {
        super.onCleared()
        // Do NOT disconnect here — connection should survive screen navigation
    }

    // ─────────────────────────────────────────────────────────
    //  Factory
    // ─────────────────────────────────────────────────────────

    companion object {
        fun factory(bluetoothService: BluetoothService): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DeviceListViewModel(bluetoothService) as T
            }
    }
}
