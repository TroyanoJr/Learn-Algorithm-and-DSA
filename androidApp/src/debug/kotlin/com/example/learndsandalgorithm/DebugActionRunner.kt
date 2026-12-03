package com.example.learndsandalgorithm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Called on the UI thread; acquisition occurs before dispatching the coroutine. */
internal class DebugActionRunner(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set

    fun start(action: suspend () -> Unit): Job? {
        if (busy) return null
        busy = true
        val job = scope.launch { action() }
        job.invokeOnCompletion { busy = false }
        return job
    }
}
