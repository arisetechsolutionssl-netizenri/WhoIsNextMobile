package com.whoisnext.app.ui.queuecontrol

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whoisnext.app.bluetooth.ConnectionState
import com.whoisnext.app.data.SkippedNumberRepository.SkippedEntry
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QueueControlScreen(
    viewModel      : QueueControlViewModel,
    onDisconnected : () -> Unit
) {
    val uiState         by viewModel.uiState.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val snackbarHost    = remember { SnackbarHostState() }
    val scope           = rememberCoroutineScope()

    // Navigate back when disconnected
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Disconnected ||
            connectionState is ConnectionState.Idle) {
            onDisconnected()
        }
    }

    // Show send errors as snackbar
    LaunchedEffect(uiState.sendError) {
        uiState.sendError?.let { error ->
            scope.launch { snackbarHost.showSnackbar(error) }
            viewModel.onErrorDismissed()
        }
    }

    // ── Skip confirmation dialog ──────────────────────────────
    if (uiState.showSkipConfirm) {
        SkipConfirmDialog(
            numberToSkip = uiState.currentNumber,
            onConfirm    = viewModel::onSkipConfirmed,
            onDismiss    = viewModel::onSkipDismissed
        )
    }

    // ── Reset confirmation dialog ─────────────────────────────
    var showResetConfirm by remember { mutableStateOf(false) }
    if (showResetConfirm) {
        ResetConfirmDialog(
            onConfirm = {
                viewModel.onResetQueue()
                showResetConfirm = false
            },
            onDismiss = { showResetConfirm = false }
        )
    }

    // ── Recall bottom sheet ───────────────────────────────────
    val bottomSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    uiState.recallTarget?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = viewModel::onRecallDismissed,
            sheetState       = bottomSheetState
        ) {
            RecallBottomSheet(
                entry          = entry,
                currentNumber  = uiState.currentNumber,
                onRecallNext   = { viewModel.onRecallNext(entry) },
                onRemove       = { viewModel.onRemoveSkipped(entry) },
                onDismiss      = viewModel::onRecallDismissed
            )
        }
    }

    // ── Main scaffold ─────────────────────────────────────────
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text  = uiState.deviceName.ifBlank { "Queue Control" },
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (uiState.deviceAddress.isNotBlank()) {
                            Text(
                                text  = uiState.deviceAddress,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                            )
                        }
                    }
                },
                actions = {
                    // Reset button
                    IconButton(onClick = { showResetConfirm = true }) {
                        Icon(
                            imageVector        = Icons.Outlined.Refresh,
                            contentDescription = "Reset queue",
                            tint               = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor    = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        snackbarHost = {
            SnackbarHost(snackbarHost) { data ->
                Snackbar(
                    snackbarData   = data,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor   = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {

            // ── Current number display ────────────────────────
            CurrentNumberDisplay(
                number    = uiState.currentNumber,
                isSending = uiState.isSending
            )

            // ── Prev / Next controls ──────────────────────────
            NavigationControls(
                isSending  = uiState.isSending,
                canGoBack  = uiState.currentNumber > 1,
                onPrevious = viewModel::onPrevious,
                onNext     = viewModel::onNext
            )

            HorizontalDivider()

            // ── Skip button ───────────────────────────────────
            SkipButton(
                currentNumber = uiState.currentNumber,
                isSending     = uiState.isSending,
                isAlreadySkipped = uiState.skippedEntries
                    .any { it.number == uiState.currentNumber },
                onClick = viewModel::onSkipClicked
            )

            // ── Skipped tray ──────────────────────────────────
            AnimatedVisibility(
                visible = uiState.skippedEntries.isNotEmpty(),
                enter   = fadeIn() + slideInVertically { it / 2 },
                exit    = fadeOut() + slideOutVertically { it / 2 }
            ) {
                SkippedTray(
                    entries   = uiState.skippedEntries,
                    onTap     = viewModel::onRecallTapped
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Current number display
// ─────────────────────────────────────────────────────────────

@Composable
private fun CurrentNumberDisplay(
    number    : Int,
    isSending : Boolean
) {
    Surface(
        color  = MaterialTheme.colorScheme.primaryContainer,
        shape  = MaterialTheme.shapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(
            modifier            = Modifier.padding(vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text  = "NOW SERVING",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                letterSpacing = 2.sp
            )

            Box(contentAlignment = Alignment.Center) {
                Text(
                    text       = number.toString(),
                    style      = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize   = 96.sp,
                    color      = if (isSending)
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.4f)
                    else
                        MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(40.dp),
                        color    = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Navigation controls (Prev / Next)
// ─────────────────────────────────────────────────────────────

@Composable
private fun NavigationControls(
    isSending  : Boolean,
    canGoBack  : Boolean,
    onPrevious : () -> Unit,
    onNext     : () -> Unit
) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Previous
        OutlinedButton(
            onClick  = onPrevious,
            enabled  = !isSending && canGoBack,
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
        ) {
            Icon(
                imageVector        = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Previous",
                modifier           = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Prev", style = MaterialTheme.typography.titleSmall)
        }

        // Next
        Button(
            onClick  = onNext,
            enabled  = !isSending,
            modifier = Modifier
                .weight(2f)
                .height(56.dp)
        ) {
            Text("Next", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector        = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = "Next",
                modifier           = Modifier.size(20.dp)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Skip button
// ─────────────────────────────────────────────────────────────

@Composable
private fun SkipButton(
    currentNumber    : Int,
    isSending        : Boolean,
    isAlreadySkipped : Boolean,
    onClick          : () -> Unit
) {
    Column(
        modifier            = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilledTonalButton(
            onClick  = onClick,
            enabled  = !isSending && !isAlreadySkipped && currentNumber > 0,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors   = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor   = MaterialTheme.colorScheme.onSecondaryContainer
            )
        ) {
            Icon(
                imageVector        = Icons.Outlined.SkipNext,
                contentDescription = null,
                modifier           = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text  = if (isAlreadySkipped)
                    "Patient $currentNumber already skipped"
                else
                    "Skip Patient $currentNumber",
                style = MaterialTheme.typography.titleSmall
            )
        }

        Text(
            text  = "Patient will be held in the skipped tray for recall later.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ─────────────────────────────────────────────────────────────
//  Skipped tray
// ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkippedTray(
    entries : List<SkippedEntry>,
    onTap   : (SkippedEntry) -> Unit
) {
    Surface(
        color  = MaterialTheme.colorScheme.surfaceVariant,
        shape  = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector        = Icons.Outlined.FastForward,
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.primary,
                    modifier           = Modifier.size(18.dp)
                )
                Text(
                    text       = "Skipped — Tap to Recall",
                    style      = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.primary
                )
            }

            // Chips — one per skipped number
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement   = Arrangement.spacedBy(8.dp)
            ) {
                entries.forEach { entry ->
                    FilterChip(
                        selected = false,
                        onClick  = { onTap(entry) },
                        label    = {
                            Text(
                                text       = entry.number.toString(),
                                style      = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor         = MaterialTheme.colorScheme.surface,
                            labelColor             = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            }

            Text(
                text  = "${entries.size} patient${if (entries.size > 1) "s" else ""} waiting for recall",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Recall bottom sheet
// ─────────────────────────────────────────────────────────────

@Composable
private fun RecallBottomSheet(
    entry         : SkippedEntry,
    currentNumber : Int,
    onRecallNext  : () -> Unit,
    onRemove      : () -> Unit,
    onDismiss     : () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val skippedTime = timeFormat.format(Date(entry.skippedAt))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Handle bar
        Surface(
            color    = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
            shape    = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
        ) {}

        // Patient number
        Text(
            text       = "Patient ${entry.number}",
            style      = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Text(
            text  = "Skipped at $skippedTime",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (entry.number <= currentNumber) {
            // Warning — this number is already in the past
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text     = "⚠ Patient ${entry.number} has been passed. " +
                            "Recalling will go back to this number.",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        HorizontalDivider()

        // Recall next button
        Button(
            onClick  = onRecallNext,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Icon(
                imageVector        = Icons.Outlined.FastForward,
                contentDescription = null,
                modifier           = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text  = "Recall Now — Show Patient ${entry.number}",
                style = MaterialTheme.typography.titleSmall
            )
        }

        // Remove from list button
        OutlinedButton(
            onClick  = onRemove,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors   = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) {
            Icon(
                imageVector        = Icons.Outlined.Close,
                contentDescription = null,
                modifier           = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text  = "Remove — Patient Didn't Show",
                style = MaterialTheme.typography.titleSmall
            )
        }

        // Cancel
        TextButton(
            onClick  = onDismiss,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Cancel", style = MaterialTheme.typography.titleSmall)
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

// ─────────────────────────────────────────────────────────────
//  Skip confirmation dialog
// ─────────────────────────────────────────────────────────────

@Composable
private fun SkipConfirmDialog(
    numberToSkip : Int,
    onConfirm    : () -> Unit,
    onDismiss    : () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon  = {
            Icon(
                imageVector        = Icons.Outlined.SkipNext,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Skip Patient $numberToSkip?") },
        text  = {
            Text(
                "Patient $numberToSkip will be held in the skipped tray. " +
                        "You can recall them later when they arrive."
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Skip")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

// ─────────────────────────────────────────────────────────────
//  Reset confirmation dialog
// ─────────────────────────────────────────────────────────────

@Composable
private fun ResetConfirmDialog(
    onConfirm : () -> Unit,
    onDismiss : () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon  = {
            Icon(
                imageVector        = Icons.Outlined.Refresh,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("Reset Queue?") },
        text  = {
            Text(
                "This will reset the queue to 0 and clear all skipped patients. " +
                        "This action cannot be undone."
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors  = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("Reset")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}