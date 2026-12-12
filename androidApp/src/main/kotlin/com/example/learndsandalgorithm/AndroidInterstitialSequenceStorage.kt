package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.DurableInterstitialSequences
import com.example.learndsandalgorithm.core.advertising.InterstitialSequenceStorage
import java.util.UUID

internal class AndroidInterstitialSequenceStorage(context: Context, preferenceName: String = "interstitial_sequence_v1") : InterstitialSequenceStorage {
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    override val coordinationKey: Any get() = recordKey
    override fun read(): String? = synchronized(recordKey) {
        check(!failed) { "Interstitial producer storage is unavailable after a failed commit" }
        preferences.getString(KEY, null)
    }
    override fun write(record: String) = synchronized(recordKey) {
        check(!failed) { "Interstitial producer storage is unavailable after a failed commit" }
        try { check(preferences.edit().putString(KEY, record).commit()) }
        catch (e: Exception) { failed = true; throw IllegalStateException("Interstitial producer commit failed", e) }
    }
    companion object {
        private val recordKey = Any()
        private const val KEY = "interstitial.sequence.v1.state"
        private var failed = false
    }
}

/** Not installed until lifecycle, authorization and recovery ownership are available. */
internal fun androidInterstitialSequences(context: Context): DurableInterstitialSequences =
    DurableInterstitialSequences(AndroidInterstitialSequenceStorage(context.applicationContext)) {
        UUID.randomUUID().toString().replace("-", "")
    }
