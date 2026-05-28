package com.whoisnext.app.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Standard Serial Port Profile (SPP) UUID.
 * This must match what the ESP32 firmware uses for its RFCOMM server.
 */
private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

private const val TAG = "BluetoothService"

// ─────────────────────────────────────────────────────────────
//  Sealed classes for connection state and events
// ─────────────────────────────────────────────────────────────

sealed class ConnectionState {
    /** No device is connected; waiting for user to initiate. */
    object Idle : ConnectionState()

    /** Attempting to open RFCOMM socket with the device. */
    data class Connecting(val deviceName: String) : ConnectionState()

    /** Socket is open and streams are ready. */
    data class Connected(val deviceName: String, val deviceAddress: String) : ConnectionState()

    /** Connection attempt or active session failed. */
    data class Error(val message: String) : ConnectionState()

    /** Socket was cleanly closed by either side. */
    object Disconnected : ConnectionState()
}

sealed class SendResult {
    object Success : SendResult()
    data class Failure(val reason: String) : SendResult()
}

// ─────────────────────────────────────────────────────────────
//  BluetoothService
// ─────────────────────────────────────────────────────────────

class BluetoothService(private val context: Context) {

    private val bluetoothManager: BluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter

    // Exposed state
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    // Acknowledgement / error messages received from ESP32
    private val _incomingMessage = MutableStateFlow<String?>(null)
    val incomingMessage: StateFlow<String?> = _incomingMessage.asStateFlow()

    // Active socket and streams
    private var bluetoothSocket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null

    // Coroutine scope for background I/O
    private val serviceScope = CoroutineScope(Dispatchers.IO)
    private var readJob: Job? = null

    // ─────────────────────────────────────────────────────────
    //  Bluetooth adapter checks
    // ─────────────────────────────────────────────────────────

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    /**
     * Returns the set of devices that are already paired with this phone.
     * On API 31+ requires BLUETOOTH_CONNECT permission.
     */
    @Suppress("MissingPermission")
    fun getPairedDevices(): Set<BluetoothDevice> {
        if (!hasConnectPermission()) return emptySet()
        return bluetoothAdapter?.bondedDevices ?: emptySet()
    }

    // ─────────────────────────────────────────────────────────
    //  Connect
    // ─────────────────────────────────────────────────────────

    /**
     * Opens an RFCOMM socket to [device] using the SPP UUID.
     * Runs entirely on Dispatchers.IO so it never blocks the UI thread.
     */
    @Suppress("MissingPermission")
    fun connect(device: BluetoothDevice) {
        if (!hasConnectPermission()) {
            _connectionState.value = ConnectionState.Error("Bluetooth connect permission not granted.")
            return
        }

        // Cancel any existing connection first
        disconnect()

        val deviceName = device.name ?: device.address
        _connectionState.value = ConnectionState.Connecting(deviceName)

        serviceScope.launch {
            try {
                Log.d(TAG, "Creating RFCOMM socket for $deviceName")

                // createRfcommSocketToServiceRecord is the standard call for SPP.
                // If it fails on some devices, the fallback uses reflection.
                val socket: BluetoothSocket = try {
                    device.createRfcommSocketToServiceRecord(SPP_UUID)
                } catch (e: IOException) {
                    Log.w(TAG, "Standard RFCOMM failed, trying fallback via reflection", e)
                    createFallbackSocket(device)
                }

                // Cancel discovery — it slows down the connection
                bluetoothAdapter?.cancelDiscovery()

                Log.d(TAG, "Connecting socket...")
                socket.connect()  // Blocking call — times out after ~12 s if device is unreachable

                bluetoothSocket = socket
                outputStream = socket.outputStream
                inputStream  = socket.inputStream

                Log.d(TAG, "Connected to $deviceName (${device.address})")
                _connectionState.value = ConnectionState.Connected(
                    deviceName    = deviceName,
                    deviceAddress = device.address
                )

                // Start listening for incoming ACK/ERR messages from ESP32
                startReadingLoop()

            } catch (e: IOException) {
                Log.e(TAG, "Connection failed: ${e.message}", e)
                cleanupSocket()
                _connectionState.value = ConnectionState.Error(
                    "Could not connect to $deviceName. Make sure the device is powered on and paired."
                )
            }
        }
    }

    /**
     * Fallback socket creation via reflection — some Android devices need this.
     */
    @Suppress("MissingPermission")
    private fun createFallbackSocket(device: BluetoothDevice): BluetoothSocket {
        val method = device.javaClass.getMethod("createRfcommSocket", Int::class.java)
        return method.invoke(device, 1) as BluetoothSocket
    }

    // ─────────────────────────────────────────────────────────
    //  Read loop — listens for ACK/ERR from ESP32
    // ─────────────────────────────────────────────────────────

    private fun startReadingLoop() {
        readJob?.cancel()
        readJob = serviceScope.launch {
            val buffer = StringBuilder()
            val byteArray = ByteArray(1024)
            Log.d(TAG, "Read loop started.")

            try {
                while (isActive) {
                    val bytes = inputStream?.read(byteArray) ?: break
                    if (bytes > 0) {
                        val chunk = String(byteArray, 0, bytes, Charsets.UTF_8)
                        buffer.append(chunk)

                        // Process complete lines
                        while (buffer.contains('\n')) {
                            val newlineIndex = buffer.indexOf('\n')
                            val line = buffer.substring(0, newlineIndex).trim()
                            buffer.delete(0, newlineIndex + 1)

                            if (line.isNotEmpty()) {
                                Log.d(TAG, "Received from ESP32: $line")
                                _incomingMessage.value = line
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                // Socket was closed — either deliberately or the connection dropped
                Log.w(TAG, "Read loop ended: ${e.message}")
                if (_connectionState.value is ConnectionState.Connected) {
                    // Unexpected drop
                    _connectionState.value = ConnectionState.Error(
                        "Connection lost unexpectedly. Please reconnect."
                    )
                    cleanupSocket()
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Send queue number
    // ─────────────────────────────────────────────────────────

    /**
     * Sends [number] to the ESP32 as a UTF-8 string terminated with '\n'.
     * e.g. sendQueueNumber(5) sends "5\n"
     */
    suspend fun sendQueueNumber(number: Int): SendResult = withContext(Dispatchers.IO) {
        val stream = outputStream
        if (stream == null) {
            return@withContext SendResult.Failure("Not connected to any device.")
        }
        return@withContext try {
            val message = "$number\n"
            stream.write(message.toByteArray(Charsets.UTF_8))
            stream.flush()
            Log.d(TAG, "Sent: $message")
            SendResult.Success
        } catch (e: IOException) {
            Log.e(TAG, "Send failed: ${e.message}", e)
            // Connection dropped during send
            _connectionState.value = ConnectionState.Error("Send failed. Connection may have been lost.")
            cleanupSocket()
            SendResult.Failure("Failed to send: ${e.message}")
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Send raw AT command  ← NEW
    // ─────────────────────────────────────────────────────────

    /**
     * Sends a raw string command to the HC-05.
     * Used during device setup to issue AT commands, e.g. "AT+NAME=Room01\r\n"
     *
     * The Arduino firmware must be in AT-passthrough mode to forward these
     * commands to the HC-05. The caller is responsible for formatting the
     * command correctly (including line endings).
     *
     * @param command  Raw command string, e.g. "AT+NAME=Room01\r\n"
     * @return [SendResult.Success] if written to socket, [SendResult.Failure] otherwise.
     */
    suspend fun sendRawCommand(command: String): SendResult = withContext(Dispatchers.IO) {
        val stream = outputStream
        if (stream == null) {
            return@withContext SendResult.Failure("Not connected to any device.")
        }
        return@withContext try {
            stream.write(command.toByteArray(Charsets.UTF_8))
            stream.flush()
            Log.d(TAG, "Sent raw command: $command")
            SendResult.Success
        } catch (e: IOException) {
            Log.e(TAG, "Raw command send failed: ${e.message}", e)
            SendResult.Failure("Failed to send command: ${e.message}")
        }
    }

    /**
     * Waits for the next incoming message from the device.
     * Used during setup to read AT command responses like "OK\r\n".
     * Clears the current incomingMessage after reading.
     */
    fun consumeLastIncomingMessage(): String? {
        val msg = _incomingMessage.value
        _incomingMessage.value = null
        return msg
    }


    // ─────────────────────────────────────────────────────────
    //  Disconnect
    // ─────────────────────────────────────────────────────────

    fun disconnect() {
        readJob?.cancel()
        readJob = null
        cleanupSocket()
        _connectionState.value = ConnectionState.Disconnected
        Log.d(TAG, "Disconnected.")
    }

    private fun cleanupSocket() {
        try { outputStream?.close() } catch (_: IOException) {}
        try { inputStream?.close()  } catch (_: IOException) {}
        try { bluetoothSocket?.close() } catch (_: IOException) {}
        outputStream   = null
        inputStream    = null
        bluetoothSocket = null
    }

    // ─────────────────────────────────────────────────────────
    //  Permission helpers
    // ─────────────────────────────────────────────────────────

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true  // Pre-API 31: BLUETOOTH_CONNECT is a normal permission, granted at install
        }
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
