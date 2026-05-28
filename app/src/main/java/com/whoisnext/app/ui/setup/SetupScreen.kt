package com.whoisnext.app.ui.setup

import android.bluetooth.BluetoothDevice
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// ─────────────────────────────────────────────────────────────
//  SetupScreen
// ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    viewModel       : SetupViewModel,
    device          : BluetoothDevice,
    onSetupComplete : () -> Unit,   // Navigate to DeviceList after success
    onBack          : () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    // Initialise ViewModel with device info on first composition
    LaunchedEffect(device.address) {
        viewModel.initialise(device)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (uiState.isExistingDevice) "Rename Device" else "Set Up New Device"
                    )
                },
                navigationIcon = {
                    // Only allow back on NameEntry or terminal states
                    val canGoBack = uiState.step is SetupStep.NameEntry
                            || uiState.step is SetupStep.Success
                            || uiState.step is SetupStep.Failure
                    if (canGoBack) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector        = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor         = MaterialTheme.colorScheme.primary,
                    titleContentColor      = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->

        // Animate transitions between steps
        AnimatedContent(
            targetState = uiState.step,
            transitionSpec = {
                (slideInVertically { it / 4 } + fadeIn()) togetherWith
                        (slideOutVertically { -it / 4 } + fadeOut())
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            label    = "setup_step_transition"
        ) { step ->
            when (step) {

                // ── Step 1: Name entry ────────────────────────
                is SetupStep.NameEntry -> {
                    NameEntryStep(
                        uiState   = uiState,
                        onNameChanged = viewModel::onNameChanged,
                        onConfirm = { viewModel.onConfirmClicked(device) }
                    )
                }

                // ── Step 2: Working ───────────────────────────
                is SetupStep.Working -> {
                    WorkingStep(statusMessage = step.statusMessage)
                }

                // ── Step 3: Success ───────────────────────────
                is SetupStep.Success -> {
                    SuccessStep(
                        friendlyName    = step.friendlyName,
                        onDone          = onSetupComplete
                    )
                }

                // ── Error ─────────────────────────────────────
                is SetupStep.Failure -> {
                    FailureStep(
                        reason  = step.reason,
                        onRetry = viewModel::onRetry,
                        onBack  = onBack
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Step 1 — Name Entry
// ─────────────────────────────────────────────────────────────

@Composable
private fun NameEntryStep(
    uiState       : SetupUiState,
    onNameChanged : (String) -> Unit,
    onConfirm     : () -> Unit
) {
    val focusRequester  = FocusRequester()
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier            = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {

        // Icon + headline
        Icon(
            imageVector        = Icons.Outlined.Edit,
            contentDescription = null,
            modifier           = Modifier.size(56.dp),
            tint               = MaterialTheme.colorScheme.primary
        )

        Text(
            text      = if (uiState.isExistingDevice)
                "Rename `${uiState.originalBtName}`"
            else
                "Name Your WhoIsNext Box",
            style     = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        // Device info chip
        Surface(
            color        = MaterialTheme.colorScheme.secondaryContainer,
            shape        = MaterialTheme.shapes.small
        ) {
            Row(
                modifier          = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector        = Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier           = Modifier.size(16.dp)
                )
                Text(
                    text  = "${uiState.originalBtName}  •  ${uiState.deviceAddress}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        Text(
            text  = "Give this box a name that identifies where it is, " +
                    "such as 'Room 01' or 'Theater A'. " +
                    "This name will be sent to the device and saved on this phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        // Name text field
        OutlinedTextField(
            value         = uiState.nameInput,
            onValueChange = onNameChanged,
            label         = { Text("Device Name") },
            placeholder   = { Text("e.g. Room 01") },
            singleLine    = true,
            isError       = uiState.nameError != null,
            supportingText = uiState.nameError?.let { error ->
                { Text(text = error, color = MaterialTheme.colorScheme.error) }
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction      = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    keyboardController?.hide()
                    onConfirm()
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Confirm button
        Button(
            onClick  = {
                keyboardController?.hide()
                onConfirm()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(
                text  = if (uiState.isExistingDevice) "Rename Device" else "Set Up Device",
                style = MaterialTheme.typography.titleMedium
            )
        }

        // Helper hint
        Text(
            text  = "Only letters, numbers, spaces, - and _ are allowed.\nMax 32 characters.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  Step 2 — Working (progress)
// ─────────────────────────────────────────────────────────────

@Composable
private fun WorkingStep(statusMessage: String) {
    Box(
        modifier        = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(56.dp))

            Text(
                text      = statusMessage,
                style     = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color     = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text  = "Please keep this screen open.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Step 3 — Success
// ─────────────────────────────────────────────────────────────

@Composable
private fun SuccessStep(
    friendlyName : String,
    onDone       : () -> Unit
) {
    Column(
        modifier            = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {

        Spacer(modifier = Modifier.weight(1f))

        Icon(
            imageVector        = Icons.Outlined.CheckCircle,
            contentDescription = null,
            modifier           = Modifier.size(80.dp),
            tint               = MaterialTheme.colorScheme.primary
        )

        Text(
            text       = "Device Ready!",
            style      = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign  = TextAlign.Center
        )

        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(
                text      = "\"$friendlyName\"",
                style     = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color     = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
                modifier  = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
            )
        }

        Text(
            text  = "The device has been renamed and saved.\n" +
                    "It will now appear as `$friendlyName` in the device list.\n\n" +
                    "Note: The WhoIsNext Box may need a moment to restart and apply the new name.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick  = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(
                text  = "Back to Device List",
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Error step
// ─────────────────────────────────────────────────────────────

@Composable
private fun FailureStep(
    reason  : String,
    onRetry : () -> Unit,
    onBack  : () -> Unit
) {
    Column(
        modifier            = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {

        Spacer(modifier = Modifier.weight(1f))

        Icon(
            imageVector        = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            modifier           = Modifier.size(72.dp),
            tint               = MaterialTheme.colorScheme.error
        )

        Text(
            text       = "Setup Failed",
            style      = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign  = TextAlign.Center,
            color      = MaterialTheme.colorScheme.error
        )

        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(
                text     = reason,
                style    = MaterialTheme.typography.bodyMedium,
                color    = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick  = onRetry,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("Try Again", style = MaterialTheme.typography.titleMedium)
        }

        OutlinedButton(
            onClick  = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Text("Back to Device List", style = MaterialTheme.typography.titleMedium)
        }
    }
}
