package com.neko.wpsaudit.core.util

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Loads the built-in 11,000-PIN brute force dataset from app assets.
 * No user import or file selection is involved — the dataset is predefined.
 */
object PinDatasetLoader {
    const val ASSET_PATH = "bruteforce_pins.txt"

    /**
     * Returns all valid 8-digit WPS PINs from the bundled asset, in order.
     * Invalid lines are skipped. Every entry passes [isValidPin].
     */
    fun loadBruteForcePins(context: Context): List<String> {
        val pins = mutableListOf<String>()
        context.assets.open(ASSET_PATH).bufferedReader().use { reader ->
            reader.lineSequence().forEach { line ->
                val token = line.trim()
                if (token.isNotEmpty() && PinUtils.isValidPin(token)) {
                    pins += token
                }
            }
        }
        return pins
    }

    /**
     * Returns the PIN at a given 0-based sequence index, or null if out of range.
     */
    fun pinAtIndex(context: Context, index: Int): String? {
        return loadBruteForcePins(context).getOrNull(index)
    }

    fun totalPinCount(context: Context): Int {
        return loadBruteForcePins(context).size
    }
}
