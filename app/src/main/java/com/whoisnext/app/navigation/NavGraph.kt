package com.whoisnext.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.whoisnext.app.DeviceListScreen
import com.whoisnext.app.bluetooth.BluetoothService

import com.whoisnext.app.ui.queuecontrol.QueueControlScreen
import com.whoisnext.app.ui.queuecontrol.QueueControlViewModel
import com.whoisnext.ui.devicelist.DeviceListViewModel

object Routes {
    const val DEVICE_LIST   = "device_list"
    const val QUEUE_CONTROL = "queue_control"
}

@Composable
fun WhoIsNextThemeeNavGraph(
    navController    : NavHostController,
    bluetoothService : BluetoothService
) {
    NavHost(
        navController    = navController,
        startDestination = Routes.DEVICE_LIST
    ) {

        composable(Routes.DEVICE_LIST) {
            val viewModel: DeviceListViewModel = viewModel(
                factory = DeviceListViewModel.factory(bluetoothService)
            )
            DeviceListScreen(
                viewModel   = viewModel,
                onConnected = {
                    navController.navigate(Routes.QUEUE_CONTROL) {
                        // Pop the device list off the back stack so Back doesn't return to it
                        // while connected
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.QUEUE_CONTROL) {
            val viewModel: QueueControlViewModel = viewModel(
                factory = QueueControlViewModel.factory(bluetoothService)
            )
            QueueControlScreen(
                viewModel     = viewModel,
                onDisconnected = {
                    navController.navigate(Routes.DEVICE_LIST) {
                        // Clear the back stack — doctor must reconnect from device list
                        popUpTo(Routes.DEVICE_LIST) { inclusive = true }
                    }
                }
            )
        }
    }
}
