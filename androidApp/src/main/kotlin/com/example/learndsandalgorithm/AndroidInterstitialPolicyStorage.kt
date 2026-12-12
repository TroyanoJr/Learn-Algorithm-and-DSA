package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.InterstitialPolicyStorage

/** One separate V5 policy record. The process must stop using it after an ambiguous write. */
internal class AndroidInterstitialPolicyStorage(context: Context, preferenceName: String = "interstitial_policy_v5") : InterstitialPolicyStorage {
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    override val coordinationKey: Any get() = recordKey

    override fun read(): String? = synchronized(recordKey) {
        check(!failed) { "Interstitial policy storage is unavailable after a failed commit" }
        preferences.getString(KEY, null)
    }

    override fun write(record: String) = synchronized(recordKey) {
        check(!failed) { "Interstitial policy storage is unavailable after a failed commit" }
        try {
            check(preferences.edit().putString(KEY, record).commit()) { "Interstitial policy commit failed" }
        } catch (e: Exception) {
            // SharedPreferences may have changed its in-memory value despite a failed commit.
            failed = true
            throw IllegalStateException("Interstitial policy commit failed", e)
        }
    }

    companion object {
        private val recordKey = Any()
        private const val KEY = "interstitial.policy.v5.state"
        private var failed = false
    }
}
