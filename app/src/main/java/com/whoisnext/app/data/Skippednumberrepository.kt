package com.whoisnext.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.content.edit

/**
 * Persists skipped queue numbers for each WhoIsNext Box session.
 *
 * Skipped numbers are stored per device (MAC address) so each
 * room's queue tray is independent.
 *
 * Storage format (JSON array in SharedPreferences):
 * Key   : "skipped_XX:XX:XX:XX:47:E8"
 * Value : [{"number":3,"skippedAt":1716900000000,"sessionId":"abc123"},...]
 */
class SkippedNumberRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ─────────────────────────────────────────────────────────
    //  Data model
    // ─────────────────────────────────────────────────────────

    data class SkippedEntry(
        val number    : Int,
        val skippedAt : Long,    // epoch millis — shown as "Skipped at HH:MM"
        val sessionId : String   // links entries to a device connection session
    )

    // ─────────────────────────────────────────────────────────
    //  Read
    // ─────────────────────────────────────────────────────────

    /**
     * Returns all skipped entries for [macAddress], ordered by
     * queue number ascending.
     */
    fun getSkipped(macAddress: String): List<SkippedEntry> {
        val raw = prefs.getString(key(macAddress), null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length())
                .map { array.getJSONObject(it).toEntry() }
                .sortedBy { it.number }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Returns true if [number] is currently in the skipped tray
     * for [macAddress].
     */
    fun isSkipped(macAddress: String, number: Int): Boolean =
        getSkipped(macAddress).any { it.number == number }

    // ─────────────────────────────────────────────────────────
    //  Write
    // ─────────────────────────────────────────────────────────

    /**
     * Adds [number] to the skipped tray for [macAddress].
     * Ignores duplicates — a number can only be skipped once.
     */
    fun addSkipped(macAddress: String, number: Int, sessionId: String) {
        val current = getSkipped(macAddress).toMutableList()
        if (current.any { it.number == number }) return   // already skipped

        current.add(
            SkippedEntry(
                number    = number,
                skippedAt = System.currentTimeMillis(),
                sessionId = sessionId
            )
        )
        save(macAddress, current)
    }

    /**
     * Removes [number] from the skipped tray (recalled or dismissed).
     */
    fun removeSkipped(macAddress: String, number: Int) {
        val updated = getSkipped(macAddress).filter { it.number != number }
        save(macAddress, updated)
    }

    /**
     * Removes all skipped numbers that are less than or equal to
     * [currentNumber] — they are in the past and unreachable.
     *
     * Called automatically every time the queue advances.
     */
    fun removePassedNumbers(macAddress: String, currentNumber: Int) {
        val updated = getSkipped(macAddress).filter { it.number > currentNumber }
        save(macAddress, updated)
    }

    /**
     * Clears the entire skipped tray for [macAddress].
     * Called when the queue is reset to 0.
     */
    fun clearAll(macAddress: String) {
        prefs.edit { remove(key(macAddress)) }
    }

    // ─────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────

    private fun save(macAddress: String, entries: List<SkippedEntry>) {
        val array = JSONArray()
        entries.forEach { array.put(it.toJson()) }
        prefs.edit { putString(key(macAddress), array.toString()) }
    }

    private fun key(macAddress: String) =
        "skipped_${macAddress.uppercase()}"

    private fun SkippedEntry.toJson(): JSONObject =
        JSONObject().apply {
            put("number",    number)
            put("skippedAt", skippedAt)
            put("sessionId", sessionId)
        }

    private fun JSONObject.toEntry() = SkippedEntry(
        number    = getInt("number"),
        skippedAt = getLong("skippedAt"),
        sessionId = getString("sessionId")
    )

    // ─────────────────────────────────────────────────────────
    //  Constants
    // ─────────────────────────────────────────────────────────

    companion object {
        private const val PREFS_NAME = "whoisnext_skipped_numbers"
    }
}