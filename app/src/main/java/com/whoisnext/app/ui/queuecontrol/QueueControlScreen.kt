package com.whoisnext.app.ui.queuecontrol

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whoisnext.app.bluetooth.ConnectionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueControlScreen(
    viewModel   : QueueControlViewModel,
    onDisconnected: () -> Unit
) {
    val uiState         by viewModel.uiState.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val incomingMsg     by viewModel.incomingMessage.collectAsState()

    // Navigate back if disconnected or error
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Disconnected ||
            connectionState is ConnectionState.Error
        ) {
            onDisconnected()
        }
    }

    // Snackbar
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.lastSendResult) {
        uiState.lastSendResult?.let { msg ->
            snackbarHostState.showSnackbar(
                message  = msg,
                duration = SnackbarDuration.Short
            )
            viewModel.onSnackbarShown()
        }
    }

    // Show incoming ESP32 acknowledgement messages
    LaunchedEffect(incomingMsg) {
        incomingMsg?.let { msg ->
            if (msg.startsWith("ERR:")) {
                snackbarHostState.showSnackbar(
                    message  = "Device error: $msg",
                    duration = SnackbarDuration.Long
                )
            }
        }
    }

    // Resolve connected device name
    val connectedName = when (val state = connectionState) {
        is ConnectionState.Connected -> state.deviceName
        else                         -> "Unknown"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Green connected dot
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4CAF50))
                        )
                        Column {
                            Text(
                                text  = connectedName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text  = "Connected",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.disconnect() }) {
                        Icon(
                            imageVector    = Icons.Outlined.BluetoothDisabled,
                            contentDescription = "Disconnect",
                            tint           = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor         = MaterialTheme.colorScheme.primary,
                    titleContentColor      = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->

        Column(
            modifier              = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 24.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.spacedBy(24.dp)
        ) {

            Spacer(modifier = Modifier.height(16.dp))

            // ── "Now Serving" label ───────────────────────────
            Text(
                text  = "NOW SERVING",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 3.sp
            )

            // ── Large queue number display ────────────────────
            QueueNumberDisplay(number = uiState.queueNumber)

            // ── Next button ───────────────────────────────────
            Button(
                onClick  = { viewModel.onNextClicked() },
                enabled  = !uiState.isSending,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp),
                shape    = RoundedCornerShape(16.dp)
            ) {
                if (uiState.isSending) {
                    CircularProgressIndicator(
                        modifier    = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color       = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(
                        text     = "Next  →",
                        style    = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Manual number entry ───────────────────────────
            Text(
                text  = "Set number manually",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Start)
            )

            Row(
                modifier      = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value         = uiState.manualInputText,
                    onValueChange = viewModel::onManualInputChanged,
                    modifier      = Modifier.weight(1f),
                    label         = { Text("Queue number") },
                    placeholder   = { Text("e.g. 15") },
                    isError       = uiState.manualInputError != null,
                    supportingText = uiState.manualInputError?.let { err ->
                        { Text(err, color = MaterialTheme.colorScheme.error) }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction    = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = { viewModel.onManualSendClicked() }
                    ),
                    singleLine = true
                )

                Button(
                    onClick  = { viewModel.onManualSendClicked() },
                    enabled  = !uiState.isSending,
                    modifier = Modifier
                        .height(56.dp)
                        .padding(top = 4.dp),
                    shape    = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.Send, contentDescription = "Send")
                    Spacer(Modifier.width(6.dp))
                    Text("Send")
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // ── Disconnect button ─────────────────────────────
            OutlinedButton(
                onClick  = { viewModel.disconnect() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                colors   = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.BluetoothDisabled,
                    contentDescription = null,
                    modifier    = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Disconnect from $connectedName")
            }
        }
    }
}

// ── Large number display ──────────────────────────────────────

@Composable
private fun QueueNumberDisplay(number: Int) {
    Surface(
        modifier      = Modifier
            .fillMaxWidth()
            .height(180.dp),
        shape         = RoundedCornerShape(24.dp),
        color         = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 4.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text       = number.toString(),
                fontSize   = 120.sp,
                fontWeight = FontWeight.Bold,
                textAlign  = TextAlign.Center,
                color      = MaterialTheme.colorScheme.onPrimaryContainer,
                lineHeight = 130.sp
            )
        }
    }
}
