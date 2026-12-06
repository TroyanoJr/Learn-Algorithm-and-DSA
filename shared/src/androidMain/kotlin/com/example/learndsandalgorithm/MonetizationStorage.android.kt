package com.example.learndsandalgorithm.core.platform

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.learndsandalgorithm.data.repository.MonetizationStorage

@Composable
actual fun rememberMonetizationStorage(): MonetizationStorage {
    val context = LocalContext.current.applicationContext
    return remember(context) { createAndroidMonetizationStorage(context) }
}

/** Uses the same record and coordination key as the composable factory. */
fun createAndroidMonetizationStorage(context: Context): MonetizationStorage = AndroidMonetizationStorage(context.applicationContext)

/** One private preferences record, committed synchronously, without touching learning settings. */
private class AndroidMonetizationStorage(context: Context) : MonetizationStorage {
    override val coordinationKey: Any get() = recordKey
    private val preferences = context.getSharedPreferences("monetization_v1", Context.MODE_PRIVATE)

    override fun read(): String? {
        check(!failed) { "Monetization storage is unavailable after a failed commit" }
        return preferences.getString(KEY, null)
    }

    override fun write(record: String) {
        check(!failed) { "Monetization storage is unavailable after a failed commit" }
        try {
            check(preferences.edit().putString(KEY, record).commit()) { "Monetization commit failed" }
        } catch (e: Exception) {
            // SharedPreferences can update its memory cache even when commit fails. Do not read it.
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
