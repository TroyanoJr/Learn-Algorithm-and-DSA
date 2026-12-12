package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.PracticeCompletionStorage

/** Candidate journal is separate from educational history and V5 policy state. */
internal class AndroidPracticeCompletionStorage(context: Context, preferenceName: String = "practice_completion_v1") : PracticeCompletionStorage {
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    override val coordinationKey: Any get() = recordKey
    override fun read(): String? = synchronized(recordKey) {
        check(!failed) { "Practice producer storage is unavailable after a failed commit" }
        preferences.getString(KEY, null)
    }
    override fun write(record: String) = synchronized(recordKey) {
        check(!failed) { "Practice producer storage is unavailable after a failed commit" }
        try { check(preferences.edit().putString(KEY, record).commit()) }
        catch (e: Exception) { failed = true; throw IllegalStateException("Practice producer commit failed", e) }
    }
    companion object {
        private val recordKey = Any()
        private const val KEY = "practice.completion.v1.state"
        private var failed = false
    }
}
