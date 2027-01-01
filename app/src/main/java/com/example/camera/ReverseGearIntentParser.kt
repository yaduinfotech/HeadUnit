package com.example.camera

import android.content.Intent

/**
 * Pure parser for aftermarket head-unit GPIO / MCU reverse-gear trigger intents.
 *
 * Supported broadcast or activity actions:
 * - [ACTION_OPENHEADUNIT_REVERSE] (`com.aistudio.openheadunit.ACTION_REVERSE_GEAR`)
 * - [ACTION_GENERIC_REVERSE] (`android.intent.action.REVERSE_GEAR`)
 *
 * Recognized extras (first matching key wins):
 * - Boolean: `reverse`, `is_reverse`, `engaged`, `state`, `active`
 * - Int: `reverse`, `state`, `gear` (`1` / `-1` = reverse, `0` = disengaged)
 * - String: `gear`, `state`, `reverse` (`"R"`, `"REVERSE"`, `"ON"`, `"1"`, `"TRUE"` -> engaged;
 *   `"D"`, `"P"`, `"N"`, `"OFF"`, `"0"`, `"FALSE"` -> disengaged)
 */
object ReverseGearIntentParser {

    const val ACTION_OPENHEADUNIT_REVERSE = "com.aistudio.openheadunit.ACTION_REVERSE_GEAR"
    const val ACTION_GENERIC_REVERSE = "android.intent.action.REVERSE_GEAR"

    val SUPPORTED_ACTIONS: Set<String> = setOf(
        ACTION_OPENHEADUNIT_REVERSE,
        ACTION_GENERIC_REVERSE,
    )

    private val BOOLEAN_KEYS = listOf("reverse", "is_reverse", "engaged", "state", "active")
    private val INT_KEYS = listOf("reverse", "state", "gear")
    private val STRING_KEYS = listOf("gear", "state", "reverse")

    fun parseReverseState(intent: Intent?): Boolean? {
        if (intent == null) return null
        if (intent.action !in SUPPORTED_ACTIONS) return null
        val extras = intent.extras ?: return true // Bare reverse intent defaults to engaged

        for (key in BOOLEAN_KEYS) {
            if (extras.containsKey(key)) {
                val raw = extras.get(key)
                if (raw is Boolean) return raw
            }
        }
        for (key in STRING_KEYS) {
            if (extras.containsKey(key)) {
                val raw = extras.get(key)
                if (raw is String) {
                    parseStringValue(raw)?.let { return it }
                }
            }
        }
        for (key in INT_KEYS) {
            if (extras.containsKey(key)) {
                val raw = extras.get(key)
                if (raw is Int) {
                    parseIntValue(key, raw)?.let { return it }
                }
            }
        }
        return null
    }

    internal fun parseStringValue(raw: String): Boolean? = when (raw.trim().uppercase()) {
        "R", "REV", "REVERSE", "ON", "TRUE", "1", "ENGAGED", "YES" -> true
        "D", "P", "N", "DRIVE", "PARK", "NEUTRAL", "OFF", "FALSE", "0", "DISENGAGED", "NO" -> false
        else -> null
    }

    internal fun parseIntValue(key: String, raw: Int): Boolean? = when (key) {
        "gear" -> when (raw) {
            -1 -> true
            0, 1, 2, 3 -> false
            else -> null
        }
        else -> when (raw) {
            1, -1 -> true
            0 -> false
            else -> null
        }
    }
}
