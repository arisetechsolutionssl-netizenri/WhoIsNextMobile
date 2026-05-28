package com.whoisnext.app

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.whoisnext.app.bluetooth.ConnectionState
import com.whoisnext.ui.devicelist.DeviceListViewModel
import com.whoisnext.ui.devicelist.DeviceUiModel

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    viewModel   : DeviceListViewModel,
    onConnected : () -> Unit,
    onSetupDevice: (BluetoothDevice) -> Unit   // ← NEW: navigate to SetupScreen
) {
    val context         = LocalContext.current
    val connectionState by viewModel.connectionState.collectAsState()
    val devices         by viewModel.devices.collectAsState()

    // Navigate to QueueControl once connected
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected) {
            onConnected()
        }
    }

    // ── Permissions ───────────────────────────────────────────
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

    LaunchedEffect(Unit) {
        if (!permissionState.allPermissionsGranted) {
            permissionState.launchMultiplePermissionRequest()
        }
    }

    // Load devices once permissions are granted
    LaunchedEffect(permissionState.allPermissionsGranted) {
        if (permissionState.allPermissionsGranted) {
            viewModel.loadDevices()
        }
    }

    // ── Enable-BT launcher ────────────────────────────────────
    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { viewModel.loadDevices() }

    // ── Error dialog ──────────────────────────────────────────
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

    // ── Quick rename dialog ───────────────────────────────────
    // Shown when user taps the ⚙️ icon on a known (already named) device
    var renameTarget by remember { mutableStateOf<DeviceUiModel?>(null) }
    var renameInput  by remember { mutableStateOf("") }
    var renameError  by remember { mutableStateOf<String?>(null) }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            icon  = { Icon(Icons.Outlined.Edit, contentDescription = null) },
            title = { Text("Rename Device") },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text  = target.macAddress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value         = renameInput,
                        onValueChange = {
                            renameInput = it
                            renameError = null
                        },
                        label         = { Text("Friendly Name") },
                        singleLine    = true,
                        isError       = renameError != null,
                        supportingText = renameError?.let { err ->
                            { Text(err, color = MaterialTheme.colorScheme.error) }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction      = ImeAction.Done
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameInput.trim()
                        when {
                            trimmed.isEmpty() -> renameError = "Name cannot be empty."
                            trimmed.length > 32 -> renameError = "Max 32 characters."
                            else -> {
                                viewModel.quickRename(target.macAddress, trimmed)
                                renameTarget = null
                            }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    // ── UI ────────────────────────────────────────────────────
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Select Device") },
                actions = {
                    IconButton(onClick = { viewModel.loadDevices() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor         = MaterialTheme.colorScheme.primary,
                    titleContentColor      = MaterialTheme.colorScheme.onPrimary,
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
                                data = android.net.Uri.fromParts(
                                    "package", context.packageName, null
                                )
                            }
                        )
                    }
                }
                return@Column
            }

            // ── Connecting banner ─────────────────────────────
            if (connectionState is ConnectionState.Connecting) {
                ConnectingBanner(
                    deviceName = (connectionState as ConnectionState.Connecting).deviceName
                )
            }

            // ── Device list ───────────────────────────────────
            if (devices.isEmpty()) {
                EmptyDeviceList()
            } else {

                // ── Known (named) devices ─────────────────────
                val knownDevices   = devices.filter { it.isKnown }
                val unknownDevices = devices.filter { !it.isKnown }

                LazyColumn {

                    if (knownDevices.isNotEmpty()) {
                        item {
                            SectionHeader(title = "Your WhoIsNext Boxes")
                        }
                        items(knownDevices, key = { it.macAddress }) { model ->
                            KnownDeviceCard(
                                model     = model,
                                isLoading = connectionState is ConnectionState.Connecting,
                                onConnect = { viewModel.connect(model.device) },
                                onRename  = {
                                    renameInput  = model.displayName
                                    renameError  = null
                                    renameTarget = model
                                },
                                onSetup   = { onSetupDevice(model.device) }
                            )
                        }
                    }

                    if (unknownDevices.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title    = "Other Paired Devices",
                                subtitle = "Tap a device to set it up as a WhoIsNext Box"
                            )
                        }
                        items(unknownDevices, key = { it.macAddress }) { model ->
                            UnknownDeviceCard(
                                model     = model,
                                isLoading = connectionState is ConnectionState.Connecting,
                                onSetup   = { onSetupDevice(model.device) }
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Section header
// ─────────────────────────────────────────────────────────────

@Composable
private fun SectionHeader(title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier.padding(
            start  = 16.dp,
            end    = 16.dp,
            top    = 20.dp,
            bottom = 4.dp
        )
    ) {
        Text(
            text  = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        if (subtitle != null) {
            Text(
                text  = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Known device card  (has a friendly name saved)
//
//  Layout:
//  [ 🔵 ]  Room 01               [ ✏️ ] [ ⚙️ ]
//          XX:XX:XX:XX:47:E8
//
//  Tap card body → connect directly
//  Tap ✏️       → quick rename dialog (local name only)
//  Tap ⚙️       → full SetupScreen (resend AT command + rename)
// ─────────────────────────────────────────────────────────────

@Composable
private fun KnownDeviceCard(
    model     : DeviceUiModel,
    isLoading : Boolean,
    onConnect : () -> Unit,
    onRename  : () -> Unit,
    onSetup   : () -> Unit
) {
    Card(
        modifier  = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(enabled = !isLoading, onClick = onConnect),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors    = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Bluetooth icon
            Icon(
                imageVector        = Icons.Outlined.Bluetooth,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.primary,
                modifier           = Modifier.size(28.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            // Name + address
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = model.displayName,
                    style      = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text  = model.macAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Loading indicator OR action icons
            if (isLoading) {
                CircularProgressIndicator(
                    modifier    = Modifier
                        .size(20.dp)
                        .padding(end = 12.dp),
                    strokeWidth = 2.dp
                )
            } else {
                // Quick rename (local only — no AT command)
                IconButton(onClick = onRename) {
                    Icon(
                        imageVector        = Icons.Outlined.Edit,
                        contentDescription = "Rename locally",
                        tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier           = Modifier.size(20.dp)
                    )
                }
                // Full setup (resend AT command to hardware)
                IconButton(onClick = onSetup) {
                    Icon(
                        imageVector        = Icons.Outlined.Settings,
                        contentDescription = "Full setup",
                        tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier           = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Unknown device card  (HC-05 — never been set up)
//
//  Layout:
//  [ 🔵 ]  HC-05            [ NEW badge ]
//          XX:XX:XX:XX:47:E8
//          Tap to set up as a WhoIsNext Box
//
//  Tap anywhere → SetupScreen
// ─────────────────────────────────────────────────────────────

@Composable
private fun UnknownDeviceCard(
    model     : DeviceUiModel,
    isLoading : Boolean,
    onSetup   : () -> Unit
) {
    Card(
        modifier  = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(enabled = !isLoading, onClick = onSetup),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors    = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Badged icon — shows "NEW" on unknown devices
            BadgedBox(
                badge = {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor   = MaterialTheme.colorScheme.onTertiary
                    ) {
                        Text("NEW", style = MaterialTheme.typography.labelSmall)
                    }
                }
            ) {
                Icon(
                    imageVector        = Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier           = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = model.displayName,  // shows "HC-05"
                    style      = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color      = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text  = model.macAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text  = "Tap to set up as a WhoIsNext Box →",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Shared sub-composables (unchanged from original)
// ─────────────────────────────────────────────────────────────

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
                imageVector        = Icons.Outlined.BluetoothDisabled,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.onErrorContainer,
                modifier           = Modifier.size(20.dp)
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
        modifier            = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector        = Icons.Outlined.Bluetooth,
            contentDescription = null,
            modifier           = Modifier.size(48.dp),
            tint               = MaterialTheme.colorScheme.primary
        )
        Text(
            text      = "Bluetooth Permission Required",
            style     = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text      = "This app needs Bluetooth permission to discover and connect to the WhoIsNext Box.",
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onGrantClick) { Text("Grant Permission") }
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
                modifier    = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color       = MaterialTheme.colorScheme.onSecondaryContainer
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
        modifier            = Modifier
            .fillMaxWidth()
            .padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector        = Icons.AutoMirrored.Outlined.BluetoothSearching,
            contentDescription = null,
            modifier           = Modifier.size(56.dp),
            tint               = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text      = "No paired devices found",
            style     = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text      = "Make sure the WhoIsNext Box is powered on and paired with this phone via Android Bluetooth settings.",
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}