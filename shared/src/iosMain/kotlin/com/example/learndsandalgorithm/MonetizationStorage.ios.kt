package com.example.learndsandalgorithm.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import platform.Foundation.NSUserDefaults

@Composable
actual fun rememberMonetizationStorage(): MonetizationStorage = remember { IOSMonetizationStorage() }

/** Separate defaults domain. A reported synchronization failure is surfaced before acknowledgement.
 * This does not guarantee durable iOS persistence; device validation is still required. */
private class IOSMonetizationStorage : MonetizationStorage {
    override val coordinationKey: Any get() = recordKey
    private val defaults = NSUserDefaults(suiteName = "com.example.learndsandalgorithm.monetization.v1")

    override fun read(): String? {
        check(!failed) { "Monetization storage is unavailable after a failed commit" }
        val value = defaults.objectForKey(KEY) ?: return null
        return value as? String ?: throw IllegalStateException("Invalid monetization storage type")
    }

    override fun write(record: String) {
        check(!failed) { "Monetization storage is unavailable after a failed commit" }
        try {
            defaults.setObject(record, forKey = KEY)
            check(defaults.synchronize()) { "Monetization commit failed" }
        } catch (e: Exception) {
            // The in-memory defaults may have changed even though synchronization failed.
            failed = true
            throw IllegalStateException("Monetization commit failed", e)
        }
    }

    companion object {
        private val recordKey = Any()
        private const val KEY = "monetization.v1.state"
        private var failed = false
    }
}
