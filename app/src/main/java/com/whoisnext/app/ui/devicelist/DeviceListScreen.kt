package com.whoisnext.app

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whoisnext.app.bluetooth.ConnectionState
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.whoisnext.ui.devicelist.DeviceListViewModel

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    viewModel: DeviceListViewModel,
    onConnected: () -> Unit
) {
    val context         = LocalContext.current
    val connectionState by viewModel.connectionState.collectAsState()

    // Navigate to QueueControl as soon as connection is established
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected) {
            onConnected()
        }
    }

    // ── Permission state ──────────────────────────────────────
    val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        )
    } else {
        listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN
        )
    }

    val permissionState = rememberMultiplePermissionsState(permissions)

    // Request permissions on first launch
    LaunchedEffect(Unit) {
        if (!permissionState.allPermissionsGranted) {
            permissionState.launchMultiplePermissionRequest()
        }
    }

    // ── Enable-BT launcher ────────────────────────────────────
    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* result handled by recomposition */ }

    // ── Paired device list ────────────────────────────────────
    var pairedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }

    fun refreshDevices() {
        if (permissionState.allPermissionsGranted) {
            pairedDevices = viewModel.getPairedDevices()
        }
    }

    LaunchedEffect(permissionState.allPermissionsGranted) {
        refreshDevices()
    }

    // ── Error dialog state ────────────────────────────────────
    var showErrorDialog by remember { mutableStateOf(false) }
    var errorMessage    by remember { mutableStateOf("") }

    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Error) {
            errorMessage    = (connectionState as ConnectionState.Error).message
            showErrorDialog = true
        }
    }

    if (showErrorDialog) {
        AlertDialog(
            onDismissRequest = { showErrorDialog = false },
            title   = { Text("Connection Error") },
            text    = { Text(errorMessage) },
            confirmButton = {
                TextButton(onClick = { showErrorDialog = false }) { Text("OK") }
            }
        )
    }

    // ── UI ────────────────────────────────────────────────────
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Select the Device to Connect") },
                actions = {
                    IconButton(onClick = { refreshDevices() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor    = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {

            // ── Bluetooth off banner ──────────────────────────
            if (!viewModel.bluetoothService.isBluetoothEnabled()) {
                BluetoothOffBanner {
                    enableBtLauncher.launch(
                        Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
                    )
                }
            }

            // ── Permissions not granted ───────────────────────
            if (!permissionState.allPermissionsGranted) {
                PermissionRationaleCard {
                    if (permissionState.shouldShowRationale) {
                        permissionState.launchMultiplePermissionRequest()
                    } else {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = android.net.Uri.fromParts("package", context.packageName, null)
                            }
                        )
                    }
                }
                return@Column
            }

            // ── Connecting indicator ──────────────────────────
            if (connectionState is ConnectionState.Connecting) {
                val name = (connectionState as ConnectionState.Connecting).deviceName
                ConnectingBanner(deviceName = name)
            }

            // ── Device list ───────────────────────────────────
            if (pairedDevices.isEmpty()) {
                EmptyDeviceList()
            } else {
                Text(
                    text     = "Paired Devices",
                    style    = MaterialTheme.typography.labelMedium,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
                LazyColumn {
                    items(pairedDevices, key = { it.address }) { device ->
                        DeviceCard(
                            device    = device,
                            isLoading = connectionState is ConnectionState.Connecting,
                            onClick   = { viewModel.connect(device) }
                        )
                    }
                }
            }
        }
    }
}

// ── Sub-composables ───────────────────────────────────────────

@Composable
private fun BluetoothOffBanner(onEnableClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.BluetoothDisabled,
                contentDescription = null,
                tint     = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text     = "Bluetooth is off",
                style    = MaterialTheme.typography.bodyMedium,
                color    = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onEnableClick) {
                Text("Enable", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun PermissionRationaleCard(onGrantClick: () -> Unit) {
    Column(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment   = Alignment.CenterHorizontally,
        verticalArrangement   = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Bluetooth,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint     = MaterialTheme.colorScheme.primary
        )
        Text(
            text      = "Bluetooth Permission Required",
            style     = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text      = "This app needs Bluetooth permission to discover and connect to the room display device.",
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onGrantClick) {
            Text("Grant Permission")
        }
    }
}

@Composable
private fun ConnectingBanner(deviceName: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier  = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color     = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text  = "Connecting to $deviceName…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun EmptyDeviceList() {
    Column(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(40.dp),
        horizontalAlignment   = Alignment.CenterHorizontally,
        verticalArrangement   = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.BluetoothSearching,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint     = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text      = "No paired devices found",
            style     = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text      = "Make sure the ESP32 display is powered on and paired with this phone via Android Bluetooth settings.",
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Suppress("MissingPermission")
@Composable
private fun DeviceCard(
    device    : BluetoothDevice,
    isLoading : Boolean,
    onClick   : () -> Unit
) {
    val name    = device.name ?: "Unknown Device"
    val address = device.address

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(enabled = !isLoading, onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Bluetooth,
                contentDescription = null,
                tint     = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = name,
                    style      = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text  = address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isLoading) {
                CircularProgressIndicator(
                    modifier    = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    }
}
