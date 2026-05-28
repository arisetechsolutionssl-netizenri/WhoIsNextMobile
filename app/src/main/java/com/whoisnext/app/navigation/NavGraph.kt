package com.whoisnext.app.ui

import android.bluetooth.BluetoothDevice
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.whoisnext.app.DeviceListScreen
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.data.DeviceNameRepository
import com.whoisnext.app.data.SkippedNumberRepository
import com.whoisnext.app.ui.queuecontrol.QueueControlScreen
import com.whoisnext.app.ui.queuecontrol.QueueControlViewModel
import com.whoisnext.app.ui.setup.SetupScreen
import com.whoisnext.app.ui.setup.SetupViewModel
import com.whoisnext.ui.devicelist.DeviceListViewModel
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

// ─────────────────────────────────────────────────────────────
//  Routes
// ─────────────────────────────────────────────────────────────

object Routes {
    const val DEVICE_LIST   = "device_list"
    const val QUEUE_CONTROL = "queue_control"

    // Setup receives the device MAC address as a route argument
    // so it can look up the BluetoothDevice from the paired list.
    const val SETUP         = "setup/{deviceAddress}"

    /** Builds the concrete navigation path for a given [macAddress]. */
    fun setup(macAddress: String) = "setup/$macAddress"
}

// ─────────────────────────────────────────────────────────────
//  Nav graph
// ─────────────────────────────────────────────────────────────

@Composable
fun WhoIsNextNavGraph(
    navController    : NavHostController,
    bluetoothService : BluetoothService,
    repository       : DeviceNameRepository   // ← injected from MainActivity
) {
    NavHost(
        navController    = navController,
        startDestination = Routes.DEVICE_LIST
    ) {

        // ── Device List ───────────────────────────────────────
        composable(Routes.DEVICE_LIST) {
            val viewModel: DeviceListViewModel = viewModel(
                factory = DeviceListViewModel.factory(bluetoothService, repository)
            )
            DeviceListScreen(
                viewModel    = viewModel,
                onConnected  = {
                    navController.navigate(Routes.QUEUE_CONTROL) {
                        launchSingleTop = true
                    }
                },
                onSetupDevice = { device ->
                    // Pass the MAC address as a route argument
                    navController.navigate(Routes.setup(device.address))
                }
            )
        }

        // ── Queue Control ─────────────────────────────────────────
        composable(Routes.QUEUE_CONTROL) {
            val context = LocalContext.current
            val skippedRepository = remember { SkippedNumberRepository(context) }

            val viewModel: QueueControlViewModel = viewModel(
                factory = QueueControlViewModel.factory(bluetoothService, skippedRepository)
            )

            QueueControlScreen(
                viewModel      = viewModel,
                onDisconnected = {
                    navController.navigate(Routes.DEVICE_LIST) {
                        popUpTo(Routes.DEVICE_LIST) { inclusive = true }
                    }
                }
            )
        }

        // ── Setup Wizard ──────────────────────────────────────
        composable(
            route     = Routes.SETUP,
            arguments = listOf(
                navArgument("deviceAddress") { type = NavType.StringType }
            )
        ) { backStackEntry ->

            val macAddress = backStackEntry.arguments
                ?.getString("deviceAddress") ?: return@composable

            // Resolve BluetoothDevice from paired devices using the MAC address
            @Suppress("MissingPermission")
            val device: BluetoothDevice? = bluetoothService
                .getPairedDevices()
                .firstOrNull { it.address == macAddress }

            // Safety: if device is no longer paired, go back
            if (device == null) {
                navController.popBackStack()
                return@composable
            }

            val viewModel: SetupViewModel = viewModel(
                factory = SetupViewModel.factory(bluetoothService, repository)
            )

            SetupScreen(
                viewModel       = viewModel,
                device          = device,
                onSetupComplete = {
                    // After setup, return to device list and reload
                    navController.navigate(Routes.DEVICE_LIST) {
                        popUpTo(Routes.DEVICE_LIST) { inclusive = true }
                    }
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }


    }
}