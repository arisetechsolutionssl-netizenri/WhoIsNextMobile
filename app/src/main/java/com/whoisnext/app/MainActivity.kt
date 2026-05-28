package com.whoisnext.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.rememberNavController
import com.whoisnext.app.bluetooth.BluetoothService
import com.whoisnext.app.theme.WhoIsNextTheme
import com.whoisnext.app.data.DeviceNameRepository
import com.whoisnext.app.ui.WhoIsNextNavGraph

class MainActivity : ComponentActivity() {

    /**
     * BluetoothService is scoped to the Activity so it survives
     * Compose navigation between screens within the same session.
     * The service is NOT a ViewModel — it holds OS resources
     * (sockets, streams) and is managed manually here.
     */
    private lateinit var bluetoothService: BluetoothService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        bluetoothService = BluetoothService(applicationContext)

        setContent {
            WhoIsNextTheme{
                val navController = rememberNavController()
                val repository = DeviceNameRepository(applicationContext)

                WhoIsNextNavGraph(
                    navController    = navController,
                    bluetoothService = bluetoothService,
                    repository       = repository
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clean up Bluetooth resources when the app is fully closed
        bluetoothService.disconnect()
    }
}
