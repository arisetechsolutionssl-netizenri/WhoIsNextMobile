package com.whoisnext.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Persists user-defined friendly names for WhoIsNext Box devices.
 * Keyed by Bluetooth MAC address so names survive re-pairing or HC-05 hardware renames.
 *
 * Storage format in SharedPreferences:
 *   Key   → "device_name_XX:XX:XX:XX:XX:XX"
 *   Value → "Room 01"
 */
class DeviceNameRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ─────────────────────────────────────────────────────────
    //  Public API
    // ─────────────────────────────────────────────────────────

    /**
     * Returns the saved friendly name for [macAddress], or null if not yet set.
     */
    fun getFriendlyName(macAddress: String): String? {
        return prefs.getString(prefKey(macAddress), null)
    }

    /**
     * Saves [friendlyName] for [macAddress].
     * Passing a blank/empty name removes the entry (reverts to Bluetooth name).
     */
    fun saveFriendlyName(macAddress: String, friendlyName: String) {
        val trimmed = friendlyName.trim()
        if (trimmed.isEmpty()) {
            prefs.edit { remove(prefKey(macAddress)) }
        } else {
            prefs.edit { putString(prefKey(macAddress), trimmed) }
        }
    }

    /**
     * Removes the saved name for [macAddress].
     */
    fun clearFriendlyName(macAddress: String) {
        prefs.edit { remove(prefKey(macAddress)) }
    }

    /**
     * Returns true if a friendly name has been saved for [macAddress].
     * Used by DeviceListScreen to decide whether to show Setup or Connect flow.
     */
    fun hasBeenSetUp(macAddress: String): Boolean {
        return prefs.contains(prefKey(macAddress))
    }

    /**
     * Returns all saved MAC → friendly name mappings.
     */
    fun getAllMappings(): Map<String, String> {
        return prefs.all
            .filterKeys { it.startsWith(KEY_PREFIX) }
            .mapKeys { it.key.removePrefix(KEY_PREFIX) }
            .mapValues { it.value as? String ?: "" }
    }

    // ─────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────

    private fun prefKey(macAddress: String): String = "$KEY_PREFIX$macAddress"

    companion object {
        private const val PREFS_NAME = "whoisnext_device_names"
        private const val KEY_PREFIX = "device_name_"
    }
}