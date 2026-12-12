package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.RewardedSequenceStorage
import com.example.learndsandalgorithm.core.advertising.DurableRewardedSequences
import java.util.UUID

/** Separate from policy and Lesson Pass records; an ambiguous commit poisons this process. */
internal class AndroidRewardedSequenceStorage(context: Context, preferenceName: String = "rewarded_sequence_v1") : RewardedSequenceStorage {
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    override val coordinationKey: Any get() = recordKey

    override fun read(): String? = synchronized(recordKey) {
        check(!failed) { "Rewarded producer storage is unavailable after a failed commit" }
        preferences.getString(KEY, null)
    }

    override fun write(record: String) = synchronized(recordKey) {
        check(!failed) { "Rewarded producer storage is unavailable after a failed commit" }
        try {
            check(preferences.edit().putString(KEY, record).commit()) { "Rewarded producer commit failed" }
        } catch (e: Exception) {
            failed = true
            throw IllegalStateException("Rewarded producer commit failed", e)
        }
    }

    companion object {
        private val recordKey = Any()
        private const val KEY = "rewarded.sequence.v1.state"
        private var failed = false
    }
}

/** Uninstalled until the process recovery and entitlement authorities are available. */
internal fun androidRewardedSequences(context: Context): DurableRewardedSequences =
    DurableRewardedSequences(AndroidRewardedSequenceStorage(context.applicationContext)) {
        UUID.randomUUID().toString().replace("-", "")
    }
